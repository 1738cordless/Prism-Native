package dev.peanuts.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Automatic per-game textless HD Wallpaper (hero) + Transparent Logo (marquee) scraper and local disk cache
 * for Smooth Experience's launch splash ({@link StartCover}).
 *
 * Works for every present and future Switch title with zero API keys:
 * - Hero wallpaper (strictly textless / logo-free):
 *     1. Player's custom banner ({@link GamePictures#banner}) if set
 *     2. Steam Store CDN library_hero.jpg (textless key art)
 *     3. Steam Store appdetails HD gameplay screenshot (clean 16:9 widescreen, no title/logo)
 *     (Never uses Nintendo H2x1 or Steam header.jpg since those have game logos baked in; StartCover renders
 *      a lush diffused atmospheric color-field backdrop from the game's palette when no textless hero exists.)
 * - Transparent logo / marquee:
 *     1. Steam Store CDN transparent logo.png (searches full + edition-stripped title variants)
 *     2. English Wikipedia article images (finds the game's official logo directly from its Wikipedia page)
 *     3. Wikimedia Commons / Wikipedia file search across title variants
 *     Every downloaded logo is checked for real alpha transparency so opaque box art is never used as a logo.
 */
public final class LaunchArt {
    private LaunchArt() {}

    private static final String TAG = "LaunchArt";
    private static final long RETRY_MS = 24L * 3600L * 1000L;
    private static final int TIMEOUT_MS = 7000;
    private static final int MAX_BYTES = 12 << 20;

    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ExecutorService IO = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "onyx-launch-art");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    public interface Callback {
        void onReady(Bitmap hero, Bitmap logo);
    }

    private static File dir(Context c, String titleId) {
        return new File(new File(c.getApplicationContext().getFilesDir(), "launch-art"),
                titleId.trim().toUpperCase(Locale.ROOT));
    }

    public static File heroFile(Context c, String titleId) {
        if (titleId == null || titleId.isEmpty()) return null;
        File custom = GamePictures.banner(c, titleId);
        if (custom != null && custom.isFile()) return custom;
        return new File(dir(c, titleId), "hero_v3.jpg");
    }

    public static File logoFile(Context c, String titleId) {
        if (titleId == null || titleId.isEmpty()) return null;
        return new File(dir(c, titleId), "logo.png");
    }

    private static File stampFile(Context c, String titleId) {
        return new File(dir(c, titleId), ".checked_v3");
    }

    /** Loads cached hero/logo immediately from disk (null if not cached yet). */
    public static Bitmap loadCachedHero(Context c, String titleId) {
        File f = heroFile(c, titleId);
        return f != null && f.isFile() ? decodeScaled(f, 1280, 720) : null;
    }

    /** Loads cached transparent logo immediately from disk (null if not cached yet). */
    public static Bitmap loadCachedLogo(Context c, String titleId) {
        File f = logoFile(c, titleId);
        return f != null && f.isFile() ? decodeScaled(f, 800, 360) : null;
    }

    /** Silently prefetches hero + logo on a background thread if not already cached. */
    public static void prefetch(Context c, String titleId, String gameName) {
        fetch(c, titleId, gameName, null);
    }

    /**
     * Fetches hero wallpaper and transparent logo on a background thread if missing, then notifies {@code cb}
     * (on a background thread; caller posts to UI). Safe to call repeatedly — deduplicated per title ID.
     */
    public static void fetch(Context c, String titleId, String gameName, Callback cb) {
        if (c == null || titleId == null || titleId.isEmpty() || "null".equals(titleId)) return;
        if (gameName == null || gameName.trim().isEmpty() || "null".equals(gameName)) return;
        final Context app = c.getApplicationContext();
        final String tid = titleId.trim().toUpperCase(Locale.ROOT);
        final String name = cleanName(gameName);
        if (name.isEmpty()) return;

        File hf = heroFile(app, tid);
        File lf = logoFile(app, tid);
        boolean hasHero = hf != null && hf.isFile() && hf.length() > 2048;
        boolean hasLogo = lf != null && lf.isFile() && lf.length() > 1024;
        File stamp = stampFile(app, tid);
        boolean recentlyChecked = stamp.isFile() && (System.currentTimeMillis() - stamp.lastModified()) < RETRY_MS;
        if ((hasHero && hasLogo) || recentlyChecked) return;
        if (!IN_FLIGHT.add(tid)) return;

        IO.execute(() -> {
            try {
                File d = dir(app, tid);
                d.mkdirs();
                boolean gotHero = hasHero;
                boolean gotLogo = hasLogo;

                java.util.List<String> variants = searchVariants(name);

                // 1. Steam Store Search across title variants (gives transparent logo.png + textless library_hero.jpg)
                Integer steamId = (!gotLogo || !gotHero) ? findSteamAppId(variants) : null;
                if (steamId != null) {
                    if (!gotLogo) {
                        byte[] logoBytes = download("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/logo.png");
                        if (isValidImage(logoBytes, 80, 32) && hasTransparency(logoBytes)) {
                            writeAtomically(new File(d, "logo.png"), logoBytes);
                            gotLogo = true;
                        }
                    }
                    if (!gotHero) {
                        byte[] heroBytes = download("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_hero.jpg");
                        if (isValidImage(heroBytes, 400, 160)) {
                            writeAtomically(new File(d, "hero_v3.jpg"), heroBytes);
                            gotHero = true;
                        }
                    }
                    // Clean textless 16:9 HD gameplay screenshot fallback if library_hero.jpg was unavailable
                    if (!gotHero) {
                        String shotUrl = findSteamScreenshotUrl(steamId);
                        if (shotUrl != null) {
                            byte[] shotBytes = download(shotUrl);
                            if (isValidImage(shotBytes, 640, 320)) {
                                writeAtomically(new File(d, "hero_v3.jpg"), shotBytes);
                                gotHero = true;
                            }
                        }
                    }
                }

                // 2. English Wikipedia article images (covers 1st-party Nintendo & Switch exclusives reliably!)
                if (!gotLogo) {
                    String artLogoUrl = findWikipediaArticleLogoUrl(variants);
                    if (artLogoUrl != null) {
                        byte[] logoBytes = download(artLogoUrl);
                        if (isValidImage(logoBytes, 80, 32) && hasTransparency(logoBytes)) {
                            writeAtomically(new File(d, "logo.png"), logoBytes);
                            gotLogo = true;
                        }
                    }
                }

                // 3. Wikimedia Commons / English Wikipedia File namespace search across title variants
                if (!gotLogo) {
                    String wikiLogoUrl = findWikimediaLogoUrl(variants);
                    if (wikiLogoUrl != null) {
                        byte[] logoBytes = download(wikiLogoUrl);
                        if (isValidImage(logoBytes, 80, 32) && hasTransparency(logoBytes)) {
                            writeAtomically(new File(d, "logo.png"), logoBytes);
                            gotLogo = true;
                        }
                    }
                }

                // Clean up any legacy logo-polluted hero.jpg so disk stays tidy
                File oldHero = new File(d, "hero.jpg");
                if (oldHero.isFile()) oldHero.delete();

                // Record check timestamp so offline/unmatched games don't hammer network on every launch
                try {
                    writeAtomically(stamp, (gotHero + "," + gotLogo).getBytes(StandardCharsets.UTF_8));
                } catch (Throwable ignored) {}

                if (cb != null && (gotHero || gotLogo)) {
                    Bitmap hero = loadCachedHero(app, tid);
                    Bitmap logo = loadCachedLogo(app, tid);
                    cb.onReady(hero, logo);
                }
            } catch (Throwable t) {
                Log.w(TAG, "launch art fetch failed for " + tid + " (" + name + "): " + t.getMessage());
            } finally {
                IN_FLIGHT.remove(tid);
            }
        });
    }

    /** Builds clean title variants (full name, edition-stripped base title, subtitle) for high logo match rates. */
    private static java.util.List<String> searchVariants(String name) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        set.add(name);
        String stripped = name
                .replaceAll("(?i)\\s*[-:+]?\\s*(Nintendo\\s+Switch(\\s+2)?\\s+Edition|Definitive\\s+Edition|Complete\\s+Edition|Special\\s+Edition|Ultimate\\s+Edition|Anniversary\\s+Edition|Game\\s+of\\s+the\\s+Year\\s+Edition|Deluxe\\s+Edition|Deluxe|Remastered|HD\\s+Remaster|HD|\\+\\s*Bowser'?s\\s+Fury)\\b.*", "")
                .replaceAll("[:\\-+\\s]+$", "").trim();
        if (stripped.length() >= 3) set.add(stripped);
        int colon = stripped.indexOf(':');
        if (colon > 0 && colon < stripped.length() - 4) {
            String sub = stripped.substring(colon + 1).trim();
            if (sub.length() >= 4) set.add(sub);
        }
        return new java.util.ArrayList<>(set);
    }

    private static int bestVariantScore(java.util.List<String> variants, String cand) {
        int best = 0;
        for (String v : variants) {
            int sc = matchScore(norm(v), cand);
            if (sc > best) best = sc;
        }
        return best;
    }

    private static Integer findSteamAppId(java.util.List<String> variants) {
        for (String q : variants) {
            try {
                String url = "https://store.steampowered.com/api/storesearch/?term="
                        + URLEncoder.encode(q, "UTF-8") + "&l=english&cc=US";
                byte[] raw = download(url);
                if (raw == null) continue;
                JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                JSONArray items = root.optJSONArray("items");
                if (items == null || items.length() == 0) continue;
                int bestId = -1;
                int bestScore = 0;
                for (int i = 0; i < Math.min(items.length(), 8); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    String cand = norm(it.optString("name", ""));
                    int id = it.optInt("id", -1);
                    if (id <= 0 || cand.isEmpty()) continue;
                    int sc = bestVariantScore(variants, cand);
                    if (sc > bestScore) { bestScore = sc; bestId = id; }
                }
                if (bestScore >= 70 && bestId > 0) return bestId;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /** Fetches a clean 16:9 textless gameplay screenshot from Steam Store appdetails. */
    private static String findSteamScreenshotUrl(int steamId) {
        try {
            byte[] raw = download("https://store.steampowered.com/api/appdetails?appids=" + steamId + "&filters=screenshots");
            if (raw == null) return null;
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject entry = root.optJSONObject(String.valueOf(steamId));
            if (entry == null || !entry.optBoolean("success", false)) return null;
            JSONObject data = entry.optJSONObject("data");
            JSONArray shots = data != null ? data.optJSONArray("screenshots") : null;
            if (shots == null || shots.length() == 0) return null;
            JSONObject first = shots.optJSONObject(0);
            String full = first != null ? first.optString("path_full", "") : "";
            return full.isEmpty() ? null : full;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Finds the game's official transparent logo directly from its English Wikipedia article's embedded images. */
    private static String findWikipediaArticleLogoUrl(java.util.List<String> variants) {
        for (String q : variants) {
            try {
                String searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch="
                        + URLEncoder.encode(q + " video game", "UTF-8") + "&srlimit=3&format=json";
                byte[] sRaw = download(searchUrl);
                if (sRaw == null) continue;
                JSONObject sRoot = new JSONObject(new String(sRaw, StandardCharsets.UTF_8));
                JSONObject sQuery = sRoot.optJSONObject("query");
                JSONArray hits = sQuery != null ? sQuery.optJSONArray("search") : null;
                if (hits == null || hits.length() == 0) continue;
                String bestPage = null;
                int bestPageScore = 0;
                for (int i = 0; i < hits.length(); i++) {
                    JSONObject h = hits.optJSONObject(i);
                    if (h == null) continue;
                    String title = h.optString("title", "");
                    String clean = title.replaceAll("\\s*\\([^)]*\\)", "").trim();
                    int sc = bestVariantScore(variants, norm(clean));
                    if (sc > bestPageScore) { bestPageScore = sc; bestPage = title; }
                }
                if (bestPage == null || bestPageScore < 60) continue;

                String imgListUrl = "https://en.wikipedia.org/w/api.php?action=query&titles="
                        + URLEncoder.encode(bestPage, "UTF-8") + "&prop=images&imlimit=30&format=json";
                byte[] iRaw = download(imgListUrl);
                if (iRaw == null) continue;
                JSONObject iRoot = new JSONObject(new String(iRaw, StandardCharsets.UTF_8));
                JSONObject iQuery = iRoot.optJSONObject("query");
                JSONObject pages = iQuery != null ? iQuery.optJSONObject("pages") : null;
                if (pages == null) continue;
                java.util.Iterator<String> pk = pages.keys();
                while (pk.hasNext()) {
                    JSONObject page = pages.optJSONObject(pk.next());
                    JSONArray imgs = page != null ? page.optJSONArray("images") : null;
                    if (imgs == null) continue;
                    String bestFile = null;
                    int bestFileScore = -1;
                    for (int j = 0; j < imgs.length(); j++) {
                        JSONObject im = imgs.optJSONObject(j);
                        if (im == null) continue;
                        String ft = im.optString("title", "");
                        String fl = ft.toLowerCase(Locale.ROOT);
                        if (!fl.endsWith(".png") && !fl.endsWith(".svg")) continue;
                        if (!fl.contains("logo") && !fl.contains("wordmark") && !fl.contains("title")) continue;
                        if (isBadLogoFile(fl, norm(q))) continue;
                        String cleanFt = ft.replaceFirst("(?i)^File:", "").replaceFirst("(?i)\\.(png|svg)$", "")
                                .replaceFirst("(?i)\\b(logo|wordmark|title|switch|en|us|eu)\\b", "");
                        int sc = bestVariantScore(variants, norm(cleanFt));
                        if (fl.contains("logo")) sc += 15;
                        if (sc > bestFileScore) { bestFileScore = sc; bestFile = ft; }
                    }
                    if (bestFile != null) {
                        String url = resolveWikiImageUrl("https://en.wikipedia.org/w/api.php", bestFile);
                        if (url != null) return url;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static String resolveWikiImageUrl(String host, String fileTitle) {
        try {
            String url = host + "?action=query&titles=" + URLEncoder.encode(fileTitle, "UTF-8")
                    + "&prop=imageinfo&iiprop=url|mime&iiurlwidth=640&format=json";
            byte[] raw = download(url);
            if (raw == null) return null;
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject query = root.optJSONObject("query");
            JSONObject pages = query != null ? query.optJSONObject("pages") : null;
            if (pages == null) return null;
            java.util.Iterator<String> keys = pages.keys();
            while (keys.hasNext()) {
                JSONObject p = pages.optJSONObject(keys.next());
                JSONArray iiArr = p != null ? p.optJSONArray("imageinfo") : null;
                JSONObject ii = iiArr != null && iiArr.length() > 0 ? iiArr.optJSONObject(0) : null;
                if (ii == null) continue;
                String imgUrl = ii.optString("thumburl", "");
                if (imgUrl.isEmpty()) imgUrl = ii.optString("url", "");
                if (!imgUrl.isEmpty()) return imgUrl;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isBadLogoFile(String fl, String wantNorm) {
        if (fl.contains("nintendo switch") && !wantNorm.contains("nintendo switch")) return true;
        return fl.contains("commons-logo") || fl.contains("wiki") || fl.contains("unity")
                || fl.contains("unreal") || fl.contains("pegi") || fl.contains("esrb")
                || fl.contains("cero") || fl.contains("ambox") || fl.contains("padlock")
                || fl.contains("question") || fl.contains("star") || fl.contains("flag");
    }

    private static String findWikimediaLogoUrl(java.util.List<String> variants) {
        String[] hosts = {
                "https://commons.wikimedia.org/w/api.php",
                "https://en.wikipedia.org/w/api.php"
        };
        for (String q : variants) {
            String want = norm(q);
            for (String host : hosts) {
                try {
                    String url = host + "?action=query&generator=search&gsrnamespace=6&gsrsearch="
                            + URLEncoder.encode(q + " logo", "UTF-8")
                            + "&gsrlimit=10&prop=imageinfo&iiprop=url|mime|size&iiurlwidth=640&format=json";
                    byte[] raw = download(url);
                    if (raw == null) continue;
                    JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                    JSONObject query = root.optJSONObject("query");
                    JSONObject pages = query != null ? query.optJSONObject("pages") : null;
                    if (pages == null) continue;
                    String bestUrl = null;
                    int bestScore = 0;
                    java.util.Iterator<String> keys = pages.keys();
                    while (keys.hasNext()) {
                        JSONObject p = pages.optJSONObject(keys.next());
                        if (p == null) continue;
                        String title = p.optString("title", "");
                        String tl = title.toLowerCase(Locale.ROOT);
                        if (!tl.contains("logo") && !tl.contains("title") && !tl.contains("wordmark")) continue;
                        if (isBadLogoFile(tl, want)) continue;
                        JSONArray iiArr = p.optJSONArray("imageinfo");
                        if (iiArr == null || iiArr.length() == 0) continue;
                        JSONObject ii = iiArr.optJSONObject(0);
                        if (ii == null) continue;
                        String mime = ii.optString("mime", "").toLowerCase(Locale.ROOT);
                        if (!mime.contains("png") && !mime.contains("svg")) continue;
                        String imgUrl = ii.optString("thumburl", "");
                        if (imgUrl.isEmpty()) imgUrl = ii.optString("url", "");
                        if (imgUrl.isEmpty()) continue;
                        String cleanTitle = title.replaceFirst("(?i)^File:", "").replaceFirst("(?i)\\.(png|svg)$", "")
                                .replaceFirst("(?i)\\b(logo|wordmark|title|switch|en|us|eu)\\b", "");
                        int sc = bestVariantScore(variants, norm(cleanTitle));
                        if (sc > bestScore) {
                            bestScore = sc;
                            bestUrl = imgUrl;
                        }
                    }
                    if (bestScore >= 58 && bestUrl != null) return bestUrl;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    /** True when the decoded image has transparent pixels (rejects opaque rectangular box art masquerading as a logo). */
    private static boolean hasTransparency(byte[] data) {
        if (data == null || data.length < 64) return false;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (bmp == null) return false;
            try {
                if (!bmp.hasAlpha()) return false;
                int w = bmp.getWidth(), h = bmp.getHeight();
                if (w < 4 || h < 4) return false;
                int[] corners = {
                        bmp.getPixel(0, 0), bmp.getPixel(w - 1, 0),
                        bmp.getPixel(0, h - 1), bmp.getPixel(w - 1, h - 1),
                        bmp.getPixel(w / 2, 0), bmp.getPixel(w / 2, h - 1)
                };
                int transparent = 0;
                for (int px : corners) if (((px >>> 24) & 0xFF) < 220) transparent++;
                return transparent >= 2;
            } finally {
                bmp.recycle();
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String cleanName(String s) {
        return s.replace("™", "").replace("®", "").replace("©", "")
                .replaceAll("\\s+", " ").trim();
    }

    private static String norm(String s) {
        return cleanName(s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Returns 0..100 similarity score between normalized titles so we never mismatch unrelated games. */
    private static int matchScore(String want, String cand) {
        if (want.equals(cand)) return 100;
        if (cand.startsWith(want) || want.startsWith(cand)) {
            int diff = Math.abs(want.length() - cand.length());
            return Math.max(60, 92 - diff);
        }
        String[] wt = want.split(" ");
        String[] ct = cand.split(" ");
        int hit = 0;
        for (String w : wt) {
            if (w.length() <= 1) continue;
            for (String c : ct) if (w.equals(c)) { hit++; break; }
        }
        int denom = Math.max(wt.length, ct.length);
        return denom == 0 ? 0 : (hit * 100) / denom;
    }

    private static byte[] download(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) PrismNative/1.0");
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) return null;
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean isValidImage(byte[] data, int minW, int minH) {
        if (data == null || data.length < 512) return false;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        return o.outWidth >= minW && o.outHeight >= minH;
    }

    private static void writeAtomically(File target, byte[] data) throws Exception {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(data);
            fos.flush();
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream fos = new FileOutputStream(target)) {
                fos.write(data);
            }
            tmp.delete();
        }
    }

    private static Bitmap decodeScaled(File f, int maxW, int maxH) {
        try {
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), b);
            if (b.outWidth <= 0 || b.outHeight <= 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (o.inSampleSize < 16 && (b.outWidth / (o.inSampleSize * 2) >= maxW || b.outHeight / (o.inSampleSize * 2) >= maxH)) {
                o.inSampleSize *= 2;
            }
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Throwable ignored) {
            return null;
        }
    }
}

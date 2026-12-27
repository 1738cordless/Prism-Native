package dev.onyx.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.nxnative.android.BuildConfig;
import dev.nxnative.android.s2.S2Config;
import dev.peanuts.PeanutsPrefs;
import dev.peanuts.ui.LaunchArt;

/**
 * Independent, zero-Nintendo-URL disk-cached runtime artwork scraper for Prism Native:
 * - Resolves square covers and wide backgrounds strictly by game title using independent public
 *   databases (SteamGridDB API v2 when user key is set, LaunchBox GamesDB, Steam Store CDN, and
 *   Wikipedia PageImages) — zero Nintendo CDN links, zero tinfoil.media links, and zero bundled box art.
 * - Caches locally under {@code files/catalog_art/} so subsequent loads are instant and offline.
 */
public final class CatalogArt {
    private CatalogArt() {}

    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) PrismNative/0.4.15";
    private static final String SGDB_API = "https://www.steamgriddb.com/api/v2";
    private static final int MAX_COVER_PX = 512;
    private static final int MAX_BANNER_PX = 1280;
    private static final int TIMEOUT_MS = 4800;
    private static final int MAX_BYTES = 10 << 20;

    private static final LruCache<String, Bitmap> COVER_MEM = new LruCache<>(160);
    private static final Set<String> COVER_FAILED = ConcurrentHashMap.newKeySet();
    private static final Set<String> COVER_INFLIGHT = ConcurrentHashMap.newKeySet();
    private static final Set<String> BANNER_INFLIGHT = ConcurrentHashMap.newKeySet();
    private static final Set<String> BANNER_FAILED = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> EXTRA_NAMES = new ConcurrentHashMap<>();

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "prism-catalog-art");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 2);
        return t;
    });

    private static final Pattern LB_CARD_RE = Pattern.compile(
            "<a[^>]+href=\"/games/details/(\\d+)(?:-[^\"]*)?\"[^>]*>([\\s\\S]*?)</a>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LB_IMG_RE = Pattern.compile(
            "href=\"(https://images\\.launchbox-app\\.com/[^\"]+)\"[^>]*?data-title=\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG_RE = Pattern.compile("<[^>]+>");

    private static volatile Map<String, String> profileNameMap;

    /** Registers a title name discovered at runtime (e.g. from NACP) so non-catalog titles scrape covers too. */
    public static void registerTitle(String titleId, String name) {
        if (titleId == null || titleId.isEmpty() || name == null || name.trim().isEmpty()) return;
        EXTRA_NAMES.put(titleId.trim().toUpperCase(Locale.ROOT), name.trim());
    }

    private static String titleName(String titleId) {
        String id = titleId.trim().toUpperCase(Locale.ROOT);
        String extra = EXTRA_NAMES.get(id);
        if (extra != null && !extra.isEmpty()) return extra;
        Map<String, String> m = profileNames();
        return m.get(id);
    }

    private static Map<String, String> profileNames() {
        Map<String, String> m = profileNameMap;
        if (m != null) return m;
        synchronized (CatalogArt.class) {
            if (profileNameMap != null) return profileNameMap;
            Map<String, String> map = new HashMap<>(384);
            for (String raw : new String[] { BuildConfig.NX_PROFILES, S2Config.NX_PROFILES }) {
                if (raw == null || raw.isEmpty()) continue;
                for (String line : raw.split("\n")) {
                    int t1 = line.indexOf('\t');
                    if (t1 <= 0) continue;
                    int t2 = line.indexOf('\t', t1 + 1);
                    String id = line.substring(0, t1).trim().toUpperCase(Locale.ROOT);
                    String nm = (t2 > t1 ? line.substring(t1 + 1, t2) : line.substring(t1 + 1)).trim();
                    if (!id.isEmpty() && !nm.isEmpty()) map.putIfAbsent(id, nm);
                }
            }
            profileNameMap = map;
            return map;
        }
    }

    public static void clearCache() {
        COVER_MEM.evictAll();
        COVER_FAILED.clear();
        BANNER_FAILED.clear();
    }

    /** Clears all cached scraped covers & banners from memory and disk (called by Re-scrape artwork). */
    public static int clearAllCache(Context c) {
        clearCache();
        if (c == null) return 0;
        File dir = cacheDir(c);
        if (!dir.isDirectory()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int n = 0;
        for (File f : files) {
            if (f.isFile() && f.delete()) n++;
        }
        return n;
    }

    private static File cacheDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "catalog_art");
    }

    public static File coverFile(Context c, String titleId) {
        return new File(cacheDir(c), titleId.toUpperCase(Locale.ROOT) + "_cover_v2.jpg");
    }

    public static File bannerFile(Context c, String titleId) {
        return new File(cacheDir(c), titleId.toUpperCase(Locale.ROOT) + "_banner_v2.jpg");
    }

    public static Bitmap peekCover(String titleId) {
        if (titleId == null || titleId.isEmpty()) return null;
        return COVER_MEM.get(titleId.toUpperCase(Locale.ROOT));
    }

    /** Synchronously reads a cached cover from memory or disk (never blocks on network). */
    public static Bitmap loadCoverSync(Context c, String titleId) {
        if (c == null || titleId == null || titleId.isEmpty()) return null;
        String id = titleId.toUpperCase(Locale.ROOT);
        Bitmap bm = COVER_MEM.get(id);
        if (bm != null && !bm.isRecycled()) return bm;
        File f = coverFile(c, id);
        if (f.isFile() && f.length() > 128) {
            bm = decodeSampled(f, MAX_COVER_PX);
            if (bm != null) {
                COVER_MEM.put(id, bm);
                return bm;
            }
        }
        return null;
    }

    /** Asynchronously scrapes & caches a square cover from independent public databases (zero Nintendo URLs). */
    public static void loadCoverAsync(Context c, String titleId, Consumer<Bitmap> done) {
        if (c == null || titleId == null || titleId.isEmpty()) return;
        final String id = titleId.toUpperCase(Locale.ROOT);
        Bitmap hit = peekCover(id);
        if (hit != null && !hit.isRecycled()) {
            done.accept(hit);
            return;
        }
        if (COVER_FAILED.contains(id) || !COVER_INFLIGHT.add(id)) return;
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try {
                Bitmap bm = loadCoverSync(app, id);
                if (bm == null) {
                    bm = scrapeAndStoreCover(app, id);
                    if (bm != null) COVER_MEM.put(id, bm);
                    else COVER_FAILED.add(id);
                }
                if (bm != null) {
                    final Bitmap ready = bm;
                    UI.post(() -> done.accept(ready));
                }
            } finally {
                COVER_INFLIGHT.remove(id);
            }
        });
    }

    /** Asynchronously scrapes & caches a wide textless background banner (zero Nintendo URLs). */
    public static void prefetchBanner(Context c, String titleId, Runnable onReady) {
        if (c == null || titleId == null || titleId.isEmpty()) return;
        final String id = titleId.toUpperCase(Locale.ROOT);
        File f = bannerFile(c, id);
        if (f.isFile() && f.length() > 128) return;
        if (BANNER_FAILED.contains(id) || !BANNER_INFLIGHT.add(id)) return;
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try {
                Bitmap bm = scrapeAndStoreBanner(app, id);
                if (bm != null) {
                    bm.recycle();
                    if (onReady != null) UI.post(onReady);
                } else {
                    BANNER_FAILED.add(id);
                }
            } finally {
                BANNER_INFLIGHT.remove(id);
            }
        });
    }

    // ---- Independent Multi-Source Cover Scraper (zero Nintendo CDN / zero tinfoil.media) ----

    private static Bitmap scrapeAndStoreCover(Context app, String id) {
        String rawName = titleName(id);
        if (rawName == null || rawName.isEmpty()) return null;
        String name = cleanName(rawName);
        if (name.isEmpty()) return null;
        List<String> variants = searchVariants(name);
        boolean isSwitch2 = id.startsWith("04");

        byte[] imgBytes = null;

        // 1. SteamGridDB API v2 (native square 512x512 / 1024x1024 grids first, then standard grids)
        String sgdbKey = PeanutsPrefs.steamGridDbKey(app);
        if (!sgdbKey.isEmpty()) {
            Integer sgdbId = findSteamGridDbGameId(variants, sgdbKey);
            if (sgdbId != null) {
                imgBytes = tryDownloadFirstValid(fetchSteamGridDbGrids(sgdbId, sgdbKey, true), null, 200, 200);
                if (imgBytes == null) {
                    imgBytes = tryDownloadFirstValid(fetchSteamGridDbGrids(sgdbId, sgdbKey, false), null, 200, 200);
                }
            }
        }

        // 2. LaunchBox GamesDB (Box - Front merged across top 3 matching Switch / Switch 2 / Windows / PS5 entries)
        if (imgBytes == null) {
            List<String> lbBoxes = findLaunchBoxArtUrls(variants, isSwitch2, true);
            imgBytes = tryDownloadFirstValid(lbBoxes, null, 200, 200);
        }

        // 3. Steam Store CDN (library_600x900_2x.jpg -> header.jpg)
        if (imgBytes == null) {
            Integer steamId = findSteamAppId(variants);
            if (steamId != null) {
                List<String> steamUrls = new ArrayList<>();
                steamUrls.add("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_600x900_2x.jpg");
                steamUrls.add("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_600x900.jpg");
                steamUrls.add("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/header.jpg");
                imgBytes = tryDownloadFirstValid(steamUrls, null, 200, 150);
            }
        }

        // 4. Wikipedia PageImage fallback
        if (imgBytes == null) {
            String wikiUrl = findWikipediaCoverUrl(variants);
            if (wikiUrl != null) {
                imgBytes = downloadBytes(wikiUrl, null);
            }
        }

        if (imgBytes == null || imgBytes.length < 256) return null;
        Bitmap raw = decodeSampled(imgBytes, MAX_COVER_PX * 2);
        if (raw == null) return null;
        Bitmap square = toSquareCover(raw, MAX_COVER_PX);
        if (square != raw) raw.recycle();
        if (square == null) return null;

        saveJpeg(app, coverFile(app, id), square, 88);
        // Clean legacy pre-v2 file if present
        File old = new File(cacheDir(app), id + ".jpg");
        if (old.isFile()) old.delete();
        return square;
    }

    private static Bitmap scrapeAndStoreBanner(Context app, String id) {
        // Reuse LaunchArt textless hero if already cached
        File hero = LaunchArt.heroFile(app, id);
        if (hero != null && hero.isFile() && hero.length() > 2048) {
            Bitmap bm = decodeSampled(hero, MAX_BANNER_PX);
            if (bm != null) {
                saveJpeg(app, bannerFile(app, id), bm, 86);
                return bm;
            }
        }
        String rawName = titleName(id);
        if (rawName == null || rawName.isEmpty()) return null;
        List<String> variants = searchVariants(cleanName(rawName));
        boolean isSwitch2 = id.startsWith("04");

        byte[] imgBytes = null;
        String sgdbKey = PeanutsPrefs.steamGridDbKey(app);
        if (!sgdbKey.isEmpty()) {
            Integer sgdbId = findSteamGridDbGameId(variants, sgdbKey);
            if (sgdbId != null) {
                imgBytes = tryDownloadFirstValid(fetchSteamGridDbHeroes(sgdbId, sgdbKey), null, 640, 320);
            }
        }
        if (imgBytes == null) {
            Integer steamId = findSteamAppId(variants);
            if (steamId != null) {
                List<String> su = new ArrayList<>();
                su.add("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_hero_2x.jpg");
                su.add("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_hero.jpg");
                imgBytes = tryDownloadFirstValid(su, null, 640, 320);
            }
        }
        if (imgBytes == null) {
            List<String> lbArt = findLaunchBoxArtUrls(variants, isSwitch2, false);
            imgBytes = tryDownloadFirstValid(lbArt, null, 640, 320);
        }
        if (imgBytes == null || imgBytes.length < 512) return null;
        Bitmap bm = decodeSampled(imgBytes, MAX_BANNER_PX);
        if (bm == null) return null;
        saveJpeg(app, bannerFile(app, id), bm, 86);
        File old = new File(cacheDir(app), id + "_banner.jpg");
        if (old.isFile()) old.delete();
        return bm;
    }

    /** Crops cover art cleanly into a crisp 1:1 square (biased slightly toward upper-center so titles/faces stay framed). */
    private static Bitmap toSquareCover(Bitmap src, int maxSide) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= 0 || h <= 0) return null;
        int side = Math.min(w, h);
        int x = (w - side) / 2;
        int y = h > w ? Math.round((h - side) * 0.25f) : 0;
        Bitmap cropped = (w == h) ? src : Bitmap.createBitmap(src, x, y, side, side);
        if (cropped.getWidth() > maxSide) {
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, maxSide, maxSide, true);
            if (cropped != src) cropped.recycle();
            return scaled;
        }
        return cropped;
    }

    private static void saveJpeg(Context app, File dst, Bitmap bm, int quality) {
        File dir = cacheDir(app);
        if (!dir.isDirectory()) dir.mkdirs();
        File tmp = new File(dir, dst.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            bm.compress(Bitmap.CompressFormat.JPEG, quality, out);
            out.flush();
            if (!tmp.renameTo(dst)) tmp.delete();
        } catch (Throwable ignored) {
            tmp.delete();
        }
    }

    private static byte[] tryDownloadFirstValid(List<String> urls, String bearer, int minW, int minH) {
        if (urls == null) return null;
        for (int i = 0; i < Math.min(3, urls.size()); i++) {
            byte[] b = downloadBytes(urls.get(i), bearer);
            if (isValidImage(b, minW, minH)) return b;
        }
        return null;
    }

    private static boolean isValidImage(byte[] data, int minW, int minH) {
        if (data == null || data.length < 256) return false;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        return o.outWidth >= minW && o.outHeight >= minH;
    }

    // ---- SteamGridDB v2 ----

    private static Integer findSteamGridDbGameId(List<String> variants, String apiKey) {
        for (int vi = 0; vi < Math.min(2, variants.size()); vi++) {
            try {
                byte[] raw = downloadBytes(SGDB_API + "/search/autocomplete/" + encodePathSegment(variants.get(vi)), apiKey);
                if (raw == null) continue;
                JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                if (!root.optBoolean("success", false)) continue;
                JSONArray data = root.optJSONArray("data");
                if (data == null) continue;
                int bestId = -1, bestScore = 0;
                for (int i = 0; i < Math.min(10, data.length()); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) continue;
                    int id = item.optInt("id", -1);
                    int sc = bestVariantScore(variants, norm(item.optString("name", "")));
                    if (item.optBoolean("verified", false)) sc += 5;
                    if (id > 0 && sc > bestScore) { bestScore = sc; bestId = id; }
                }
                if (bestScore >= 72 && bestId > 0) return bestId;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static List<String> fetchSteamGridDbGrids(int gameId, String apiKey, boolean squareOnly) {
        String q = squareOnly
                ? "/grids/game/" + gameId + "?dimensions=512x512,1024x1024&types=static&nsfw=false&humor=false"
                : "/grids/game/" + gameId + "?types=static&nsfw=false&humor=false";
        return parseSgdbUrls(downloadBytes(SGDB_API + q, apiKey));
    }

    private static List<String> fetchSteamGridDbHeroes(int gameId, String apiKey) {
        String q = "/heroes/game/" + gameId + "?types=static&nsfw=false&humor=false";
        return parseSgdbUrls(downloadBytes(SGDB_API + q, apiKey));
    }

    private static List<String> parseSgdbUrls(byte[] raw) {
        if (raw == null) return Collections.emptyList();
        List<ScoredUrl> list = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            if (!root.optBoolean("success", false)) return Collections.emptyList();
            JSONArray data = root.optJSONArray("data");
            if (data == null) return Collections.emptyList();
            for (int i = 0; i < Math.min(12, data.length()); i++) {
                JSONObject it = data.optJSONObject(i);
                if (it == null) continue;
                String u = it.optString("url", "");
                if (!u.isEmpty()) {
                    int sc = it.optInt("score", 0) * 10 + it.optInt("upvotes", 0);
                    list.add(new ScoredUrl(u, sc));
                }
            }
            Collections.sort(list, (a, b) -> Integer.compare(b.score, a.score));
        } catch (Throwable ignored) {}
        List<String> out = new ArrayList<>(list.size());
        for (ScoredUrl s : list) out.add(s.url);
        return out;
    }

    // ---- LaunchBox GamesDB (Box - Front for covers, Fanart/Screenshot for banners) ----

    private static final class ScoredUrl {
        final String url; final int score;
        ScoredUrl(String url, int score) { this.url = url; this.score = score; }
    }

    private static final class ScoredGame {
        final String id; final int score;
        ScoredGame(String id, int score) { this.id = id; this.score = score; }
    }

    private static List<String> findLaunchBoxArtUrls(List<String> variants, boolean isSwitch2, boolean wantCover) {
        List<ScoredGame> candidates = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();
        for (int vi = 0; vi < Math.min(2, variants.size()); vi++) {
            try {
                byte[] raw = downloadBytes("https://gamesdb.launchbox-app.com/games/results/" + encodePathSegment(variants.get(vi)), null);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                Matcher m = LB_CARD_RE.matcher(html);
                int seen = 0;
                while (m.find() && seen < 24) {
                    seen++;
                    String gid = m.group(1);
                    String inner = m.group(2);
                    if (gid == null || inner == null || !seenIds.add(gid)) continue;
                    String[] lines = HTML_TAG_RE.matcher(inner).replaceAll("\n").split("\n");
                    String cardTitle = null, cardPlatform = "";
                    StringBuilder rest = new StringBuilder();
                    for (String ln : lines) {
                        String t = decodeHtml(ln).trim();
                        if (t.isEmpty()) continue;
                        if (cardTitle == null) cardTitle = t;
                        else if (cardPlatform.isEmpty() && !t.equalsIgnoreCase("Add to collection")) cardPlatform = t;
                        else rest.append(' ').append(t);
                    }
                    if (cardTitle == null) continue;
                    int sc = bestVariantScore(variants, norm(cardTitle));
                    if (sc < 70) continue;
                    String platLow = cardPlatform.toLowerCase(Locale.ROOT);
                    String metaLow = (cardTitle + " " + rest).toLowerCase(Locale.ROOT);
                    int bonus = 0;
                    if (isSwitch2 && platLow.contains("switch 2")) bonus += 24;
                    else if (!isSwitch2 && platLow.equals("nintendo switch")) bonus += 20;
                    else if (platLow.contains("switch")) bonus += 16;
                    else if (platLow.contains("windows") || platLow.contains("playstation")) bonus += 10;
                    if (metaLow.contains("rom hack") || metaLow.contains("homebrew") || metaLow.contains("fan game")) bonus -= 55;
                    if (metaLow.contains("demake") || metaLow.contains("prototype") || metaLow.contains("soundtrack")) bonus -= 45;
                    if (metaLow.contains(" demo") && !norm(variants.get(0)).contains("demo")) bonus -= 35;
                    if (metaLow.contains("released")) bonus += 6;
                    if (sc + bonus >= 75) candidates.add(new ScoredGame(gid, sc + bonus));
                }
                if (candidates.size() >= 3) break;
            } catch (Throwable ignored) {}
        }
        if (candidates.isEmpty()) return Collections.emptyList();
        Collections.sort(candidates, (a, b) -> Integer.compare(b.score, a.score));

        List<ScoredUrl> urls = new ArrayList<>();
        LinkedHashSet<String> seenUrls = new LinkedHashSet<>();
        for (int ci = 0; ci < Math.min(3, candidates.size()); ci++) {
            if (!urls.isEmpty() && ci >= 1) break;
            try {
                byte[] raw = downloadBytes("https://gamesdb.launchbox-app.com/games/images/" + candidates.get(ci).id, null);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                int tie = (3 - ci) * 4;
                Matcher im = LB_IMG_RE.matcher(html);
                while (im.find()) {
                    String u = im.group(1);
                    String dtl = decodeHtml(im.group(2)).toLowerCase(Locale.ROOT);
                    if (u == null || !seenUrls.add(u)) continue;
                    int reg = regionScore(dtl) + tie;
                    if (wantCover) {
                        if (dtl.contains("box - front") && !dtl.contains("reconstructed")) {
                            urls.add(new ScoredUrl(u, reg + (dtl.contains("fanart") ? -5 : 15)));
                        }
                    } else {
                        if (dtl.contains("fanart - background")) urls.add(new ScoredUrl(u, reg + 20));
                        else if (dtl.contains("screenshot - gameplay")) urls.add(new ScoredUrl(u, reg));
                    }
                }
            } catch (Throwable ignored) {}
        }
        Collections.sort(urls, (a, b) -> Integer.compare(b.score, a.score));
        List<String> out = new ArrayList<>(urls.size());
        for (ScoredUrl s : urls) out.add(s.url);
        return out;
    }

    private static int regionScore(String dtl) {
        if (dtl.contains("(north america)") || dtl.contains("(united states)")) return 40;
        if (dtl.contains("(world)")) return 35;
        if (dtl.contains("(europe)") || dtl.contains("(united kingdom)")) return 28;
        if (!dtl.contains("(")) return 24;
        if (dtl.contains("(japan)") || dtl.contains("(korea)") || dtl.contains("(china)")) return 5;
        return 15;
    }

    // ---- Steam Store API ----

    private static Integer findSteamAppId(List<String> variants) {
        for (String q : variants) {
            try {
                byte[] raw = downloadBytes("https://store.steampowered.com/api/storesearch/?term="
                        + URLEncoder.encode(q, "UTF-8") + "&l=english&cc=US", null);
                if (raw == null) continue;
                JSONArray items = new JSONObject(new String(raw, StandardCharsets.UTF_8)).optJSONArray("items");
                if (items == null) continue;
                int bestId = -1, bestScore = 0;
                for (int i = 0; i < Math.min(8, items.length()); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    String rawName = it.optString("name", "");
                    int id = it.optInt("id", -1);
                    int sc = bestVariantScore(variants, norm(rawName));
                    String low = rawName.toLowerCase(Locale.ROOT);
                    if (low.contains("soundtrack") || low.contains("dlc") || low.contains("content pack")) sc -= 35;
                    if (id > 0 && sc > bestScore) { bestScore = sc; bestId = id; }
                }
                if (bestScore >= 76 && bestId > 0) return bestId;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    // ---- Wikipedia PageImage Fallback ----

    private static String findWikipediaCoverUrl(List<String> variants) {
        try {
            String q = variants.get(0);
            String u = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch="
                    + URLEncoder.encode(q + " video game", "UTF-8")
                    + "&gsrlimit=3&prop=pageimages&pithumbsize=512&format=json";
            byte[] raw = downloadBytes(u, null);
            if (raw == null) return null;
            JSONObject pages = new JSONObject(new String(raw, StandardCharsets.UTF_8))
                    .optJSONObject("query").optJSONObject("pages");
            if (pages == null) return null;
            String bestUrl = null;
            int bestScore = 0;
            Iterator<String> keys = pages.keys();
            while (keys.hasNext()) {
                JSONObject p = pages.optJSONObject(keys.next());
                if (p == null) continue;
                JSONObject th = p.optJSONObject("thumbnail");
                String src = th != null ? th.optString("source", "") : "";
                if (src.isEmpty()) continue;
                String clean = p.optString("title", "").replaceAll("\\s*\\([^)]*\\)", "").trim();
                int sc = bestVariantScore(variants, norm(clean));
                if (sc > bestScore) { bestScore = sc; bestUrl = src; }
            }
            return bestScore >= 68 ? bestUrl : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- Title Normalization & Strict Numeral-Aware Matching ----

    private static List<String> searchVariants(String name) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        set.add(name);
        String stripped = name
                .replaceAll("(?i)[\\s:\\-–—+]*\\b(Nintendo\\s+Switch(\\s+2)?\\s+Edition|Definitive\\s+Edition|Complete\\s+Edition|Special\\s+Edition|Ultimate\\s+Edition|Anniversary\\s+Edition|Deluxe\\s+Edition|Deluxe|Remastered|HD\\s+Remaster|HD|\\+\\s*Bowser'?s\\s+Fury)\\b.*", "")
                .replaceAll("[:\\-–—+\\s]+$", "").trim();
        if (stripped.length() >= 3) set.add(stripped);
        return new ArrayList<>(set);
    }

    private static int bestVariantScore(List<String> variants, String cand) {
        int best = 0;
        for (int i = 0; i < variants.size(); i++) {
            int sc = matchScore(norm(variants.get(i)), cand) - (i > 0 ? 4 : 0);
            if (sc > best) best = sc;
        }
        return best;
    }

    private static String cleanName(String s) {
        return s.replace("™", "").replace("®", "").replace("©", "")
                .replace('\u2019', '\'').replace('\u2018', '\'')
                .replace('\u2013', '-').replace('\u2014', '-')
                .replaceAll("\\s+", " ").trim();
    }

    private static String norm(String s) {
        String raw = cleanName(s).toLowerCase(Locale.ROOT).replace("&", " and ")
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (raw.isEmpty()) return "";
        String[] parts = raw.split(" ");
        StringBuilder sb = new StringBuilder(raw.length());
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            switch (p) {
                case "ii": sb.append("2"); break;
                case "iii": sb.append("3"); break;
                case "iv": sb.append("4"); break;
                case "vi": sb.append("6"); break;
                case "vii": sb.append("7"); break;
                case "viii": sb.append("8"); break;
                case "ix": sb.append("9"); break;
                case "dx": sb.append("deluxe"); break;
                default: sb.append(p); break;
            }
        }
        return sb.toString();
    }

    private static boolean isNumeric(String t) {
        if (t.isEmpty()) return false;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) < '0' || t.charAt(i) > '9') return false;
        return true;
    }

    private static boolean contains(String[] arr, String target) {
        for (String s : arr) if (target.equals(s)) return true;
        return false;
    }

    private static int matchScore(String want, String cand) {
        if (want.isEmpty() || cand.isEmpty()) return 0;
        if (want.equals(cand)) return 100;
        String[] wt = want.split(" "), ct = cand.split(" ");
        int numPen = 0;
        for (String w : wt) if (isNumeric(w) && !contains(ct, w)) numPen += 38;
        for (String c : ct) if (isNumeric(c) && !contains(wt, c)) numPen += 28;
        int base;
        if ((cand.startsWith(want + " ") || want.startsWith(cand + " ")) && numPen == 0) {
            base = Math.max(66, 94 - Math.abs(want.length() - cand.length()));
        } else {
            int hit = 0, tw = 0, tc = 0;
            for (String w : wt) {
                if (w.equals("the") || w.equals("of") || w.equals("and")) continue;
                tw++;
                if (contains(ct, w)) hit++;
            }
            for (String c : ct) if (!c.equals("the") && !c.equals("of") && !c.equals("and")) tc++;
            base = (hit * 100) / Math.max(1, Math.max(tw, tc));
        }
        return Math.max(0, base - numPen);
    }

    private static String encodePathSegment(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static String decodeHtml(String s) {
        return s.replace("&amp;", "&").replace("&#x27;", "'").replace("&#39;", "'")
                .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ");
    }

    // ---- HTTP & Decoding ----

    private static byte[] downloadBytes(String urlStr, String bearer) {
        if (urlStr == null || urlStr.isEmpty()) return null;
        HttpURLConnection conn = null;
        try {
            String cur = urlStr;
            for (int hops = 0; hops < 4; hops++) {
                conn = (HttpURLConnection) new URL(cur).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                if (bearer != null && !bearer.isEmpty() && cur.startsWith(SGDB_API)) {
                    conn.setRequestProperty("Authorization", "Bearer " + bearer);
                }
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (loc == null || loc.isEmpty()) return null;
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                if (code != 200) return null;
                try (InputStream in = conn.getInputStream()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream(32768);
                    byte[] buf = new byte[8192];
                    int n, total = 0;
                    while ((n = in.read(buf)) >= 0) {
                        total += n;
                        if (total > MAX_BYTES) return null;
                        bos.write(buf, 0, n);
                    }
                    return bos.toByteArray();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static Bitmap decodeSampled(File f, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inSampleSize = sampleSize(o.outWidth, o.outHeight, maxPx);
            o.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap decodeSampled(byte[] data, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inSampleSize = sampleSize(o.outWidth, o.outHeight, maxPx);
            o.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int sampleSize(int w, int h, int maxPx) {
        int s = 1;
        while ((w / s) > maxPx * 2 || (h / s) > maxPx * 2) s *= 2;
        return s;
    }
}

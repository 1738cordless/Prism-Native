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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.peanuts.PeanutsPrefs;

/**
 * Top-tier multi-source automatic HD textless Background (hero/fanart) + Trimmed Transparent Logo (marquee)
 * scraper and local disk cache for Prism Native's Dual-Screen Home Showcase ({@link BottomShowcaseView})
 * and launch splash ({@link StartCover}).
 *
 * Background priority (strictly textless / logo-free first!):
 *   0. Player's custom banner ({@link GamePictures#banner}) if set
 *   1. SteamGridDB API v2 {@code /heroes/game/{id}} (when user sets their optional free API key in Settings)
 *   2. Steam Store CDN {@code library_hero_2x.jpg} / {@code library_hero.jpg} (strictly textless by Valve spec!)
 *   3. LaunchBox GamesDB {@code Fanart - Background} merged across top matching Switch / Switch 2 / PC / console entries
 *   4. LaunchBox GamesDB {@code Screenshot - Gameplay} & Steam {@code appdetails} HD gameplay screenshot
 *
 * Marquee logo priority (strictly transparent PNGs with transparent margins trimmed):
 *   1. SteamGridDB API v2 {@code /logos/game/{id}} (optional free API key)
 *   2. Steam Store CDN {@code logo_2x.png} / {@code logo.png}
 *   3. LaunchBox GamesDB {@code Clear Logo} merged across top matching Switch / Switch 2 / Windows / console entries
 *   4. Wikidata {@code P154} official logo + English Wikipedia article images ({@code imlimit=100})
 *   5. Wikimedia Commons / English Wikipedia File namespace search
 */
public final class LaunchArt {
    private LaunchArt() {}

    private static final String TAG = "LaunchArt";
    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) PrismNative/0.4.24";
    private static final String SGDB_API = "https://www.steamgriddb.com/api/v2";
    private static final long RETRY_PARTIAL_MS = 15L * 60L * 1000L;
    private static final long RETRY_COMPLETE_MS = 30L * 24L * 3600L * 1000L;
    private static final int TIMEOUT_MS = 4800;
    private static final int MAX_BYTES = 14 << 20;
    private static final int MAX_HERO_W = 1920;
    private static final int MAX_LOGO_W = 1024;
    private static final int MAX_LOGO_H = 512;

    private static final ConcurrentHashMap<String, List<Callback>> IN_FLIGHT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> SGDB_ID_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> STEAM_ID_CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService IO = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "prism-launch-art");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 2);
        return t;
    });

    /** Public gallery entry for the per-game SteamGridDB Artwork Picker dialog. */
    public static final class SgdbItem {
        public final String thumbUrl, fullUrl;
        SgdbItem(String thumbUrl, String fullUrl) { this.thumbUrl = thumbUrl; this.fullUrl = fullUrl; }
    }

    public static byte[] downloadPublic(String url) { return download(url); }

    /** Fetches browsable SteamGridDB thumbnail + full URLs ("grids", "heroes", or "logos") for a game title. */
    public static List<SgdbItem> searchSteamGridDbGallery(String gameName, String kind, String apiKey) {
        if (gameName == null || gameName.trim().isEmpty() || apiKey == null || apiKey.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> variants = searchVariants(cleanName(gameName));
        Integer gid = findSteamGridDbGameId(variants, apiKey.trim());
        if (gid == null) return Collections.emptyList();
        List<SgdbItem> out = new ArrayList<>();
        try {
            String extra = "grids".equals(kind) ? "&dimensions=512x512,1024x1024,600x900" : "";
            String url = SGDB_API + "/" + kind + "/game/" + gid + "?types=static&nsfw=false&humor=false" + extra;
            byte[] raw = downloadWithBearer(url, apiKey.trim());
            if (raw == null) return out;
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            if (!root.optBoolean("success", false)) return out;
            JSONArray data = root.optJSONArray("data");
            if (data == null) return out;
            for (int i = 0; i < Math.min(24, data.length()); i++) {
                JSONObject it = data.optJSONObject(i);
                if (it == null) continue;
                String full = it.optString("url", "");
                String thumb = it.optString("thumb", full);
                if (!full.isEmpty()) out.add(new SgdbItem(thumb.isEmpty() ? full : thumb, full));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /**
     * Free, no-API-key browsable LaunchBox GamesDB gallery ("grids", "heroes", or "logos") for a game title.
     * Merges top matching Switch / Switch 2 / PC / console entries and ranks images by region and artwork type.
     */
    public static List<SgdbItem> searchLaunchBoxGallery(String gameName, String kind, boolean isSwitch2) {
        if (gameName == null || gameName.trim().isEmpty()) return Collections.emptyList();
        List<String> variants = searchVariants(cleanName(gameName));
        if (variants.isEmpty()) return Collections.emptyList();

        List<ScoredGame> candidates = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();
        for (int vi = 0; vi < Math.min(3, variants.size()); vi++) {
            String q = variants.get(vi);
            try {
                String url = "https://gamesdb.launchbox-app.com/games/results/" + encodePathSegment(q);
                byte[] raw = download(url);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                Matcher m = LB_CARD_RE.matcher(html);
                int seen = 0;
                while (m.find() && seen < 28) {
                    seen++;
                    String gid = m.group(1);
                    String inner = m.group(2);
                    if (gid == null || inner == null || !seenIds.add(gid)) continue;
                    String flat = HTML_TAG_RE.matcher(inner).replaceAll("\n");
                    String[] lines = flat.split("\n");
                    String cardTitle = null;
                    String cardPlatform = "";
                    StringBuilder rest = new StringBuilder();
                    for (String ln : lines) {
                        String t = decodeHtmlEntities(ln).trim();
                        if (t.isEmpty()) continue;
                        if (cardTitle == null) cardTitle = t;
                        else if (cardPlatform.isEmpty() && !t.equalsIgnoreCase("Add to collection")) cardPlatform = t;
                        else rest.append(' ').append(t);
                    }
                    if (cardTitle == null) continue;
                    int titleScore = bestVariantScore(variants, norm(cardTitle));
                    if (titleScore < 64) continue;
                    String platLow = cardPlatform.toLowerCase(Locale.ROOT);
                    String metaLow = (cardTitle + " " + rest).toLowerCase(Locale.ROOT);
                    int bonus = 0;
                    if (isSwitch2 && platLow.contains("switch 2")) bonus += 24;
                    else if (!isSwitch2 && platLow.equals("nintendo switch")) bonus += 20;
                    else if (platLow.contains("switch")) bonus += 16;
                    else if (platLow.contains("windows") || platLow.contains("playstation 5") || platLow.contains("playstation 4")) bonus += 12;
                    if (metaLow.contains("rom hack") || metaLow.contains("homebrew") || metaLow.contains("fan game")) bonus -= 55;
                    if (metaLow.contains("demake") || metaLow.contains("prototype") || metaLow.contains("soundtrack")) bonus -= 45;
                    if (metaLow.contains("released")) bonus += 6;
                    int total = titleScore + bonus;
                    if (total >= 68) candidates.add(new ScoredGame(gid, total));
                }
                if (candidates.size() >= 4) break;
            } catch (Throwable ignored) {}
        }
        if (candidates.isEmpty()) return Collections.emptyList();
        Collections.sort(candidates, (a, b) -> Integer.compare(b.score, a.score));

        List<ScoredUrl> found = new ArrayList<>();
        LinkedHashSet<String> seenUrls = new LinkedHashSet<>();
        for (int ci = 0; ci < Math.min(3, candidates.size()); ci++) {
            ScoredGame g = candidates.get(ci);
            try {
                byte[] raw = download("https://gamesdb.launchbox-app.com/games/images/" + g.id);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                int platTie = (3 - ci) * 4;
                Matcher im = LB_IMG_RE.matcher(html);
                while (im.find()) {
                    String imgUrl = im.group(1);
                    String dt = decodeHtmlEntities(im.group(2));
                    if (imgUrl == null || dt == null || !seenUrls.add(imgUrl)) continue;
                    String dtl = dt.toLowerCase(Locale.ROOT);
                    int regScore = launchBoxRegionScore(dtl) + platTie;
                    if ("grids".equals(kind)) {
                        if (dtl.contains("box - front")) found.add(new ScoredUrl(imgUrl, regScore + 30));
                        else if (dtl.contains("fanart - box - front")) found.add(new ScoredUrl(imgUrl, regScore + 22));
                        else if (dtl.contains("box - 3d")) found.add(new ScoredUrl(imgUrl, regScore + 12));
                    } else if ("heroes".equals(kind)) {
                        if (dtl.contains("fanart - background")) found.add(new ScoredUrl(imgUrl, regScore + 35));
                        else if (dtl.contains("screenshot - gameplay")) found.add(new ScoredUrl(imgUrl, regScore + 18));
                        else if (dtl.contains("banner")) found.add(new ScoredUrl(imgUrl, regScore + 8));
                    } else if ("logos".equals(kind)) {
                        if (dtl.contains("clear logo")) found.add(new ScoredUrl(imgUrl, regScore + (imgUrl.endsWith(".png") ? 15 : 0)));
                    }
                }
            } catch (Throwable ignored) {}
        }
        Collections.sort(found, (a, b) -> Integer.compare(b.score, a.score));
        List<SgdbItem> out = new ArrayList<>();
        for (int i = 0; i < Math.min(24, found.size()); i++) {
            String u = found.get(i).url;
            out.add(new SgdbItem(u, u));
        }
        return out;
    }

    /**
     * Free, no-API-key browsable Steam Store CDN + Wikimedia Commons gallery ("grids", "heroes", or "logos").
     */
    public static List<SgdbItem> searchSteamWebGallery(String gameName, String kind) {
        if (gameName == null || gameName.trim().isEmpty()) return Collections.emptyList();
        List<String> variants = searchVariants(cleanName(gameName));
        if (variants.isEmpty()) return Collections.emptyList();

        List<SgdbItem> out = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();

        Integer steamId = findSteamAppId(variants);
        if (steamId != null) {
            String base = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/";
            if ("grids".equals(kind)) {
                String[] cands = {
                        base + "library_600x900_2x.jpg",
                        base + "library_600x900.jpg",
                        base + "capsule_616x353.jpg",
                        base + "header.jpg"
                };
                for (String u : cands) {
                    if (urlExists(u) && seen.add(u)) out.add(new SgdbItem(u, u));
                }
            } else if ("heroes".equals(kind)) {
                String[] heroes = { base + "library_hero_2x.jpg", base + "library_hero.jpg" };
                for (String u : heroes) {
                    if (urlExists(u) && seen.add(u)) out.add(new SgdbItem(u, u));
                }
                // Add HD Steam gameplay screenshots
                try {
                    byte[] raw = download("https://store.steampowered.com/api/appdetails?appids=" + steamId + "&filters=screenshots");
                    if (raw != null) {
                        JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                        JSONObject entry = root.optJSONObject(String.valueOf(steamId));
                        JSONObject data = entry != null && entry.optBoolean("success", false) ? entry.optJSONObject("data") : null;
                        JSONArray shots = data != null ? data.optJSONArray("screenshots") : null;
                        if (shots != null) {
                            for (int i = 0; i < Math.min(12, shots.length()); i++) {
                                JSONObject sh = shots.optJSONObject(i);
                                if (sh == null) continue;
                                String full = sh.optString("path_full", "");
                                String thumb = sh.optString("path_thumbnail", full);
                                if (!full.isEmpty() && seen.add(full)) out.add(new SgdbItem(thumb.isEmpty() ? full : thumb, full));
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            } else if ("logos".equals(kind)) {
                String[] logos = { base + "logo_2x.png", base + "logo.png" };
                for (String u : logos) {
                    if (urlExists(u) && seen.add(u)) out.add(new SgdbItem(u, u));
                }
            }
        }

        if ("logos".equals(kind)) {
            String wikiLogo = findWikipediaOrWikidataLogoUrl(variants);
            if (wikiLogo != null && seen.add(wikiLogo)) out.add(new SgdbItem(wikiLogo, wikiLogo));
            // Browse multiple Wikimedia Commons / Wikipedia logo hits
            String[] hosts = { "https://commons.wikimedia.org/w/api.php", "https://en.wikipedia.org/w/api.php" };
            String q = variants.get(0);
            String want = norm(q);
            for (String host : hosts) {
                if (out.size() >= 18) break;
                try {
                    String url = host + "?action=query&generator=search&gsrnamespace=6&gsrsearch="
                            + URLEncoder.encode(q + " logo", "UTF-8")
                            + "&gsrlimit=12&prop=imageinfo&iiprop=url|mime&iiurlwidth=640&format=json";
                    byte[] raw = download(url);
                    if (raw == null) continue;
                    JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                    JSONObject query = root.optJSONObject("query");
                    JSONObject pages = query != null ? query.optJSONObject("pages") : null;
                    if (pages == null) continue;
                    Iterator<String> keys = pages.keys();
                    while (keys.hasNext() && out.size() < 18) {
                        JSONObject p = pages.optJSONObject(keys.next());
                        if (p == null) continue;
                        String t = p.optString("title", "");
                        String tl = t.toLowerCase(Locale.ROOT);
                        if (!tl.contains("logo") && !tl.contains("wordmark") && !tl.contains("title")) continue;
                        if (isBadLogoFile(tl, want)) continue;
                        JSONArray iiArr = p.optJSONArray("imageinfo");
                        JSONObject ii = iiArr != null && iiArr.length() > 0 ? iiArr.optJSONObject(0) : null;
                        if (ii == null) continue;
                        String mime = ii.optString("mime", "").toLowerCase(Locale.ROOT);
                        if (!mime.contains("png") && !mime.contains("svg")) continue;
                        String imgUrl = ii.optString("thumburl", "");
                        if (imgUrl.isEmpty()) imgUrl = ii.optString("url", "");
                        if (!imgUrl.isEmpty() && seen.add(imgUrl)) out.add(new SgdbItem(imgUrl, imgUrl));
                    }
                } catch (Throwable ignored) {}
            }
        }
        return out;
    }

    private static boolean urlExists(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static final Pattern LB_CARD_RE = Pattern.compile(
            "<a[^>]+href=\"/games/details/(\\d+)(?:-[^\"]*)?\"[^>]*>([\\s\\S]*?)</a>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LB_IMG_RE = Pattern.compile(
            "href=\"(https://images\\.launchbox-app\\.com/[^\"]+)\"[^>]*?data-title=\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG_RE = Pattern.compile("<[^>]+>");

    public interface Callback {
        void onReady(Bitmap hero, Bitmap logo);
    }

    private static File rootDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "launch-art");
    }

    private static File dir(Context c, String titleId) {
        return new File(rootDir(c), titleId.trim().toUpperCase(Locale.ROOT));
    }

    public static File heroFile(Context c, String titleId) {
        if (titleId == null || titleId.isEmpty()) return null;
        File custom = GamePictures.banner(c, titleId);
        if (custom != null && custom.isFile()) return custom;
        return new File(dir(c, titleId), "hero_v5.jpg");
    }

    public static File logoFile(Context c, String titleId) {
        if (titleId == null || titleId.isEmpty()) return null;
        File custom = GamePictures.logo(c, titleId);
        if (custom != null && custom.isFile()) return custom;
        return new File(dir(c, titleId), "logo_v5.png");
    }

    private static File stampFile(Context c, String titleId) {
        return new File(dir(c, titleId), ".checked_v5");
    }

    /** Clears all cached scraped backgrounds/logos/covers (keeps custom user banners) and evicts memory caches. */
    public static int clearAllCache(Context c) {
        BottomShowcaseView.clearMemoryCaches();
        dev.onyx.ui.CatalogArt.clearAllCache(c);
        if (c == null) return 0;
        File root = rootDir(c);
        if (!root.isDirectory()) return 0;
        File[] kids = root.listFiles();
        if (kids == null) return 0;
        int cleared = 0;
        for (File f : kids) {
            if (deleteRecursive(f)) cleared++;
        }
        return cleared;
    }

    private static boolean deleteRecursive(File f) {
        if (f == null || !f.exists()) return false;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        return f.delete();
    }

    /** Tests a user-supplied SteamGridDB API v2 key live; returns HTTP status (200 = valid, 401/403 = invalid, 0 = network error). */
    public static int testSteamGridDbKey(String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) return 401;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(SGDB_API + "/search/autocomplete/zelda").openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
            return conn.getResponseCode();
        } catch (Throwable ignored) {
            return 0;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static Bitmap loadCachedHero(Context c, String titleId) {
        File f = heroFile(c, titleId);
        return f != null && f.isFile() ? decodeScaled(f, 1600, 1080) : null;
    }

    public static Bitmap loadCachedLogo(Context c, String titleId) {
        File f = logoFile(c, titleId);
        return f != null && f.isFile() ? decodeScaled(f, 1024, 480) : null;
    }

    public static void prefetch(Context c, String titleId, String gameName) {
        fetch(c, titleId, gameName, null);
    }

    /**
     * Fetches HD textless background and trimmed transparent marquee logo on a background thread if missing,
     * notifying ALL registered callbacks on completion.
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
        boolean hasLogo = lf != null && lf.isFile() && lf.length() > 512;
        if (hasHero && hasLogo) {
            if (cb != null) {
                IO.execute(() -> cb.onReady(loadCachedHero(app, tid), loadCachedLogo(app, tid)));
            }
            return;
        }

        File stamp = stampFile(app, tid);
        long retryWindow = (hasHero && hasLogo) ? RETRY_COMPLETE_MS : RETRY_PARTIAL_MS;
        boolean recentlyChecked = stamp.isFile() && (System.currentTimeMillis() - stamp.lastModified()) < retryWindow;
        if (recentlyChecked) return;

        List<Callback> created = Collections.synchronizedList(new ArrayList<>(2));
        if (cb != null) created.add(cb);
        List<Callback> existing = IN_FLIGHT.putIfAbsent(tid, created);
        if (existing != null) {
            if (cb != null) existing.add(cb);
            return;
        }

        IO.execute(() -> {
            try {
                File d = dir(app, tid);
                d.mkdirs();
                boolean gotHero = hasHero;
                boolean gotLogo = hasLogo;
                boolean isSwitch2 = tid.startsWith("04");

                List<String> variants = searchVariants(name);

                // --- SOURCE 0: SteamGridDB API v2 (highest quality textless heroes & transparent logos when key is set) ---
                String sgdbKey = PeanutsPrefs.steamGridDbKey(app);
                if (!sgdbKey.isEmpty() && (!gotHero || !gotLogo)) {
                    Integer sgdbId = findSteamGridDbGameId(variants, sgdbKey);
                    if (sgdbId != null) {
                        if (!gotHero) {
                            List<String> heroUrls = fetchSteamGridDbAssets(sgdbId, "heroes", sgdbKey);
                            for (int i = 0; i < Math.min(3, heroUrls.size()); i++) {
                                byte[] clean = processHeroBytes(download(heroUrls.get(i)));
                                if (clean != null) {
                                    writeAtomically(new File(d, "hero_v5.jpg"), clean);
                                    gotHero = true;
                                    break;
                                }
                            }
                        }
                        if (!gotLogo) {
                            List<String> logoUrls = fetchSteamGridDbAssets(sgdbId, "logos", sgdbKey);
                            for (int i = 0; i < Math.min(3, logoUrls.size()); i++) {
                                byte[] clean = processLogoBytes(download(logoUrls.get(i)));
                                if (clean != null) {
                                    writeAtomically(new File(d, "logo_v5.png"), clean);
                                    gotLogo = true;
                                    break;
                                }
                            }
                        }
                    }
                }

                // --- SOURCE 1: Steam Store CDN (strictly textless library_hero_2x/library_hero + retina logo_2x/logo!) ---
                // Checked BEFORE LaunchBox so multiplatform games like Dave the Diver & BALL x PIT always get
                // 100% strictly logo-free Steam library heroes instead of fanart that may contain baked-in logos.
                Integer steamId = (!gotLogo || !gotHero) ? findSteamAppId(variants) : null;
                if (steamId != null) {
                    if (!gotHero) {
                        String[] heroUrls = {
                                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_hero_2x.jpg",
                                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/library_hero.jpg"
                        };
                        for (String u : heroUrls) {
                            byte[] clean = processHeroBytes(download(u));
                            if (clean != null) {
                                writeAtomically(new File(d, "hero_v5.jpg"), clean);
                                gotHero = true;
                                break;
                            }
                        }
                    }
                    if (!gotLogo) {
                        String[] logoUrls = {
                                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/logo_2x.png",
                                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/logo.png"
                        };
                        for (String u : logoUrls) {
                            byte[] clean = processLogoBytes(download(u));
                            if (clean != null) {
                                writeAtomically(new File(d, "logo_v5.png"), clean);
                                gotLogo = true;
                                break;
                            }
                        }
                    }
                }

                // --- SOURCE 2: LaunchBox GamesDB (multi-platform merged across top 3 matching IDs!) ---
                // Fixes Switch/Switch 2 exclusives AND indies like BALL x PIT whose Switch entry has 0 images
                // while their Windows/PS5/Switch 2 entry has full Clear Logos and Fanart - Backgrounds.
                List<String> lbGameplayFallback = Collections.emptyList();
                if (!gotHero || !gotLogo) {
                    LaunchBoxArt lb = findLaunchBoxArt(variants, isSwitch2, !gotHero, !gotLogo);
                    if (lb != null) {
                        lbGameplayFallback = lb.screenshots;
                        if (!gotLogo && !lb.clearLogos.isEmpty()) {
                            for (int i = 0; i < Math.min(3, lb.clearLogos.size()); i++) {
                                byte[] clean = processLogoBytes(download(lb.clearLogos.get(i)));
                                if (clean != null) {
                                    writeAtomically(new File(d, "logo_v5.png"), clean);
                                    gotLogo = true;
                                    break;
                                }
                            }
                        }
                        if (!gotHero && !lb.fanarts.isEmpty()) {
                            for (int i = 0; i < Math.min(3, lb.fanarts.size()); i++) {
                                byte[] clean = processHeroBytes(download(lb.fanarts.get(i)));
                                if (clean != null) {
                                    writeAtomically(new File(d, "hero_v5.jpg"), clean);
                                    gotHero = true;
                                    break;
                                }
                            }
                        }
                    }
                }

                // --- SOURCE 3: HD 16:9 Gameplay Screenshots (LaunchBox then Steam — always textless) ---
                if (!gotHero && !lbGameplayFallback.isEmpty()) {
                    for (int i = 0; i < Math.min(3, lbGameplayFallback.size()); i++) {
                        byte[] clean = processHeroBytes(download(lbGameplayFallback.get(i)));
                        if (clean != null) {
                            writeAtomically(new File(d, "hero_v5.jpg"), clean);
                            gotHero = true;
                            break;
                        }
                    }
                }
                if (!gotHero && steamId != null) {
                    String shotUrl = findSteamScreenshotUrl(steamId);
                    if (shotUrl != null) {
                        byte[] clean = processHeroBytes(download(shotUrl));
                        if (clean != null) {
                            writeAtomically(new File(d, "hero_v5.jpg"), clean);
                            gotHero = true;
                        }
                    }
                    if (!gotHero) {
                        byte[] clean = processHeroBytes(download(
                                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/" + steamId + "/page_bg_generated_v6b.jpg"));
                        if (clean != null) {
                            writeAtomically(new File(d, "hero_v5.jpg"), clean);
                            gotHero = true;
                        }
                    }
                }

                // --- SOURCE 4: Wikidata P154 Official Logo + English Wikipedia Article Images ---
                if (!gotLogo) {
                    String wikiLogoUrl = findWikipediaOrWikidataLogoUrl(variants);
                    if (wikiLogoUrl != null) {
                        byte[] clean = processLogoBytes(download(wikiLogoUrl));
                        if (clean != null) {
                            writeAtomically(new File(d, "logo_v5.png"), clean);
                            gotLogo = true;
                        }
                    }
                }

                // --- SOURCE 5: Wikimedia Commons / Wikipedia File Namespace Search ---
                if (!gotLogo) {
                    String commonsUrl = findWikimediaLogoUrl(variants);
                    if (commonsUrl != null) {
                        byte[] clean = processLogoBytes(download(commonsUrl));
                        if (clean != null) {
                            writeAtomically(new File(d, "logo_v5.png"), clean);
                            gotLogo = true;
                        }
                    }
                }

                // Tidy older cache revisions once upgraded
                if (gotHero) {
                    deleteQuiet(new File(d, "hero.jpg"));
                    deleteQuiet(new File(d, "hero_v3.jpg"));
                    deleteQuiet(new File(d, "hero_v4.jpg"));
                }
                if (gotLogo) {
                    deleteQuiet(new File(d, "logo.png"));
                    deleteQuiet(new File(d, "logo_v4.png"));
                }
                deleteQuiet(new File(d, ".checked_v3"));
                deleteQuiet(new File(d, ".checked_v4"));

                try {
                    writeAtomically(stamp, (gotHero + "," + gotLogo).getBytes(StandardCharsets.UTF_8));
                } catch (Throwable ignored) {}

                List<Callback> waiters = IN_FLIGHT.remove(tid);
                if (waiters != null && !waiters.isEmpty() && (gotHero || gotLogo)) {
                    Bitmap hero = loadCachedHero(app, tid);
                    Bitmap logo = loadCachedLogo(app, tid);
                    synchronized (waiters) {
                        for (Callback w : waiters) {
                            if (w == null) continue;
                            try { w.onReady(hero, logo); } catch (Throwable ignored) {}
                        }
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "launch art fetch failed for " + tid + " (" + name + "): " + t.getMessage());
            } finally {
                IN_FLIGHT.remove(tid);
            }
        });
    }

    private static void deleteQuiet(File f) {
        if (f != null && f.isFile()) {
            try { f.delete(); } catch (Throwable ignored) {}
        }
    }

    // ---- SteamGridDB API v2 (optional user API key) ----

    private static Integer findSteamGridDbGameId(List<String> variants, String apiKey) {
        String cacheKey = variants.isEmpty() ? "" : norm(variants.get(0));
        Integer cached = SGDB_ID_CACHE.get(cacheKey);
        if (cached != null) return cached > 0 ? cached : null;
        for (int vi = 0; vi < Math.min(3, variants.size()); vi++) {
            String q = variants.get(vi);
            try {
                byte[] raw = downloadWithBearer(SGDB_API + "/search/autocomplete/" + encodePathSegment(q), apiKey);
                if (raw == null) continue;
                JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                if (!root.optBoolean("success", false)) continue;
                JSONArray data = root.optJSONArray("data");
                if (data == null || data.length() == 0) continue;
                int bestId = -1;
                int bestScore = 0;
                for (int i = 0; i < Math.min(10, data.length()); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) continue;
                    int id = item.optInt("id", -1);
                    String nm = item.optString("name", "");
                    if (id <= 0 || nm.isEmpty()) continue;
                    int sc = bestVariantScore(variants, norm(nm));
                    if (item.optBoolean("verified", false)) sc += 5;
                    if (sc > bestScore) { bestScore = sc; bestId = id; }
                }
                if (bestScore >= 72 && bestId > 0) {
                    if (!cacheKey.isEmpty()) SGDB_ID_CACHE.put(cacheKey, bestId);
                    return bestId;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static List<String> fetchSteamGridDbAssets(int gameId, String kind, String apiKey) {
        List<ScoredUrl> scored = new ArrayList<>();
        try {
            String url = SGDB_API + "/" + kind + "/game/" + gameId + "?types=static&nsfw=false&humor=false";
            byte[] raw = downloadWithBearer(url, apiKey);
            if (raw == null) return Collections.emptyList();
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            if (!root.optBoolean("success", false)) return Collections.emptyList();
            JSONArray data = root.optJSONArray("data");
            if (data == null || data.length() == 0) return Collections.emptyList();
            for (int i = 0; i < Math.min(15, data.length()); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String u = item.optString("url", "");
                if (u.isEmpty()) continue;
                int score = item.optInt("score", 0) * 10 + item.optInt("upvotes", 0);
                String style = item.optString("style", "").toLowerCase(Locale.ROOT);
                String lang = item.optString("language", "").toLowerCase(Locale.ROOT);
                if ("logos".equals(kind)) {
                    if (style.equals("official")) score += 80;
                    else if (style.equals("custom")) score += 20;
                    if (lang.isEmpty() || lang.equals("en")) score += 30;
                } else {
                    if (style.equals("alternate") || style.equals("blurred")) score -= 25;
                    int w = item.optInt("width", 0);
                    int h = item.optInt("height", 0);
                    if (w >= 1920 && h >= 620) score += 25;
                }
                scored.add(new ScoredUrl(u, score));
            }
            Collections.sort(scored, (a, b) -> Integer.compare(b.score, a.score));
        } catch (Throwable ignored) {}
        List<String> out = new ArrayList<>(scored.size());
        for (ScoredUrl s : scored) out.add(s.url);
        return out;
    }

    // ---- LaunchBox GamesDB (multi-platform merged lookup) ----

    private static final class LaunchBoxArt {
        final List<String> clearLogos = new ArrayList<>();
        final List<String> fanarts = new ArrayList<>();
        final List<String> screenshots = new ArrayList<>();
    }

    private static final class ScoredUrl {
        final String url;
        final int score;
        ScoredUrl(String url, int score) { this.url = url; this.score = score; }
    }

    private static final class ScoredGame {
        final String id;
        final int score;
        ScoredGame(String id, int score) { this.id = id; this.score = score; }
    }

    private static LaunchBoxArt findLaunchBoxArt(List<String> variants, boolean isSwitch2, boolean wantHero, boolean wantLogo) {
        List<ScoredGame> candidates = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();

        for (int vi = 0; vi < Math.min(2, variants.size()); vi++) {
            String q = variants.get(vi);
            try {
                String url = "https://gamesdb.launchbox-app.com/games/results/" + encodePathSegment(q);
                byte[] raw = download(url);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                Matcher m = LB_CARD_RE.matcher(html);
                int seen = 0;
                while (m.find() && seen < 28) {
                    seen++;
                    String gid = m.group(1);
                    String inner = m.group(2);
                    if (gid == null || inner == null || !seenIds.add(gid)) continue;

                    String flat = HTML_TAG_RE.matcher(inner).replaceAll("\n");
                    String[] lines = flat.split("\n");
                    String cardTitle = null;
                    String cardPlatform = "";
                    StringBuilder rest = new StringBuilder();
                    for (String ln : lines) {
                        String t = decodeHtmlEntities(ln).trim();
                        if (t.isEmpty()) continue;
                        if (cardTitle == null) {
                            cardTitle = t;
                        } else if (cardPlatform.isEmpty() && !t.equalsIgnoreCase("Add to collection")) {
                            cardPlatform = t;
                        } else {
                            rest.append(' ').append(t);
                        }
                    }
                    if (cardTitle == null) continue;

                    int titleScore = bestVariantScore(variants, norm(cardTitle));
                    if (titleScore < 70) continue;

                    String platLow = cardPlatform.toLowerCase(Locale.ROOT);
                    String metaLow = (cardTitle + " " + rest).toLowerCase(Locale.ROOT);
                    int bonus = 0;

                    if (isSwitch2 && platLow.contains("switch 2")) bonus += 24;
                    else if (!isSwitch2 && platLow.equals("nintendo switch")) bonus += 20;
                    else if (platLow.contains("switch")) bonus += 16;
                    else if (platLow.contains("windows") || platLow.contains("playstation 5") || platLow.contains("playstation 4")) bonus += 12;
                    else if (platLow.contains("game boy") || platLow.contains("nes") || platLow.contains("snes") || platLow.contains("nintendo 64")) bonus -= 12;

                    if (metaLow.contains("rom hack") || metaLow.contains("homebrew") || metaLow.contains("fan game")) bonus -= 55;
                    if (metaLow.contains("demake") || metaLow.contains("prototype") || metaLow.contains("soundtrack")) bonus -= 45;
                    if (metaLow.contains(" demo") && !norm(variants.get(0)).contains("demo")) bonus -= 35;
                    if (metaLow.contains("released")) bonus += 6;

                    int total = titleScore + bonus;
                    if (total >= 75) {
                        candidates.add(new ScoredGame(gid, total));
                    }
                }
                if (candidates.size() >= 3) break;
            } catch (Throwable ignored) {}
        }

        if (candidates.isEmpty()) return null;
        Collections.sort(candidates, (a, b) -> Integer.compare(b.score, a.score));

        List<ScoredUrl> logos = new ArrayList<>();
        List<ScoredUrl> fanarts = new ArrayList<>();
        List<ScoredUrl> shots = new ArrayList<>();
        LinkedHashSet<String> seenUrls = new LinkedHashSet<>();

        // Check up to the top 3 matching platform entries (e.g. Switch -> Windows -> Switch 2) so games whose
        // Switch entry has 0 images (like BALL x PIT) still pull Clear Logos & Fanart from their Windows/PS5 entry!
        for (int ci = 0; ci < Math.min(3, candidates.size()); ci++) {
            boolean enoughHero = !wantHero || !fanarts.isEmpty();
            boolean enoughLogo = !wantLogo || !logos.isEmpty();
            if (enoughHero && enoughLogo) break;
            ScoredGame g = candidates.get(ci);
            try {
                byte[] raw = download("https://gamesdb.launchbox-app.com/games/images/" + g.id);
                if (raw == null) continue;
                String html = new String(raw, StandardCharsets.UTF_8);
                int platTie = (3 - ci) * 3;
                Matcher im = LB_IMG_RE.matcher(html);
                while (im.find()) {
                    String imgUrl = im.group(1);
                    String dt = decodeHtmlEntities(im.group(2));
                    if (imgUrl == null || dt == null || !seenUrls.add(imgUrl)) continue;
                    String dtl = dt.toLowerCase(Locale.ROOT);
                    int regScore = launchBoxRegionScore(dtl) + platTie;

                    if (dtl.contains("clear logo")) {
                        logos.add(new ScoredUrl(imgUrl, regScore + (imgUrl.endsWith(".png") ? 10 : 0)));
                    } else if (dtl.contains("fanart - background")) {
                        fanarts.add(new ScoredUrl(imgUrl, regScore));
                    } else if (dtl.contains("screenshot - gameplay")) {
                        shots.add(new ScoredUrl(imgUrl, regScore));
                    }
                }
            } catch (Throwable ignored) {}
        }

        Comparator<ScoredUrl> desc = (a, b) -> Integer.compare(b.score, a.score);
        Collections.sort(logos, desc);
        Collections.sort(fanarts, desc);
        Collections.sort(shots, desc);

        LaunchBoxArt out = new LaunchBoxArt();
        for (ScoredUrl s : logos) out.clearLogos.add(s.url);
        for (ScoredUrl s : fanarts) out.fanarts.add(s.url);
        for (ScoredUrl s : shots) out.screenshots.add(s.url);
        return out;
    }

    private static int launchBoxRegionScore(String dtl) {
        if (dtl.contains("(north america)") || dtl.contains("(united states)")) return 40;
        if (dtl.contains("(world)")) return 35;
        if (dtl.contains("(europe)") || dtl.contains("(united kingdom)") || dtl.contains("(australia)")) return 28;
        if (!dtl.contains("(")) return 25;
        if (dtl.contains("(japan)") || dtl.contains("(korea)") || dtl.contains("(china)") || dtl.contains("(taiwan)")) return 5;
        return 15;
    }

    // ---- Steam Store API ----

    private static Integer findSteamAppId(List<String> variants) {
        String cacheKey = variants.isEmpty() ? "" : norm(variants.get(0));
        Integer cached = STEAM_ID_CACHE.get(cacheKey);
        if (cached != null) return cached > 0 ? cached : null;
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
                for (int i = 0; i < Math.min(items.length(), 10); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    String rawName = it.optString("name", "");
                    String cand = norm(rawName);
                    int id = it.optInt("id", -1);
                    if (id <= 0 || cand.isEmpty()) continue;
                    int sc = bestVariantScore(variants, cand);
                    String low = rawName.toLowerCase(Locale.ROOT);
                    if (low.contains("soundtrack") || low.contains("artbook") || low.contains("season pass") || low.contains("dlc") || low.contains("content pack")) sc -= 35;
                    if (low.contains("demo") && !norm(variants.get(0)).contains("demo")) sc -= 25;
                    if (sc > bestScore) { bestScore = sc; bestId = id; }
                }
                if (bestScore >= 76 && bestId > 0) {
                    if (!cacheKey.isEmpty()) STEAM_ID_CACHE.put(cacheKey, bestId);
                    return bestId;
                }
            } catch (Throwable ignored) {}
        }
        if (!cacheKey.isEmpty()) STEAM_ID_CACHE.put(cacheKey, -1);
        return null;
    }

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
            int idx = shots.length() >= 2 ? 1 : 0;
            JSONObject pick = shots.optJSONObject(idx);
            String full = pick != null ? pick.optString("path_full", "") : "";
            if (full.isEmpty() && idx > 0) {
                pick = shots.optJSONObject(0);
                full = pick != null ? pick.optString("path_full", "") : "";
            }
            return full.isEmpty() ? null : full;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- Wikidata P154 + English Wikipedia Article Logos ----

    private static String findWikipediaOrWikidataLogoUrl(List<String> variants) {
        for (int vi = 0; vi < Math.min(2, variants.size()); vi++) {
            String q = variants.get(vi);
            try {
                String searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch="
                        + URLEncoder.encode(q + " video game", "UTF-8") + "&srlimit=4&format=json";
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
                if (bestPage == null || bestPageScore < 68) continue;

                String pageUrl = "https://en.wikipedia.org/w/api.php?action=query&titles="
                        + URLEncoder.encode(bestPage, "UTF-8")
                        + "&prop=pageprops|images&ppprop=wikibase_item&imlimit=100&format=json";
                byte[] iRaw = download(pageUrl);
                if (iRaw == null) continue;
                JSONObject iRoot = new JSONObject(new String(iRaw, StandardCharsets.UTF_8));
                JSONObject iQuery = iRoot.optJSONObject("query");
                JSONObject pages = iQuery != null ? iQuery.optJSONObject("pages") : null;
                if (pages == null) continue;

                Iterator<String> pk = pages.keys();
                while (pk.hasNext()) {
                    JSONObject page = pages.optJSONObject(pk.next());
                    if (page == null) continue;

                    JSONObject pp = page.optJSONObject("pageprops");
                    String qid = pp != null ? pp.optString("wikibase_item", "") : "";
                    if (!qid.isEmpty()) {
                        String wdFile = fetchWikidataP154(qid);
                        if (wdFile != null && !isBadLogoFile(wdFile.toLowerCase(Locale.ROOT), norm(q))) {
                            String url = resolveWikiImageUrl("https://commons.wikimedia.org/w/api.php", "File:" + wdFile);
                            if (url == null) url = resolveWikiImageUrl("https://en.wikipedia.org/w/api.php", "File:" + wdFile);
                            if (url != null) return url;
                        }
                    }

                    JSONArray imgs = page.optJSONArray("images");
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
                        if (fl.contains("monochrome") || fl.contains("black")) sc -= 12;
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

    private static String fetchWikidataP154(String qid) {
        try {
            byte[] raw = download("https://www.wikidata.org/w/api.php?action=wbgetclaims&entity="
                    + URLEncoder.encode(qid, "UTF-8") + "&property=P154&format=json");
            if (raw == null) return null;
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject claims = root.optJSONObject("claims");
            JSONArray p154 = claims != null ? claims.optJSONArray("P154") : null;
            if (p154 == null || p154.length() == 0) return null;
            String best = null;
            for (int i = 0; i < p154.length(); i++) {
                JSONObject c = p154.optJSONObject(i);
                JSONObject snak = c != null ? c.optJSONObject("mainsnak") : null;
                JSONObject dv = snak != null ? snak.optJSONObject("datavalue") : null;
                String val = dv != null ? dv.optString("value", "") : "";
                if (val.isEmpty()) continue;
                String low = val.toLowerCase(Locale.ROOT);
                if (!low.endsWith(".png") && !low.endsWith(".svg")) continue;
                if (best == null || (best.toLowerCase(Locale.ROOT).contains("monochrome") && !low.contains("monochrome"))) {
                    best = val;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolveWikiImageUrl(String host, String fileTitle) {
        try {
            String url = host + "?action=query&titles=" + URLEncoder.encode(fileTitle, "UTF-8")
                    + "&prop=imageinfo&iiprop=url|mime&iiurlwidth=960&format=json";
            byte[] raw = download(url);
            if (raw == null) return null;
            JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONObject query = root.optJSONObject("query");
            JSONObject pages = query != null ? query.optJSONObject("pages") : null;
            if (pages == null) return null;
            Iterator<String> keys = pages.keys();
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
        if (fl.contains("nintendo switch logo") && !wantNorm.contains("nintendo switch")) return true;
        return fl.contains("commons-logo") || fl.contains("wikipedia") || fl.contains("wikimedia")
                || fl.contains("unity_logo") || fl.contains("unreal_engine") || fl.contains("pegi")
                || fl.contains("esrb") || fl.contains("cero_") || fl.contains("ambox")
                || fl.contains("padlock") || fl.contains("question_book") || fl.contains("flag_of_")
                || fl.contains("symbol_star") || fl.contains("featured_article_star") || fl.contains("good_article");
    }

    private static String findWikimediaLogoUrl(List<String> variants) {
        String[] hosts = {
                "https://commons.wikimedia.org/w/api.php",
                "https://en.wikipedia.org/w/api.php"
        };
        for (int vi = 0; vi < Math.min(2, variants.size()); vi++) {
            String q = variants.get(vi);
            String want = norm(q);
            for (String host : hosts) {
                try {
                    String url = host + "?action=query&generator=search&gsrnamespace=6&gsrsearch="
                            + URLEncoder.encode(q + " logo", "UTF-8")
                            + "&gsrlimit=12&prop=imageinfo&iiprop=url|mime|size&iiurlwidth=960&format=json";
                    byte[] raw = download(url);
                    if (raw == null) continue;
                    JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                    JSONObject query = root.optJSONObject("query");
                    JSONObject pages = query != null ? query.optJSONObject("pages") : null;
                    if (pages == null) continue;
                    String bestUrl = null;
                    int bestScore = 0;
                    Iterator<String> keys = pages.keys();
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
                        if (tl.contains("monochrome")) sc -= 12;
                        if (sc > bestScore) {
                            bestScore = sc;
                            bestUrl = imgUrl;
                        }
                    }
                    if (bestScore >= 64 && bestUrl != null) return bestUrl;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    // ---- Image validation, trimming, and optimization ----

    private static byte[] processHeroBytes(byte[] data) {
        if (data == null || data.length < 2048) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w < 640 || h < 320) return null;
            float aspect = w / (float) h;
            if (aspect < 1.15f) return null;

            if (w <= MAX_HERO_W && data.length <= 1500 * 1024 && isJpeg(data)) {
                return data;
            }
            BitmapFactory.Options dec = new BitmapFactory.Options();
            dec.inScaled = false;
            int s = 1;
            while (w / (s * 2) >= MAX_HERO_W) s *= 2;
            dec.inSampleSize = s;
            Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, dec);
            if (bm == null) return null;
            try {
                Bitmap out = bm;
                if (bm.getWidth() > MAX_HERO_W) {
                    int nh = Math.max(1, Math.round(bm.getHeight() * (MAX_HERO_W / (float) bm.getWidth())));
                    out = Bitmap.createScaledBitmap(bm, MAX_HERO_W, nh, true);
                }
                try {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream(96 * 1024);
                    if (!out.compress(Bitmap.CompressFormat.JPEG, 90, bos)) return null;
                    return bos.toByteArray();
                } finally {
                    if (out != bm) out.recycle();
                }
            } finally {
                bm.recycle();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static byte[] processLogoBytes(byte[] data) {
        if (data == null || data.length < 256) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            int ow = bounds.outWidth, oh = bounds.outHeight;
            if (ow < 80 || oh < 32) return null;

            BitmapFactory.Options dec = new BitmapFactory.Options();
            dec.inScaled = false;
            dec.inPreferredConfig = Bitmap.Config.ARGB_8888;
            int s = 1;
            while (s < 8 && (ow / (s * 2) >= MAX_LOGO_W || oh / (s * 2) >= MAX_LOGO_H * 2)) s *= 2;
            dec.inSampleSize = s;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, dec);
            if (bmp == null) return null;
            try {
                if (!bmp.hasAlpha()) return null;
                int w = bmp.getWidth(), h = bmp.getHeight();
                if (w < 64 || h < 24) return null;

                int[] px = new int[w * h];
                bmp.getPixels(px, 0, w, 0, 0, w, h);

                int[] edgeSamples = {
                        px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1],
                        px[w / 2], px[(h - 1) * w + w / 2],
                        px[(h / 2) * w], px[(h / 2) * w + w - 1]
                };
                int transparentEdges = 0;
                for (int p : edgeSamples) {
                    if (((p >>> 24) & 0xFF) < 200) transparentEdges++;
                }
                if (transparentEdges < 2) return null;

                int minX = w, minY = h, maxX = -1, maxY = -1;
                int opaqueCount = 0;
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        int a = (px[row + x] >>> 24) & 0xFF;
                        if (a >= 16) {
                            opaqueCount++;
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }
                if (maxX <= minX || maxY <= minY) return null;
                int cw = maxX - minX + 1;
                int ch = maxY - minY + 1;
                if (cw < 64 || ch < 20) return null;
                if (opaqueCount / (float) (cw * ch) < 0.02f) return null;

                int x0 = Math.max(0, minX - 2);
                int y0 = Math.max(0, minY - 2);
                int x1 = Math.min(w, maxX + 3);
                int y1 = Math.min(h, maxY + 3);
                int tw = x1 - x0;
                int th = y1 - y0;

                Bitmap cropped = Bitmap.createBitmap(bmp, x0, y0, tw, th);
                try {
                    Bitmap finalBm = cropped;
                    if (tw > MAX_LOGO_W || th > MAX_LOGO_H) {
                        float scale = Math.min(MAX_LOGO_W / (float) tw, MAX_LOGO_H / (float) th);
                        int nw = Math.max(1, Math.round(tw * scale));
                        int nh = Math.max(1, Math.round(th * scale));
                        finalBm = Bitmap.createScaledBitmap(cropped, nw, nh, true);
                    }
                    try {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream(32 * 1024);
                        if (!finalBm.compress(Bitmap.CompressFormat.PNG, 100, bos)) return null;
                        return bos.toByteArray();
                    } finally {
                        if (finalBm != cropped) finalBm.recycle();
                    }
                } finally {
                    if (cropped != bmp) cropped.recycle();
                }
            } finally {
                bmp.recycle();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isJpeg(byte[] d) {
        return d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF;
    }

    // ---- Title Normalization & Strict Numeral-Aware Matching ----

    private static List<String> searchVariants(String name) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        set.add(name);
        // Strip edition suffixes even when preceded by ": " or " - " (e.g. "Rayman Legends: Definitive Edition" -> "Rayman Legends")
        String stripped = name
                .replaceAll("(?i)[\\s:\\-–—+]*\\b(Nintendo\\s+Switch(\\s+2)?\\s+Edition|Definitive\\s+Edition|Complete\\s+Edition|Special\\s+Edition|Ultimate\\s+Edition|Anniversary\\s+Edition|Game\\s+of\\s+the\\s+Year\\s+Edition|Collector'?s\\s+Edition|Deluxe\\s+Edition|Deluxe|Remastered|HD\\s+Remaster|HD|\\+\\s*Bowser'?s\\s+Fury|\\+\\s*Rabbids.*)\\b.*", "")
                .replaceAll("[:\\-–—+\\s]+$", "").trim();
        if (stripped.length() >= 3) set.add(stripped);
        int colon = stripped.indexOf(':');
        if (colon > 2) {
            String mainPart = stripped.substring(0, colon).trim();
            String subPart = stripped.substring(colon + 1).trim();
            if (mainPart.length() >= 4 && !mainPart.equalsIgnoreCase("the legend of zelda")) set.add(mainPart);
            if (subPart.length() >= 5) set.add(subPart);
        }
        return new ArrayList<>(set);
    }

    private static int bestVariantScore(List<String> variants, String cand) {
        int best = 0;
        for (int i = 0; i < variants.size(); i++) {
            int sc = matchScore(norm(variants.get(i)), cand);
            if (i > 0) sc -= 4;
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
        String raw = cleanName(s).toLowerCase(Locale.ROOT)
                .replace("&", " and ")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").trim();
        if (raw.isEmpty()) return "";
        String[] parts = raw.split(" ");
        StringBuilder sb = new StringBuilder(raw.length());
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(normalizeToken(p));
        }
        return sb.toString();
    }

    private static String normalizeToken(String t) {
        switch (t) {
            case "ii": return "2";
            case "iii": return "3";
            case "iv": return "4";
            case "vi": return "6";
            case "vii": return "7";
            case "viii": return "8";
            case "ix": return "9";
            case "dx": return "deluxe";
            default: return t;
        }
    }

    private static boolean isNumericToken(String t) {
        if (t.isEmpty()) return false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    private static int matchScore(String want, String cand) {
        if (want.isEmpty() || cand.isEmpty()) return 0;
        if (want.equals(cand)) return 100;

        String[] wt = want.split(" ");
        String[] ct = cand.split(" ");

        int numPenalty = 0;
        for (String w : wt) {
            if (isNumericToken(w) && !containsToken(ct, w)) numPenalty += 38;
        }
        for (String c : ct) {
            if (isNumericToken(c) && !containsToken(wt, c)) numPenalty += 28;
        }

        int base;
        if ((cand.startsWith(want + " ") || want.startsWith(cand + " ")) && numPenalty == 0) {
            int diff = Math.abs(want.length() - cand.length());
            base = Math.max(66, 94 - diff);
        } else {
            int hit = 0;
            int totalW = 0;
            for (String w : wt) {
                if (w.equals("the") || w.equals("of") || w.equals("and")) continue;
                totalW++;
                if (containsToken(ct, w)) hit++;
            }
            int totalC = 0;
            for (String c : ct) {
                if (c.equals("the") || c.equals("of") || c.equals("and")) continue;
                totalC++;
            }
            int denom = Math.max(1, Math.max(totalW, totalC));
            base = (hit * 100) / denom;
        }
        return Math.max(0, base - numPenalty);
    }

    private static boolean containsToken(String[] arr, String target) {
        for (String s : arr) if (target.equals(s)) return true;
        return false;
    }

    private static String encodePathSegment(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static String decodeHtmlEntities(String s) {
        return s.replace("&amp;", "&")
                .replace("&#x27;", "'")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
    }

    // ---- HTTP & Disk I/O ----

    private static byte[] download(String urlStr) {
        return downloadWithBearer(urlStr, null);
    }

    private static byte[] downloadWithBearer(String urlStr, String bearerToken) {
        if (urlStr == null || urlStr.isEmpty()) return null;
        HttpURLConnection conn = null;
        try {
            String cur = urlStr;
            for (int hops = 0; hops < 4; hops++) {
                conn = (HttpURLConnection) new URL(cur).openConnection();
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                if (bearerToken != null && !bearerToken.isEmpty() && cur.startsWith(SGDB_API)) {
                    conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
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
                try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream(32768)) {
                    byte[] buf = new byte[16384];
                    int n, total = 0;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_BYTES) return null;
                        out.write(buf, 0, n);
                    }
                    return out.toByteArray();
                }
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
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
            o.inScaled = false;
            while (o.inSampleSize < 16 && (b.outWidth / (o.inSampleSize * 2) >= maxW || b.outHeight / (o.inSampleSize * 2) >= maxH)) {
                o.inSampleSize *= 2;
            }
            Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
            if (bm != null) bm.setDensity(Bitmap.DENSITY_NONE);
            return bm;
        } catch (Throwable ignored) {
            return null;
        }
    }
}

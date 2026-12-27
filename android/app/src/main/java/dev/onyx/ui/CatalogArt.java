package dev.onyx.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Disk-cached runtime artwork fetcher for Prism Native:
 * - Resolves genuine square covers and wide 16:9 background banners for every supported Switch 1 and Switch 2 title
 *   from {@code assets/catalog_art_urls.tsv} (plus tinfoil.media fallback for Switch 1 title IDs).
 * - Never bundles copyrighted game cover images in the APK/repo; fetches on demand on the user's device
 *   and caches locally under {@code files/catalog_art/} so subsequent loads are instant and offline.
 */
public final class CatalogArt {
    private CatalogArt() {}

    private static final String USER_AGENT = "PrismNative/0.4.6 (https://github.com/1738cordless/Prism-Native)";
    private static final int MAX_COVER_PX = 512;
    private static final int MAX_BANNER_PX = 1280;

    private static final LruCache<String, Bitmap> COVER_MEM = new LruCache<>(160);
    private static final Set<String> COVER_FAILED = ConcurrentHashMap.newKeySet();
    private static final Set<String> BANNER_INFLIGHT = ConcurrentHashMap.newKeySet();
    private static final Set<String> BANNER_FAILED = ConcurrentHashMap.newKeySet();

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "prism-catalog-art");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 2);
        return t;
    });

    private static volatile Map<String, String[]> urlMap;

    private static Map<String, String[]> urls(Context c) {
        Map<String, String[]> m = urlMap;
        if (m != null) return m;
        synchronized (CatalogArt.class) {
            if (urlMap != null) return urlMap;
            Map<String, String[]> loaded = new HashMap<>(384);
            try (InputStream in = c.getApplicationContext().getAssets().open("catalog_art_urls.tsv");
                 BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String[] p = line.split("\t", -1);
                    if (p.length >= 2 && !p[0].isEmpty() && !p[1].isEmpty()) {
                        String id = p[0].trim().toUpperCase(Locale.ROOT);
                        String cover = p[1].trim();
                        String banner = (p.length >= 3 && !p[2].trim().isEmpty()) ? p[2].trim() : cover;
                        loaded.put(id, new String[] { cover, banner });
                    }
                }
            } catch (Throwable ignored) {}
            urlMap = loaded;
            return loaded;
        }
    }

    public static void clearCache() {
        COVER_MEM.evictAll();
    }

    private static File cacheDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "catalog_art");
    }

    public static File coverFile(Context c, String titleId) {
        return new File(cacheDir(c), titleId.toUpperCase(Locale.ROOT) + ".jpg");
    }

    public static File bannerFile(Context c, String titleId) {
        return new File(cacheDir(c), titleId.toUpperCase(Locale.ROOT) + "_banner.jpg");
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

    /** Asynchronously loads a cover from memory, disk cache, or public artwork URL, caching it locally. */
    public static void loadCoverAsync(Context c, String titleId, Consumer<Bitmap> done) {
        if (c == null || titleId == null || titleId.isEmpty()) return;
        final String id = titleId.toUpperCase(Locale.ROOT);
        Bitmap hit = peekCover(id);
        if (hit != null && !hit.isRecycled()) {
            done.accept(hit);
            return;
        }
        if (COVER_FAILED.contains(id)) return;
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            Bitmap bm = loadCoverSync(app, id);
            if (bm == null) {
                bm = fetchAndStore(app, id, false);
                if (bm != null) COVER_MEM.put(id, bm);
                else COVER_FAILED.add(id);
            }
            if (bm != null) {
                final Bitmap ready = bm;
                UI.post(() -> done.accept(ready));
            }
        });
    }

    /** Asynchronously ensures a wide background banner is cached on disk and notifies {@code onReady} when saved. */
    public static void prefetchBanner(Context c, String titleId, Runnable onReady) {
        if (c == null || titleId == null || titleId.isEmpty()) return;
        final String id = titleId.toUpperCase(Locale.ROOT);
        File f = bannerFile(c, id);
        if (f.isFile() && f.length() > 128) return;
        if (BANNER_FAILED.contains(id) || !BANNER_INFLIGHT.add(id)) return;
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try {
                Bitmap bm = fetchAndStore(app, id, true);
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

    private static Bitmap fetchAndStore(Context app, String id, boolean isBanner) {
        String[] pair = urls(app).get(id);
        String primary = pair != null ? (isBanner ? pair[1] : pair[0]) : null;
        String secondary = null;
        if (id.startsWith("01") && id.length() == 16) {
            secondary = isBanner
                    ? "https://tinfoil.media/ti/" + id + "/1280/720/"
                    : "https://tinfoil.media/ti/" + id + "/256/256/";
        }
        byte[] bytes = downloadBytes(primary);
        if (bytes == null && secondary != null && !secondary.equals(primary)) {
            bytes = downloadBytes(secondary);
        }
        if (bytes == null || bytes.length < 128) return null;

        int maxPx = isBanner ? MAX_BANNER_PX : MAX_COVER_PX;
        Bitmap bm = decodeSampled(bytes, maxPx);
        if (bm == null) return null;

        File dir = cacheDir(app);
        if (!dir.isDirectory()) dir.mkdirs();
        File dst = isBanner ? bannerFile(app, id) : coverFile(app, id);
        File tmp = new File(dir, dst.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            bm.compress(Bitmap.CompressFormat.JPEG, isBanner ? 86 : 88, out);
            out.flush();
            if (!tmp.renameTo(dst)) {
                tmp.delete();
            }
        } catch (Throwable ignored) {
            tmp.delete();
        }
        return bm;
    }

    private static byte[] downloadBytes(String urlStr) {
        if (urlStr == null || urlStr.isEmpty()) return null;
        HttpURLConnection conn = null;
        try {
            String cur = urlStr;
            for (int hops = 0; hops < 4; hops++) {
                conn = (HttpURLConnection) new URL(cur).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(9000);
                conn.setRequestProperty("User-Agent", USER_AGENT);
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
                        if (total > 8 * 1024 * 1024) return null;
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

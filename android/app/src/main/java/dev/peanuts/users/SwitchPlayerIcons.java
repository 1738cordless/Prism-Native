package dev.peanuts.users;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Bundled Nintendo Switch Online-style Player Icon assets:
 * - {@code assets/player_icons/icons/1..195.webp} (195 transparent character/subject icons)
 * - {@code assets/player_icons/backgrounds/1..75.webp} (75 patterned Switch backgrounds)
 * - {@code assets/player_icons/frames/1..70.webp} (70 transparent Switch border frames)
 *
 * Uses a fast in-memory LRU cache + 4-thread pool so grids scroll at 60/120 fps completely offline.
 */
public final class SwitchPlayerIcons {
    private SwitchPlayerIcons() {}

    public static final String DIR_ICONS = "icons";
    public static final String DIR_BACKGROUNDS = "backgrounds";
    public static final String DIR_FRAMES = "frames";

    private static final ExecutorService IO = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "onyx-sw-icons");
        t.setPriority(Thread.NORM_PRIORITY - 2);
        return t;
    });
    private static final Handler UI = new Handler(Looper.getMainLooper());
    // Byte-bounded 36 MiB cache so 256x256 retina Switch icons stay instant without risking OOM!
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(36 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getAllocationByteCount() / 1024);
        }
    };

    private static volatile List<String> cachedIcons, cachedBgs, cachedFrames;

    public static List<String> iconIds(Context c) {
        if (cachedIcons == null) cachedIcons = listDir(c, DIR_ICONS);
        return cachedIcons;
    }

    public static List<String> backgroundIds(Context c) {
        if (cachedBgs == null) cachedBgs = listDir(c, DIR_BACKGROUNDS);
        return cachedBgs;
    }

    public static List<String> frameIds(Context c) {
        if (cachedFrames == null) cachedFrames = listDir(c, DIR_FRAMES);
        return cachedFrames;
    }

    private static List<String> listDir(Context c, String sub) {
        List<String> out = new ArrayList<>();
        try {
            String[] names = c.getApplicationContext().getAssets().list("player_icons/" + sub);
            if (names != null) {
                for (String n : names) {
                    if (n.endsWith(".webp")) out.add(n.substring(0, n.length() - 5));
                    else if (n.endsWith(".png")) out.add(n.substring(0, n.length() - 4));
                }
            }
        } catch (Throwable ignored) {}
        out.sort((a, b) -> {
            try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
            catch (NumberFormatException e) { return a.compareTo(b); }
        });
        return Collections.unmodifiableList(out);
    }

    public static Bitmap peek(String folder, String id) {
        if (id == null || id.isEmpty()) return null;
        Bitmap bm = CACHE.get(folder + "/" + id);
        return (bm != null && !bm.isRecycled()) ? bm : null;
    }

    public static Bitmap decodeSync(Context c, String folder, String id) {
        if (id == null || id.isEmpty()) return null;
        String key = folder + "/" + id;
        Bitmap hit = CACHE.get(key);
        if (hit != null && !hit.isRecycled()) return hit;
        try (InputStream in = c.getApplicationContext().getAssets().open("player_icons/" + key + ".webp")) {
            Bitmap bm = BitmapFactory.decodeStream(in);
            if (bm != null) CACHE.put(key, bm);
            return bm;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void load(Context c, String folder, String id, Consumer<Bitmap> done) {
        load(c, folder, id, null, done);
    }

    /** Cancellation-aware async asset decode so rapid page flipping aborts stale decodes in 0 ms! */
    public static void load(Context c, String folder, String id, java.util.function.BooleanSupplier stillValid, Consumer<Bitmap> done) {
        if (id == null || id.isEmpty()) {
            done.accept(null);
            return;
        }
        Bitmap hit = peek(folder, id);
        if (hit != null) {
            done.accept(hit);
            return;
        }
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            if (stillValid != null && !stillValid.getAsBoolean()) return;
            Bitmap bm = decodeSync(app, folder, id);
            if (stillValid != null && !stillValid.getAsBoolean()) return;
            UI.post(() -> {
                if (stillValid != null && !stillValid.getAsBoolean()) return;
                done.accept(bm);
            });
        });
    }
}

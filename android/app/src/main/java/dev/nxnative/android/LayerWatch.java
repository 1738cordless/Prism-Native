package dev.nxnative.android;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;

import java.io.File;

/**
 * Watches the Switch 2 run-time shader layer folder while a game runs and dispatches
 * {@link LayerService} (in the :pack process) to translate missing shaders on demand.
 */
final class LayerWatch {
    static final String SERVICE = "dev.nxnative.android.LayerService";
    static final long TICK_MS = 2000, RETRY_MS = 5000, RETRY_SLOW_MS = 30000, QUOTA_EVERY_MS = 60000;
    static final int MAX_EMPTY_RUNS = 5;
    static final String EXTRA_MAX_BYTES = "max_bytes", EXTRA_PROCS = "procs", EXTRA_WARM_OK = "warm_ok";
    static final String EXTRA_SEED_DUMP = "seed_dump", EXTRA_SEED_VERSION = "seed_version";
    static final String EXTRA_KEPT = "kept", EXTRA_VERIFY = "verify";
    static final long VERIFY_EVERY_MS = 60000, VERIFY_AFTER_MS = 120000;

    interface Shown { void show(String text); }

    private final Context ctx;
    private final String titleId, version;
    private final File root;
    private final Shown shown;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread workThread;
    private Handler work;
    private volatile boolean on;
    private boolean quotaNoted;
    private long startedAt;
    private String nNote;
    private long lastStart, quotaAt = -QUOTA_EVERY_MS;
    private int lastSettled = -1, emptyRuns;
    private volatile long used = 0, quota = LayerGuard.QUOTA_MAX;
    private volatile boolean measuring;
    private volatile int nPending, nBuilt;
    private volatile String nPaused;
    private volatile boolean nGaveUp;
    private File keptFolder;
    private LayerKept kept;
    private long lastVerify;
    private volatile int nVerify;
    private boolean seedAsked;

    LayerWatch(Context c, String titleId, File root, Shown shown) {
        this.ctx = c.getApplicationContext();
        this.titleId = titleId;
        this.root = root;
        this.shown = shown;
        this.version = Chains.VK(titleId);
    }

    void keep(File lib, String titleId) {
        if (work != null) { work.post(() -> keepNow(lib, titleId)); return; }
        keepNow(lib, titleId);
    }

    private void keepNow(File lib, String titleId) {
        if (kept != null) kept.close();
        kept = lib == null ? null : new LayerKept(lib, titleId);
        if (kept != null && !kept.ok()) { kept.close(); kept = null; }
        keptFolder = kept == null ? null : lib.getParentFile();
    }

    static boolean verifyCalm(Context c) {
        LayerGuard.Pace p = pace(c, 0, Long.MAX_VALUE);
        return p.pause == null && p.note == null;
    }

    static String backgroundPause(Context c) { return pace(c, 0, Long.MAX_VALUE).pause; }
    int verifying() { return nVerify; }
    int pending() { return nPending; }
    int built() { return nBuilt; }
    String pausedReason() { return nPaused; }
    boolean gaveUp() { return nGaveUp; }

    void seed(String dump, String gameVersion) {
        if (seedAsked || dump == null) return;
        seedAsked = true;
        try {
            ctx.startService(new Intent().setComponent(new ComponentName(ctx, SERVICE)).putExtra(LayerPending.EXTRA_GAME, titleId).putExtra(LayerPending.EXTRA_ROOT, root.getPath())
                    .putExtra(EXTRA_MAX_BYTES, quota).putExtra(EXTRA_PROCS, LayerGuard.procs(Runtime.getRuntime().availableProcessors(), thermal(ctx), LayerGuard.MANY_PENDING, headroom(ctx)))
                    .putExtra(EXTRA_WARM_OK, true).putExtra(EXTRA_SEED_DUMP, dump).putExtra(EXTRA_SEED_VERSION, gameVersion));
            lastStart = android.os.SystemClock.elapsedRealtime();
        } catch (RuntimeException e) {
            Native.note("shader layer: starter set request failed: " + e);
        }
    }

    void start() {
        if (on) return;
        on = true;
        startedAt = android.os.SystemClock.elapsedRealtime();
        LayerPending.selfPackage = ctx.getPackageName();
        workThread = new HandlerThread("nxlayer-watch");
        workThread.start();
        work = new Handler(workThread.getLooper());
        work.post(() -> { if (LayerPending.clearStale(root, System.currentTimeMillis())) Native.note("shader layer: cleared stale build marker"); });
        work.postDelayed(this::tick, TICK_MS);
    }

    void stop() {
        on = false;
        ui.removeCallbacksAndMessages(null);
        shown.show(null);
        if (work != null) {
            work.removeCallbacksAndMessages(null);
            work.post(() -> { if (kept != null) { kept.close(); kept = null; } });
            workThread.quitSafely();
            work = null; workThread = null;
        } else if (kept != null) { kept.close(); kept = null; }
    }

    static int thermal(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm == null ? 0 : pm.getCurrentThermalStatus();
    }

    private static float lastHeadroom = Float.NaN;
    private static long headroomAt = -1;

    static synchronized float headroom(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (headroomAt >= 0 && now - headroomAt < 10000) return lastHeadroom;
        headroomAt = now;
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm == null || Build.VERSION.SDK_INT < 30) return lastHeadroom = Float.NaN;
        try { return lastHeadroom = pm.getThermalHeadroom(10); } catch (RuntimeException e) { return lastHeadroom = Float.NaN; }
    }

    static LayerGuard.Pace pace(Context c, int pending, long uptimeMs) {
        android.os.BatteryManager bm = c.getSystemService(android.os.BatteryManager.class);
        int pct = bm == null ? -1 : bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return LayerGuard.pace(thermal(c), headroom(c), pct, bm != null && bm.isCharging(), pending, uptimeMs);
    }

    static String pauseReason(Context c, boolean warmOk) {
        return pace(c, warmOk ? LayerGuard.MANY_PENDING : 0, warmOk ? 0 : Long.MAX_VALUE).pause;
    }

    private void measure(long now) {
        if (measuring || now - quotaAt < QUOTA_EVERY_MS) return;
        quotaAt = now; measuring = true;
        new Thread(() -> {
            try {
                long u = LayerGuard.usage(root, version), q = LayerGuard.quota(root, version, u);
                used = u; quota = q;
                LayerGuard.noteFull(root, u, q);
            } finally { measuring = false; }
        }, "nxlayer-quota").start();
    }

    private void tick() {
        if (!on) return;
        long now = android.os.SystemClock.elapsedRealtime();
        java.util.Set<String> pend = LayerPending.pending(root, version);
        int n = pend.size();
        nVerify = 0;
        if (kept != null && n > 0) {
            java.util.Set<String> vo = kept.verifyOnly(new File(root, "req"), LayerPending.requested(root), LayerPending.builtKeys(root, version));
            vo.retainAll(pend);
            nVerify = vo.size(); n -= nVerify;
        }
        if (n > 0) measure(now);
        LayerPending.clearStale(root, System.currentTimeMillis());
        LayerGuard.Pace pace = n > 0 ? pace(ctx, n, now - startedAt) : null;
        String paused = pace == null ? null : pace.pause;
        nNote = pace == null ? null : pace.note;
        boolean full = n > 0 && used > quota;
        if (full && !quotaNoted) {
            quotaNoted = true;
            Native.note("[RED] shader layer: holds " + (used >> 20) + " MB, past quota " + (quota >> 20) + " MB: no more shaders built this run.");
        }
        boolean gaveUp = emptyRuns >= MAX_EMPTY_RUNS;
        boolean busy = LayerPending.building(root, System.currentTimeMillis());
        nPending = n; nBuilt = LayerPending.built(root, version); nGaveUp = gaveUp; nPaused = n == 0 ? null : full ? LayerStatus.STORAGE : paused;
        long wait = emptyRuns > 0 ? RETRY_SLOW_MS : RETRY_MS;
        int retryIn = busy || lastStart == 0 || emptyRuns == 0 ? 0 : (int) Math.max(1, (wait - (now - lastStart) + 999) / 1000);
        String label = gaveUp ? null : LayerStatus.shown(Prefs.layerLabel(ctx, titleId), n, nPaused, lastStart != 0 || busy, busy, retryIn, nNote);
        ui.post(() -> { if (!on) return; try { shown.show(label); } catch (RuntimeException e) { android.util.Log.w("nxnative", "shader label: " + e); } });
        if (LayerStatus.buildDue(n, gaveUp, full, paused, busy, now, lastStart, wait)) {
            int s = LayerPending.settled(root, version);
            if (lastStart != 0 && s <= lastSettled) emptyRuns++; else emptyRuns = 0;
            lastStart = now; lastSettled = s;
            if (emptyRuns < MAX_EMPTY_RUNS) {
                int procs = LayerGuard.procs(Runtime.getRuntime().availableProcessors(), thermal(ctx), n, headroom(ctx));
                try {
                    ctx.startService(new Intent().setComponent(new ComponentName(ctx, SERVICE)).putExtra(LayerPending.EXTRA_GAME, titleId).putExtra(LayerPending.EXTRA_ROOT, root.getPath())
                            .putExtra(EXTRA_MAX_BYTES, quota).putExtra(EXTRA_PROCS, procs).putExtra(EXTRA_WARM_OK, nNote != null)
                            .putExtra(EXTRA_KEPT, keptFolder == null ? null : keptFolder.getPath()));
                    Native.note("shader layer: " + n + " requests, asking packer (" + procs + (procs == 1 ? " worker)" : " workers)"));
                } catch (RuntimeException e) {
                    Native.note("shader layer: packer could not be started: " + e);
                    emptyRuns = MAX_EMPTY_RUNS;
                }
            }
        } else if (n == 0) { emptyRuns = 0; lastSettled = -1; }
        if (nVerify > 0 && n == 0 && keptFolder != null && !busy && now - startedAt >= VERIFY_AFTER_MS && now - lastVerify >= VERIFY_EVERY_MS && verifyCalm(ctx)) {
            lastVerify = now;
            try {
                ctx.startService(new Intent().setComponent(new ComponentName(ctx, SERVICE)).putExtra(LayerPending.EXTRA_GAME, titleId).putExtra(LayerPending.EXTRA_ROOT, root.getPath())
                        .putExtra(EXTRA_MAX_BYTES, quota).putExtra(EXTRA_PROCS, 1).putExtra(EXTRA_WARM_OK, false).putExtra(EXTRA_KEPT, keptFolder.getPath()).putExtra(EXTRA_VERIFY, true));
            } catch (RuntimeException ignored) {}
        }
        Handler w = work;
        if (w != null) w.postDelayed(this::tick, TICK_MS);
    }
}

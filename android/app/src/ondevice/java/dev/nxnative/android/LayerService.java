package dev.nxnative.android;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import java.io.File;

/**
 * Builds on-demand shaders requested by a running Switch 2 title via {@code dm/gfx/tools/shader_layer.py}
 * inside the {@code :pack} process, coordinated with {@link PackService} via {@link PackLock}.
 */
public final class LayerService extends Service {
    static final String EXTRA_GAME = LayerPending.EXTRA_GAME, EXTRA_ROOT = LayerPending.EXTRA_ROOT;
    private static final String TAG = "nxlayer";
    private static volatile boolean working;
    private static final java.util.Map<String, android.os.ParcelFileDescriptor> nupFds = new java.util.HashMap<>();

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String game = intent == null ? null : intent.getStringExtra(EXTRA_GAME);
        String root = intent == null ? null : intent.getStringExtra(EXTRA_ROOT);
        if (game == null || root == null || !game.matches("[0-9A-F]{16}")) { end(startId); return START_NOT_STICKY; }
        String paused = LayerWatch.pauseReason(this, intent.getBooleanExtra(LayerWatch.EXTRA_WARM_OK, false));
        if (paused != null) { Log.i(TAG, "layer build waits: " + paused); end(startId); return START_NOT_STICKY; }
        if (!PackLock.tryLayer()) { Log.i(TAG, "layer build waits: packer busy"); end(startId); return START_NOT_STICKY; }
        working = true;
        final String seedDump = intent.getStringExtra(LayerWatch.EXTRA_SEED_DUMP);
        final String seedVersion = intent.getStringExtra(LayerWatch.EXTRA_SEED_VERSION);
        final String keptDir = intent.getStringExtra(LayerWatch.EXTRA_KEPT);
        final boolean verify = intent.getBooleanExtra(LayerWatch.EXTRA_VERIFY, false);
        long maxBytes = intent.getLongExtra(LayerWatch.EXTRA_MAX_BYTES, LayerGuard.QUOTA_MIN);
        int procs = Math.max(1, Math.min(LayerGuard.MAX_PROCS, intent.getIntExtra(LayerWatch.EXTRA_PROCS, 1)));
        File dir = new File(root), mark = new File(dir, LayerPending.BUILDING);
        Thread t = new Thread(() -> {
            Thread beat = null;
            try {
                Chains.use(game);
                dir.mkdirs();
                try {
                    java.nio.file.Files.write(mark.toPath(), LayerPending.markerText(android.os.Process.myPid(), getPackageName()).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                } catch (java.io.IOException e) { Log.w(TAG, "no build marker: " + e); }
                beat = new Thread(() -> {
                    try {
                        while (true) { Thread.sleep(LayerPending.BEAT_MS); mark.setLastModified(System.currentTimeMillis()); }
                    } catch (InterruptedException ignored) {}
                }, "nxlayer-beat");
                beat.setDaemon(true);
                beat.start();
                if (seedDump != null) {
                    try { seed(game, dir, new File(seedDump), seedVersion); }
                    catch (java.io.IOException | RuntimeException e) { Log.w(TAG, "starter set not seeded", e); }
                }
                build(game, dir, maxBytes, procs, keptDir, verify);
            } catch (RuntimeException | java.io.IOException e) {
                Log.e(TAG, "layer build failed", e);
            } finally {
                if (beat != null) beat.interrupt();
                mark.delete();
                working = false;
                PackLock.endLayer();
                stopSelf();
            }
        }, "nxlayer");
        t.start();
        return START_NOT_STICKY;
    }

    private void end(int startId) {
        if (working) return;
        stopSelf(startId);
    }

    private void seed(String game, File root, File dump, String gameVersion) throws java.io.IOException {
        PackEngine engine = PackEngine.create(this);
        if (engine.simulated()) return;
        Chains.use(game);
        File list = new File(PackNative.repo(), "dm/games/" + game + "/shader_first.tsv");
        File done = new File(root, ".seeded-" + Chains.VK());
        if (!list.isFile() || done.exists() || PackLock.layerStopAsked()) return;
        long version;
        try { version = Long.parseLong(gameVersion == null ? "0" : gameVersion.trim()); } catch (NumberFormatException e) { return; }
        String nupFd = "";
        if (Nup.picked(dump)) {
            try {
                synchronized (nupFds) {
                    android.os.ParcelFileDescriptor p = nupFds.get(dump.getAbsolutePath());
                    if (p == null) nupFds.put(dump.getAbsolutePath(), p = PickedNup.descriptor(this, dump));
                    nupFd = p.getFd() + ":" + dump.getAbsolutePath();
                }
            } catch (java.io.IOException e) { Log.w(TAG, "starter set: " + e.getMessage()); return; }
        }
        PackEngine.setenv("DM_GAME", game);
        PackEngine.setenv("J", "1");
        PackEngine.setenv("DM_NUP_FD", nupFd);
        PackEngine.setenv("TMPDIR", getCacheDir().getPath());
        PackEngine.setenv("DM_PACKER_COMMIT", BuildConfig.NX_COMMIT);
        root.mkdirs();
        int code = engine.run("dm/gfx/tools/shader_seed.py", new String[] {"--game", game, "--root", root.getPath(), "--first", list.getPath(),
                "--romfs", DumpCheck.versionPath(dump, version, "romfs"), "--main", DumpCheck.versionPath(dump, version, "exefs/main")}, new File(root, "seed.log").getPath());
        Log.i(TAG, "shader_seed.py: exit " + code);
        if (code == 0) { try { done.createNewFile(); } catch (java.io.IOException ignored) {} }
    }

    private void build(String game, File root, long maxBytes, int procs, String keptDir, boolean verify) throws java.io.IOException {
        PackEngine engine = PackEngine.create(this);
        if (engine.simulated()) return;
        Chains.use(game);
        PackEngine.setenv("DM_GAME", game);
        PackEngine.setenv("XLATE", Chains.XLATE_LIB());
        PackEngine.setenv("SPIRV_VAL", "libSPIRV-Tools-shared.so");
        PackEngine.setenv("DMSH_VK_XLATE_J", Integer.toString(procs));
        PackEngine.setenv("DMSH_VK_PROCS", Integer.toString(procs));
        PackEngine.setenv("TMPDIR", getCacheDir().getPath());
        PackEngine.setenv("DM_PACKER_COMMIT", BuildConfig.NX_COMMIT);
        File log = new File(root, "layer.log");
        root.mkdirs();
        if (PackLock.layerStopAsked()) { Log.i(TAG, "layer build cancelled: Prepare job starting"); return; }
        long t0 = System.currentTimeMillis();
        java.util.List<String> argv = new java.util.ArrayList<>(java.util.Arrays.asList("--game", game, "--root", root.getPath(), "--build", "--max-bytes", Long.toString(maxBytes)));
        if (keptDir != null) { argv.add("--kept"); argv.add(keptDir); if (verify) argv.add("--verify"); }
        int code = engine.run("dm/gfx/tools/shader_layer.py", argv.toArray(new String[0]), log.getPath());
        Log.i(TAG, "shader_layer.py: exit " + code + " in " + (System.currentTimeMillis() - t0) / 1000 + " s");
        String timing = LayerPending.lastTiming(log);
        if (timing != null) Log.i(TAG, timing);
    }
}

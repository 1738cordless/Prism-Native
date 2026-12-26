package dev.nxnative.android;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Safeguards for the Switch 2 run-time shader layer: quota, thermal/battery pacing, and covered-request pruning. */
final class LayerGuard {
    private LayerGuard() {}

    static final long QUOTA_MIN = 2L << 30, QUOTA_MAX = QUOTA_MIN;
    static final long FULL_NUM = 9, FULL_DEN = 2;
    static final long RESERVE_MIN = 1L << 30, RESERVE_DIV = 20;
    static final int THERMAL_LIGHT = 1, THERMAL_MODERATE = 2;
    static final int BATTERY_MIN = 15;
    static final int THERMAL_SEVERE = 3;
    static final int THERMAL_CRITICAL = 4;
    static final float HEADROOM_HOT = 1.0f;
    static final float HEADROOM_WARM = 0.85f;
    static final String FULL = ".quota";
    static final int MANY_PENDING = 150, MAX_PROCS = 3;

    static String WARM_NOTE() { return "device is warm"; }
    static String HOT_NOTE() { return "device is hot: 1 worker"; }

    static long quota(long used, long usable, long libBytes) {
        long u = Math.max(0, used), free = Math.max(0, usable), all = u + free;
        long want = Math.max(QUOTA_MIN, Math.max(0, libBytes) / FULL_DEN * FULL_NUM);
        long room = all - Math.max(RESERVE_MIN, all / RESERVE_DIV);
        return Math.max(0, Math.min(want, room));
    }

    static long quota(File layer, String version, long used) {
        return quota(used, layer.getUsableSpace(), new File(new File(new File(layer, "lib"), "v-" + version), "dmsh_vk.lib").length());
    }

    static long usage(File layer, String version) {
        File[] l = layer.listFiles();
        if (l == null) return 0;
        long n = 0;
        for (File f : l) {
            if (version != null && f.getName().equals("lib") && f.isDirectory()) {
                File[] vs = f.listFiles();
                if (vs != null) for (File v : vs) if (!v.getName().startsWith("v-") || v.getName().equals("v-" + version)) n += v.isDirectory() ? usage(v) : v.length();
            } else n += f.isDirectory() && !java.nio.file.Files.isSymbolicLink(f.toPath()) ? usage(f) : f.length();
        }
        return n;
    }

    static void noteFull(File layer, long used, long quota) {
        File f = new File(layer, FULL);
        if (used <= quota) { f.delete(); return; }
        try { java.nio.file.Files.write(f.toPath(), (used + "\t" + quota + "\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII)); } catch (IOException ignored) {}
    }

    static long[] full(File layer, String version, long usable) {
        File f = new File(layer, FULL);
        if (!f.isFile()) return null;
        try {
            String[] c = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.US_ASCII).trim().split("\t");
            long used = Long.parseLong(c[0]);
            long q = quota(used, usable >= 0 ? usable : layer.getUsableSpace(), new File(new File(new File(layer, "lib"), "v-" + version), "dmsh_vk.lib").length());
            return used > q ? new long[] {used, q} : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static long usage(File dir) {
        File[] l = dir.listFiles();
        if (l == null) return 0;
        long n = 0;
        for (File f : l) n += f.isDirectory() && !java.nio.file.Files.isSymbolicLink(f.toPath()) ? usage(f) : f.length();
        return n;
    }

    static final class Pace {
        final String pause, note;
        Pace(String pause, String note) { this.pause = pause; this.note = note; }
    }

    static Pace pace(int thermal, float headroom, int battery, boolean charging, int pending, long uptimeMs) {
        if (battery >= 0 && battery < BATTERY_MIN && !charging) return new Pace("battery low", null);
        if (thermal >= THERMAL_SEVERE) return new Pace(null, HOT_NOTE());
        if (thermal >= THERMAL_MODERATE) return new Pace(null, headroom >= HEADROOM_HOT ? HOT_NOTE() : WARM_NOTE());
        return new Pace(null, null);
    }

    static String pauseReason(int thermal, int battery, boolean charging) { return pace(thermal, Float.NaN, battery, charging, 0, Long.MAX_VALUE).pause; }

    static String pausedText(String reason) { return "Shader build paused (" + reason + ")"; }

    static int procs(int cores, int thermal, int pending, float headroom) {
        if (cores >= 6 && pending >= MANY_PENDING && thermal < THERMAL_SEVERE && !(headroom >= HEADROOM_WARM)) return Math.max(2, Math.min(MAX_PROCS, cores / 2));
        return cores >= 6 && thermal < THERMAL_LIGHT ? 2 : 1;
    }

    static int dropCovered(File layer, File lib, String titleId) {
        if (lib == null || ShaderLibs.kept(lib)) return 0;
        File req = new File(layer, "req");
        File[] fs = req.listFiles((d, name) -> name.endsWith(".ctl") && name.length() == 20);
        if (fs == null || fs.length == 0) return 0;
        Set<String> keys = new TreeSet<>();
        for (File f : fs) keys.add(f.getName().substring(0, 16));
        Set<String> covered = new HashSet<>();
        try (RandomAccessFile f = new RandomAccessFile(lib, "r")) {
            long[] t = entries(f, titleId);
            if (t == null) return 0;
            for (String k : keys) {
                long v;
                try { v = Long.parseUnsignedLong(k, 16); } catch (NumberFormatException e) { continue; }
                if (has(f, t[0], t[1], v)) covered.add(k);
            }
        } catch (IOException e) {
            return 0;
        }
        if (covered.isEmpty()) return 0;
        Set<String> keep = new HashSet<>();
        File pairs = new File(req, "pairs.tsv");
        if (pairs.isFile()) {
            try (BufferedReader r = new BufferedReader(new FileReader(pairs))) {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] c = l.split("\t");
                    if (c.length != 2) continue;
                    boolean a = keys.contains(c[0]) && !covered.contains(c[0]), b = keys.contains(c[1]) && !covered.contains(c[1]);
                    if (a || b) { keep.add(c[0]); keep.add(c[1]); }
                }
            } catch (IOException e) {
                return 0;
            }
        }
        int n = 0;
        for (String k : covered) {
            if (keep.contains(k)) continue;
            if (new File(req, k + ".ctl").delete()) { n++; new File(req, k + ".code").delete(); }
        }
        return n;
    }

    static long[] entries(RandomAccessFile f, String titleId) throws IOException {
        if (f.length() < 128) return null;
        byte[] h = new byte[128];
        f.seek(0);
        f.readFully(h);
        if (u32(h, 0) != ShaderLibs.MAGIC || u32(h, 4) != ShaderLibs.VERSION) return null;
        int e = 40;
        while (e < 56 && h[e] != 0) e++;
        if (titleId != null && !titleId.equals(new String(h, 40, e - 40, java.nio.charset.StandardCharsets.US_ASCII))) return null;
        long count = u32(h, 72), off = u32(h, 76);
        if (off < 128 || off + count * 64 > f.length()) return null;
        ShaderLibs.Header sh = new ShaderLibs.Header();
        sh.entryCount = count; sh.entryOff = off; sh.bindCount = u32(h, 80); sh.bindOff = u32(h, 84); sh.modCount = u32(h, 88); sh.modOff = u32(h, 92);
        sh.blobOff = u32(h, 96) | u32(h, 100) << 32; sh.blobSize = u32(h, 104) | u32(h, 108) << 32;
        if (ShaderLibs.tableProblem(sh, f.length()) != null) return null;
        return new long[] {count, off};
    }

    static boolean has(RandomAccessFile f, long count, long off, long key) throws IOException {
        long lo = 0, hi = count - 1;
        byte[] b = new byte[8];
        while (lo <= hi) {
            long mid = (lo + hi) >>> 1;
            f.seek(off + mid * 64);
            f.readFully(b);
            long k = 0;
            for (int i = 7; i >= 0; i--) k = k << 8 | (b[i] & 0xff);
            int c = Long.compareUnsigned(k, key);
            if (c == 0) return true;
            if (c < 0) lo = mid + 1; else hi = mid - 1;
        }
        return false;
    }

    private static long u32(byte[] h, int o) { return (h[o] & 0xffL) | (h[o + 1] & 0xffL) << 8 | (h[o + 2] & 0xffL) << 16 | (h[o + 3] & 0xffL) << 24; }
}

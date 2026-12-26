package dev.nxnative.android;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;

/** Tracks pending, built, and in-progress shader requests in the Switch 2 run-time shader layer. */
final class LayerPending {
    private LayerPending() {}

    static final String EXTRA_GAME = "game", EXTRA_ROOT = "root";
    static final String BUILDING = ".building";
    static final long BEAT_MS = 30 * 1000L, BUILDING_MS = 3 * 60 * 1000L;

    static String text(int n) { return "Building shaders (" + n + ")"; }

    static File builtFile(File root, String version) { return new File(new File(new File(root, "lib"), "v-" + version), "built.tsv"); }

    static Set<String> pending(File root, String version) {
        Set<String> req = new TreeSet<>();
        File[] fs = new File(root, "req").listFiles((d, name) -> name.endsWith(".ctl") && name.length() == 20);
        if (fs == null) return req;
        for (File f : fs) req.add(f.getName().substring(0, 16));
        forRows(root, version, (k, st, v) -> { if (version == null || "ok".equals(st) || version.equals(v)) req.remove(k); });
        return req;
    }

    static Set<String> pending(File root) { return pending(root, null); }

    static Set<String> requested(File root) {
        Set<String> req = new TreeSet<>();
        File[] fs = new File(root, "req").listFiles((d, name) -> name.endsWith(".ctl") && name.length() == 20);
        if (fs != null) for (File f : fs) req.add(f.getName().substring(0, 16));
        return req;
    }

    static Set<String> builtKeys(File root, String version) {
        Set<String> out = new TreeSet<>();
        forRows(root, version, (k, st, v) -> { if ("ok".equals(st)) out.add(k); });
        return out;
    }

    static int built(File root, String version) {
        int[] n = {0};
        forRows(root, version, (k, st, v) -> { if ("ok".equals(st)) n[0]++; });
        return n[0];
    }

    static int settled(File root, String version) {
        int[] n = {0};
        forRows(root, version, (k, st, v) -> { if (version == null || "ok".equals(st) || version.equals(v)) n[0]++; });
        return n[0];
    }

    static volatile String selfPackage;
    static volatile java.util.function.IntPredicate alive = pid -> new File("/proc/" + pid).isDirectory();

    static String markerText(int pid, String pkg) { return pid + "\t" + pkg + "\n"; }

    private static Object[] owner(File m) {
        try {
            String[] c = new String(java.nio.file.Files.readAllBytes(m.toPath()), java.nio.charset.StandardCharsets.US_ASCII).trim().split("\t");
            return c.length == 2 ? new Object[] {Integer.parseInt(c[0]), c[1]} : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static boolean building(File root, long nowMs) {
        File m = new File(root, BUILDING);
        long t = m.lastModified();
        if (t <= 0 || nowMs - t >= BUILDING_MS) return false;
        String self = selfPackage;
        Object[] o = self == null ? null : owner(m);
        return o == null || !self.equals(o[1]) || alive.test((Integer) o[0]);
    }

    static boolean clearStale(File root, long nowMs) {
        File m = new File(root, BUILDING);
        if (!m.isFile() || building(root, nowMs)) return false;
        return m.delete();
    }

    static String lastTiming(File log) { return lastLineWith(log, "shader_layer timing: "); }

    static String lastLineWith(File log, String prefix) {
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(log, "r")) {
            long n = Math.min(f.length(), 64 * 1024);
            byte[] b = new byte[(int) n];
            f.seek(f.length() - n);
            f.readFully(b);
            String t = null;
            for (String l : new String(b, java.nio.charset.StandardCharsets.UTF_8).split("\n")) if (l.startsWith(prefix)) t = l.trim();
            return t;
        } catch (IOException e) {
            return null;
        }
    }

    private interface Row { void row(String key, String status, String version); }

    private static void forRows(File root, String version, Row r) {
        File own = version == null ? null : builtFile(root, version), built = own != null && own.isFile() ? own : new File(root, "built.tsv");
        boolean all = version == null || built == own;
        if (!built.isFile()) return;
        try (BufferedReader b = new BufferedReader(new FileReader(built))) {
            for (String l; (l = b.readLine()) != null; ) {
                String[] c = l.split("\t", -1);
                String v = c.length > 2 ? c[2] : "";
                if (c.length >= 2 && c[0].length() == 16 && (all || v.equals(version))) r.row(c[0], c[1], v);
            }
        } catch (IOException ignored) {}
    }
}

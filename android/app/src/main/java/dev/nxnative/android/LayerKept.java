package dev.nxnative.android;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Tracks which requested shader keys are already covered by a kept library. */
final class LayerKept implements Closeable {
    private final RandomAccessFile f;
    private final long count, off;
    private final Map<String, Boolean> memo = new HashMap<>();

    LayerKept(File lib, String titleId) {
        RandomAccessFile r = null; long[] t = null;
        try {
            r = new RandomAccessFile(lib, "r");
            t = LayerGuard.entries(r, titleId);
        } catch (IOException e) {
            t = null;
        }
        if (t == null && r != null) { try { r.close(); } catch (IOException ignored) {} r = null; }
        f = r; count = t == null ? 0 : t[0]; off = t == null ? 0 : t[1];
    }

    boolean ok() { return f != null; }

    synchronized boolean covers(String key) {
        if (f == null) return false;
        Boolean b = memo.get(key);
        if (b != null) return b;
        boolean has;
        try { has = LayerGuard.has(f, count, off, Long.parseUnsignedLong(key, 16)); } catch (IOException | NumberFormatException e) { has = false; }
        memo.put(key, has);
        return has;
    }

    Set<String> verifyOnly(File req, Set<String> all, Set<String> built) {
        Set<String> out = new HashSet<>();
        if (f == null) return out;
        Set<String> missing = new HashSet<>();
        for (String k : all) if (!covers(k)) missing.add(k);
        Set<String> blocked = new HashSet<>();
        File pairs = new File(req, "pairs.tsv");
        if (!missing.isEmpty() && pairs.isFile()) {
            try (BufferedReader r = new BufferedReader(new FileReader(pairs))) {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] c = l.split("\t");
                    if (c.length != 2 || !all.contains(c[0]) || !all.contains(c[1])) continue;
                    if (missing.contains(c[0])) blocked.add(c[1]);
                    if (missing.contains(c[1])) blocked.add(c[0]);
                }
            } catch (IOException e) {
                return out;
            }
        }
        for (String k : all) if (covers(k) && !built.contains(k) && !blocked.contains(k)) out.add(k);
        return out;
    }

    @Override public void close() {
        try { if (f != null) f.close(); } catch (IOException ignored) {}
    }
}

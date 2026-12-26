package dev.nxnative.android;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Frame generation's choice (Off, ZeroFG, LSFG): the stored values, the words,
 * the host's switches for each, and the move from the older on / off switch. Lsfg keeps the preferences and the rows.
 * ZeroFG needs nothing; LSFG needs the player's own Lossless.dll and is never replaced by ZeroFG behind the player's back.
 */
final class FrameGenChoice {
    private FrameGenChoice() {}

    static final int OFF = 0, ZEROFG = 1, LSFG = 2;
    static final String KEY = "fg_choice";
    static final String OLD_KEY = "lsfg";

    static int[] offered(boolean zerofgBuilt) { return zerofgBuilt ? new int[]{OFF, ZEROFG, LSFG} : new int[]{OFF, LSFG}; }

    static String name(int v) { return v == ZEROFG ? "ZeroFG" : v == LSFG ? "LSFG" : "Off"; }

    static String label(int v) { return v == ZEROFG ? "ZeroFG (built in)" : v == LSFG ? "LSFG (needs your Lossless.dll)" : "Off"; }

    static String[] labels(boolean zerofgBuilt) {
        int[] o = offered(zerofgBuilt);
        String[] l = new String[o.length];
        for (int i = 0; i < o.length; i++) l[i] = label(o[i]);
        return l;
    }

    static int index(int v, boolean zerofgBuilt) {
        int[] o = offered(zerofgBuilt);
        for (int i = 0; i < o.length; i++) if (o[i] == v) return i;
        return 0;
    }

    static int valid(int v, boolean zerofgBuilt) {
        if (v == ZEROFG) return zerofgBuilt ? ZEROFG : LSFG;
        return v == LSFG ? LSFG : OFF;
    }

    static String backend(int v) { return v == ZEROFG ? "zerofg" : v == LSFG ? "lsfg" : null; }

    static String running(String backend) { return "zerofg".equals(backend) ? "ZeroFG" : "lsfg".equals(backend) ? "LSFG" : null; }

    static String pill(boolean on, String running, int target, int multiplier) {
        if (!on) return "FG off";
        String n = running(running);
        return (n != null ? n : "FG") + " " + (target > 0 ? String.valueOf(target) : multiplier + "×");
    }

    static List<String> env(int v) {
        List<String> l = new ArrayList<>();
        l.add("DM_LSFG=" + (v == OFF ? 0 : 1));
        if (v != OFF) l.add("DM_FG_BACKEND=" + backend(v));
        return l;
    }

    static Map<String, Integer> migrate(Map<String, ?> all, boolean dll, boolean zerofgBuilt) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String nk = newKey(e.getKey());
            if (nk == null || !(e.getValue() instanceof Boolean) || all.containsKey(nk)) continue;
            boolean on = (Boolean) e.getValue();
            out.put(nk, !on ? OFF : dll || !zerofgBuilt ? LSFG : ZEROFG);
        }
        return out;
    }

    static List<String> oldKeys(Map<String, ?> all) {
        List<String> l = new ArrayList<>();
        for (String k : all.keySet()) if (newKey(k) != null) l.add(k);
        return l;
    }

    private static String newKey(String k) {
        if (k.equals(OLD_KEY)) return KEY;
        if (k.startsWith(OLD_KEY + "@")) return KEY + k.substring(OLD_KEY.length());
        return null;
    }
}

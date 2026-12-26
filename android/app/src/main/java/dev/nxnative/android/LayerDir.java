package dev.nxnative.android;

import java.io.File;

/**
 * Where the run-time shader layer lives for Switch 2 titles: {@code <pack>/shaders/layer},
 * passed to the host as {@code DM_VK_LAYER_DIR}. Falls back to {@code DM_TEMP/shader_layer}
 * when the pack folder cannot be written.
 */
final class LayerDir {
    private LayerDir() {}

    static final String NAME = "layer", TEMP_NAME = "shader_layer";

    static File resolve(File packDir, File temp) {
        File old = new File(temp, TEMP_NAME), mine = new File(new File(packDir, "shaders"), NAME);
        if (!mine.isDirectory() && !mine.mkdirs() && !mine.isDirectory()) return old;
        if (!mine.canWrite()) return old;
        if (old.isDirectory()) migrate(old, mine);
        return mine;
    }

    static boolean inPack(File layer, File temp) { return !layer.equals(new File(temp, TEMP_NAME)); }

    static boolean migrate(File old, File mine) {
        String[] have = mine.list();
        if (have != null && have.length > 0) return false;
        if (!old.isDirectory()) return false;
        if (have != null && !mine.delete()) return false;
        if (old.renameTo(mine)) return true;
        mine.mkdirs();
        return false;
    }

    static final long OTHER_KEEP_MS = 30L * 24 * 3600 * 1000;

    static String tidy(File layer, String current) { return tidy(layer, current, System.currentTimeMillis(), -1); }

    static String tidy(File layer, String current, long nowMs, long usable) {
        if (LayerPending.building(layer, nowMs)) return "";
        File lib = new File(layer, "lib");
        File[] all = lib.listFiles(f -> f.isDirectory() && f.getName().startsWith("v-"));
        if (all == null) return "";
        int tmps = 0;
        for (File v : all) {
            if (new File(v, "dmsh_vk.lib.tmp").delete()) tmps++;
            File[] rt = new File(v, "results").listFiles((d, n) -> n.endsWith(".tmp"));
            if (rt != null) for (File f : rt) if (f.delete()) tmps++;
        }
        java.util.List<File> others = new java.util.ArrayList<>();
        for (File v : all) if (!v.getName().equals("v-" + current)) others.add(v);
        others.sort(java.util.Comparator.comparingLong(LayerDir::touched));
        int old = 0, full = 0;
        for (java.util.Iterator<File> it = others.iterator(); it.hasNext(); ) {
            File v = it.next();
            if (nowMs - touched(v) > OTHER_KEEP_MS) { deleteTree(v); it.remove(); old++; }
        }
        if (!others.isEmpty()) {
            long mine = LayerGuard.usage(layer, current), total = LayerGuard.usage(layer, null);
            long q = LayerGuard.quota(mine, usable >= 0 ? usable : layer.getUsableSpace(), new File(new File(lib, "v-" + current), "dmsh_vk.lib").length());
            for (File v : others) {
                if (total <= q) break;
                total -= LayerGuard.usage(v);
                deleteTree(v);
                full++;
            }
        }
        StringBuilder r = new StringBuilder();
        if (tmps > 0) r.append("removed ").append(tmps).append(" unfinished file").append(tmps == 1 ? "" : "s").append(" of a stopped build");
        if (old > 0) r.append(r.length() > 0 ? "; " : "").append("removed ").append(old).append(" other version").append(old == 1 ? "'s" : "s'").append(" layer, unused for 30 days");
        if (full > 0) r.append(r.length() > 0 ? "; " : "").append("removed ").append(full).append(" other version").append(full == 1 ? "'s" : "s'").append(" layer: the folder was past its quota");
        return r.toString();
    }

    static long touched(File v) {
        long t = v.lastModified();
        for (String n : new String[] {"dmsh_vk.lib", "built.tsv", "layer_state.json", "results"}) t = Math.max(t, new File(v, n).lastModified());
        return t;
    }

    private static void deleteTree(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File x : l) deleteTree(x);
        f.delete();
    }
}

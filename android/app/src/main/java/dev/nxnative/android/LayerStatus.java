package dev.nxnative.android;

import java.util.Locale;

/** Status labels for Switch 2 run-time on-demand shader building. */
final class LayerStatus {
    private LayerStatus() {}

    static final String STORAGE = "storage";
    static final int LABEL_OFF = 0, LABEL_NUMBER = 1, LABEL_FULL = 2;

    static String label(int pending, String paused, boolean started, boolean busy, int retryIn, String note) {
        if (pending <= 0) return null;
        if (paused != null) return LayerGuard.pausedText(paused) + " \u00b7 " + pending + " waiting";
        String n = note == null ? "" : " \u00b7 " + note;
        if (!busy && retryIn > 0) return "Shader build waiting (" + pending + ") \u00b7 next try in " + retryIn + " s" + n;
        return (started ? LayerPending.text(pending) : "Starting shader build (" + pending + ")") + n;
    }

    static String shown(int mode, int pending, String paused, boolean started, boolean busy, int retryIn, String note) {
        String full = label(pending, paused, started, busy, retryIn, note);
        if (full == null || paused != null || mode == LABEL_FULL) return full;
        return mode == LABEL_NUMBER ? Integer.toString(pending) : null;
    }

    static boolean buildDue(int n, boolean gaveUp, boolean full, String paused, boolean busy, long now, long lastStart, long wait) {
        return n > 0 && !gaveUp && !full && paused == null && !busy && now - lastStart >= wait;
    }

    static String label(int pending, String paused, boolean started) { return label(pending, paused, started, started, 0, null); }

    static String panelLine(boolean on, boolean hasLibrary, int built, int pending, String paused, boolean gaveUp) {
        if (!on) return hasLibrary ? "Shaders: from the prepared library only (building while playing is off)" : "Shaders: not built while playing (off for this run)";
        if (pending <= 0) {
            if (hasLibrary) return "All shaders ready";
            return String.format(Locale.US, "Shaders: built while playing \u00b7 %,d built \u00b7 none waiting", built);
        }
        StringBuilder s = new StringBuilder("Shaders: built while playing");
        if (!hasLibrary || built > 0) s.append(String.format(Locale.US, " \u00b7 %,d built", built));
        s.append(String.format(Locale.US, " \u00b7 %,d waiting", pending));
        if (gaveUp) s.append(" \u00b7 stopped (the shader builder could not run)");
        else if (STORAGE.equals(paused)) s.append(" \u00b7 paused (low storage)");
        else if (paused != null) s.append(" \u00b7 paused (").append(paused).append(")");
        return s.toString();
    }

    static String storageText(long used, long quota, boolean library, boolean dump) {
        return String.format(Locale.US, "Shader build paused: the device is low on storage. Shaders built while playing take %,d MB (limit %,d MB). ", used >> 20, quota >> 20)
                + (library ? "The game plays with its shader library meanwhile. " : "Until there is room, new shaders cannot be built and some objects may not appear. ")
                + "Free space on the device" + (dump ? " or prepare the full shader cache." : ".");
    }

    static String SWITCH_NOTE() { return "Applies at the next start."; }
}

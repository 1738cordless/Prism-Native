package dev.onyx.ui;

/** Measurements for the Switch-style Home carousel, independent of the Android view tree. */
final class QlaunchHomeGeometry {
    private QlaunchHomeGeometry() {}

    static int landscapeCoverEdge(int height) {
        // 384 px in the 1080-line reference; use the same scale on smaller displays.
        return Math.round(height * (384f / 1080f));
    }

    static float captionX(int left, int itemWidth, int scroll, int trackWidth, int inset, int captionWidth) {
        float centered = left - scroll + (itemWidth - captionWidth) * 0.5f;
        return Math.max(inset, Math.min(trackWidth - inset - captionWidth, centered));
    }
}

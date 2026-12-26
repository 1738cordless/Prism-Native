package dev.onyx.ui;

public final class QlaunchHomeGeometryJvmTest {
    private static void equal(float want, float got, String message) {
        if (Math.abs(want - got) > 0.001f) throw new AssertionError(message + ": " + got + " != " + want);
    }

    public static void main(String[] args) {
        // The 1080p reference has a 384 px cover (96 px at 1/4 scale).
        equal(384, QlaunchHomeGeometry.landscapeCoverEdge(1080), "1080p cover edge");
        equal(256, QlaunchHomeGeometry.landscapeCoverEdge(720), "720p cover edge");
        equal(350, QlaunchHomeGeometry.captionX(300, 160, 0, 640, 4, 60), "centered on cover");
        equal(250, QlaunchHomeGeometry.captionX(300, 160, 100, 640, 4, 60), "tracks in-flight scroll");
        equal(4, QlaunchHomeGeometry.captionX(300, 160, 400, 640, 4, 60), "left edge");
        equal(576, QlaunchHomeGeometry.captionX(650, 160, 0, 640, 4, 60), "right edge");
        equal(4, QlaunchHomeGeometry.captionX(650, 160, 0, 640, 4, 720), "overwide label");
    }
}

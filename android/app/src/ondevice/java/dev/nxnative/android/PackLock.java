package dev.nxnative.android;

/** Process-wide lock in :pack coordinating PackService jobs and LayerService on-demand shader builds over the single embedded Python instance. */
final class PackLock {
    private PackLock() {}

    static final String WAITING = "Waiting for the shader build to finish";

    private static final Object LOCK = new Object();
    private static int jobs;
    private static boolean layer;

    static boolean tryLayer() {
        synchronized (LOCK) {
            if (jobs > 0 || layer) return false;
            layer = true;
            return true;
        }
    }

    static void endLayer() {
        synchronized (LOCK) {
            layer = false;
            LOCK.notifyAll();
        }
    }

    static boolean layerStopAsked() { synchronized (LOCK) { return jobs > 0; } }
    static boolean layerRunning() { synchronized (LOCK) { return layer; } }
    static boolean jobRunning() { synchronized (LOCK) { return jobs > 0; } }

    static boolean beginJob() {
        synchronized (LOCK) {
            jobs++;
            return layer;
        }
    }

    static void endJob() {
        synchronized (LOCK) {
            if (jobs > 0) jobs--;
            LOCK.notifyAll();
        }
    }

    static boolean awaitLayerEnd(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        synchronized (LOCK) {
            for (long left; layer && (left = end - System.currentTimeMillis()) > 0; ) LOCK.wait(left);
            return !layer;
        }
    }
}

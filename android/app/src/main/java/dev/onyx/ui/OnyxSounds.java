package dev.onyx.ui;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

import dev.nxnative.android.R;

/**
 * Low-latency 1:1 Nintendo Switch UI sound effects for Prism Native:
 * - startup: calm, welcoming chime played once per app launch
 * - nav: crisp Switch tile & menu navigation tick
 * - dock: brighter Switch circular applet dock & avatar navigation tick
 * - click: clean Switch A-button select / confirm click
 * - enter: full Switch screen-open / launch chime (All Software, Catalog, Start)
 * - back: Switch B-button back / close sound
 */
public final class OnyxSounds {
    private OnyxSounds() {}

    private static SoundPool pool;
    private static int idStartup, idNav, idNavScroll, idDock, idClick, idEnter, idBack, idWrap;
    private static boolean loadedStartup, loadedNav, loadedNavScroll, loadedDock, loadedClick, loadedEnter, loadedBack, loadedWrap;
    private static boolean startupRequested, startupPlayed;
    private static long lastNavMs, lastClickMs, lastBackMs, lastEnterMs;

    private static synchronized void ensureInit(Context c) {
        if (pool != null || c == null) return;
        Context app = c.getApplicationContext();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder()
                .setMaxStreams(12)
                .setAudioAttributes(attrs)
                .build();
        pool.setOnLoadCompleteListener((sp, sampleId, status) -> {
            if (status != 0) return;
            if (sampleId == idStartup) {
                loadedStartup = true;
                float g = gain(app, 0.36f);
                if (startupRequested && !startupPlayed && g > 0f) {
                    startupPlayed = true;
                    sp.play(idStartup, g, g, 1, 0, 1.0f);
                }
            } else if (sampleId == idNav) {
                loadedNav = true;
            } else if (sampleId == idNavScroll) {
                loadedNavScroll = true;
            } else if (sampleId == idDock) {
                loadedDock = true;
            } else if (sampleId == idClick) {
                loadedClick = true;
            } else if (sampleId == idEnter) {
                loadedEnter = true;
            } else if (sampleId == idBack) {
                loadedBack = true;
            } else if (sampleId == idWrap) {
                loadedWrap = true;
            }
        });
        try {
            idStartup = pool.load(app, R.raw.ui_startup, 1);
            idNav = pool.load(app, R.raw.ui_nav, 1);
            idNavScroll = pool.load(app, R.raw.ui_nav_scroll, 1);
            idDock = pool.load(app, R.raw.ui_dock, 1);
            idClick = pool.load(app, R.raw.ui_klick, 1);
            idEnter = pool.load(app, R.raw.ui_enter, 1);
            idBack = pool.load(app, R.raw.ui_back, 1);
            idWrap = pool.load(app, R.raw.ui_wrap, 1);
        } catch (RuntimeException ignored) {
        }
    }

    private static float gain(Context c, float base) {
        if (c == null || OnyxTheme.muteUiSounds(c)) return 0f;
        int pct = OnyxTheme.uiSoundVolume(c);
        if (pct <= 0) return 0f;
        // Perceptual quadratic curve over full 0..1 dynamic range so every 10% slider step is unmistakably audible
        float norm = pct / 100f;
        return Math.min(1.0f, base * (norm * norm));
    }

    /** Plays the calm welcoming startup sound once per app session. */
    public static void playStartup(Context c) {
        float g = gain(c, 0.78f);
        if (startupPlayed || g <= 0f) return;
        ensureInit(c);
        startupRequested = true;
        if (loadedStartup && pool != null && !startupPlayed) {
            startupPlayed = true;
            pool.play(idStartup, g, g, 1, 0, 1.0f);
        }
    }

    /** Plays the single, crisp Nintendo Switch navigation tick (never double-fires or layers). */
    public static void playNav(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedNav || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastNavMs < 55 || now - lastEnterMs < 240) return;
        lastNavMs = now;
        pool.play(idNav, g, g, 1, 0, 1.0f);
    }

    /** Plays the authentic 1:1 Nintendo Switch Home layered carousel-scroll sound (two-pulse tick, zero double-fire). */
    public static void playNavScroll(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedNavScroll || pool == null) {
            playNav(c);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastNavMs < 55 || now - lastEnterMs < 240) return;
        lastNavMs = now;
        pool.play(idNavScroll, g, g, 1, 0, 1.0f);
    }

    /** Plays the Switch carousel wrap-around / edge-jump sound (suppresses duplicate nav tick). */
    public static void playWrap(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedWrap || pool == null) {
            playNav(c);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastNavMs < 55) return;
        lastNavMs = now;
        pool.play(idWrap, g, g, 1, 0, 1.0f);
    }

    /** Plays the brighter Switch circular dock / avatar navigation tick (suppresses duplicate nav tick). */
    public static void playDock(Context c) {
        float g = gain(c, 0.94f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedDock || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastNavMs < 55) return;
        lastNavMs = now;
        pool.play(idDock, g, g, 1, 0, 1.0f);
    }

    /** Plays the crisp Switch A-button select / confirm click. */
    public static void playClick(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedClick || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastClickMs < 55) return;
        lastClickMs = now;
        pool.play(idClick, g, g, 1, 0, 1.0f);
    }

    /** Plays the full Switch screen-open / launch chime (suppresses duplicate click). */
    public static void playEnter(Context c) {
        float g = gain(c, 0.98f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedEnter || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastClickMs < 75) return;
        lastClickMs = now;
        lastEnterMs = now;
        pool.play(idEnter, g, g, 3, 0, 1.0f);
    }

    /** Plays the Switch B-button back / close sound. */
    public static void playBack(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedBack || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastBackMs < 60) return;
        lastBackMs = now;
        pool.play(idBack, g, g, 1, 0, 1.0f);
    }
}

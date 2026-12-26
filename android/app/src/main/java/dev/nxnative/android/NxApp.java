package dev.nxnative.android;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Runs first in every process of the app (the launcher, :game, :pack, :readiness, :selftest): a .nup picked in place opens there as any .nup (PickedNup) */
public final class NxApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        PathUtil.app = this;   // a picked folder on an SD card or USB drive: its mount from StorageManager (PathUtil.listedMount)
        PickedNup.install(this);
        migrateSaveFolder();   // ONYX: the old Default save folder is now Settings > Library > Folders > Saves folder
        dev.peanuts.ui.AppScreens.install(this);   // PEANUTS: the app's pages in other processes keep the second display's page (dev.peanuts.ui.AppScreens)
        dev.peanuts.build.Kits.attach(this);   // PEANUTS: build kits: every process reads a fix release's game index (Kits.index), the packer's version check too
        dev.peanuts.ui.SystemBars.install(this);   // landscape: the launcher's pages without Android's status and navigation bars, as a game
        // ONYX: Enforce exclusive immersive fullscreen + Switch layout app-wide keys + Frame-1 focus on EVERY visible Activity!
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private boolean shouldApply(Activity a) {
                String n = a.getClass().getSimpleName();
                return !"Command".equals(n) && !"FrontendLaunch".equals(n) && !"GameActivity".equals(n);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) { if (shouldApply(a)) dev.onyx.ui.OnyxTheme.applyWindow(a); }
            @Override public void onActivityResumed(Activity a) {
                if (shouldApply(a)) {
                    dev.onyx.ui.OnyxTheme.applyWindow(a);
                    dev.onyx.ui.SwitchFocus.ensureActivityHasFocus(a);
                }
            }
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    /** ONYX: a Default save folder chosen in 0.3 becomes the Saves folder (dev.peanuts.PeanutsPrefs.saveDir) once. Saves stay where they are: a game keeps playing the save it has until the folder is set up */
    private void migrateSaveFolder() {
        try {
            String old = Prefs.defaultSaveDir(this);
            if (old == null) return;
            if (dev.peanuts.PeanutsPrefs.saveDir(this) == null) dev.peanuts.PeanutsPrefs.saveDir(this, old);
            Prefs.defaultSaveDir(this, null);
        } catch (RuntimeException e) { android.util.Log.w("onyx", "saves folder migration: " + e); }
    }
}

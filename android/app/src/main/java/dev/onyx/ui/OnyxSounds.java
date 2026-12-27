package dev.onyx.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import dev.nxnative.android.R;
import dev.peanuts.ui.PUi;

/**
 * Low-latency Prism Native UI sound effects with custom per-slot user audio import:
 * - Supports custom imported .wav / .ogg / .mp3 files for every UI cue (stored in files/custom_ui_sounds/)
 * - Reloads immediately on import or reset with zero app restart required.
 */
public final class OnyxSounds {
    private OnyxSounds() {}

    public static final int REQ_UI_SOUND = 97;

    public enum Slot {
        NAV("nav", "Navigation tick", "D-pad & menu focus movement", R.raw.ui_nav),
        NAV_SCROLL("nav_scroll", "Home scroll sound", "Layered Home software row scroll", R.raw.ui_nav_scroll),
        CLICK("click", "Confirm / Click", "A-button confirm & toggle", R.raw.ui_klick),
        BACK("back", "Back / Cancel", "B-button back & dismiss", R.raw.ui_back),
        DOCK("dock", "Dock icon select", "Bottom applet dock & profile hover", R.raw.ui_dock),
        WRAP("wrap", "Edge wrap", "Carousel edge / wrap-around", R.raw.ui_wrap),
        ENTER("enter", "Launch / Enter", "Open screen or launch software", R.raw.ui_enter),
        STARTUP("startup", "Startup chime", "Played once when Prism Native opens", R.raw.ui_startup);

        public final String key, label, desc;
        public final int rawRes;
        Slot(String key, String label, String desc, int rawRes) {
            this.key = key; this.label = label; this.desc = desc; this.rawRes = rawRes;
        }
    }

    private static final String PREFS = "onyx_custom_sounds";
    private static SoundPool pool;
    private static int idStartup, idNav, idNavScroll, idDock, idClick, idEnter, idBack, idWrap;
    private static boolean loadedStartup, loadedNav, loadedNavScroll, loadedDock, loadedClick, loadedEnter, loadedBack, loadedWrap;
    private static boolean startupRequested, startupPlayed;
    private static long lastNavMs, lastClickMs, lastBackMs, lastEnterMs;

    private static Slot pendingSlot;
    private static Runnable pendingAfterPick;

    private static File soundDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "custom_ui_sounds");
    }

    private static File customFile(Context c, Slot s) {
        return new File(soundDir(c), s.key + ".audio");
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String customLabel(Context c, Slot s) {
        File f = customFile(c, s);
        if (!f.isFile() || f.length() < 64) return null;
        String name = prefs(c).getString("name_" + s.key, null);
        return (name != null && !name.isEmpty()) ? name : "Custom audio";
    }

    public static int customCount(Context c) {
        int n = 0;
        for (Slot s : Slot.values()) if (customLabel(c, s) != null) n++;
        return n;
    }

    public static synchronized void reload(Context c) {
        if (pool != null) {
            try { pool.release(); } catch (Throwable ignored) {}
            pool = null;
        }
        idStartup = idNav = idNavScroll = idDock = idClick = idEnter = idBack = idWrap = 0;
        loadedStartup = loadedNav = loadedNavScroll = loadedDock = loadedClick = loadedEnter = loadedBack = loadedWrap = false;
        if (c != null) ensureInit(c);
    }

    private static int loadSlot(SoundPool sp, Context app, Slot s) {
        File cf = customFile(app, s);
        if (cf.isFile() && cf.length() >= 64) {
            try {
                int id = sp.load(cf.getPath(), 1);
                if (id > 0) return id;
            } catch (RuntimeException ignored) {}
        }
        return sp.load(app, s.rawRes, 1);
    }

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
            idStartup   = loadSlot(pool, app, Slot.STARTUP);
            idNav       = loadSlot(pool, app, Slot.NAV);
            idNavScroll = loadSlot(pool, app, Slot.NAV_SCROLL);
            idDock      = loadSlot(pool, app, Slot.DOCK);
            idClick     = loadSlot(pool, app, Slot.CLICK);
            idEnter     = loadSlot(pool, app, Slot.ENTER);
            idBack      = loadSlot(pool, app, Slot.BACK);
            idWrap      = loadSlot(pool, app, Slot.WRAP);
        } catch (RuntimeException ignored) {
        }
    }

    private static float gain(Context c, float base) {
        if (c == null || OnyxTheme.muteUiSounds(c)) return 0f;
        int pct = OnyxTheme.uiSoundVolume(c);
        if (pct <= 0) return 0f;
        float norm = pct / 100f;
        return Math.min(1.0f, base * (norm * norm));
    }

    public static void playSlotPreview(Context c, Slot s) {
        if (c == null || s == null) return;
        ensureInit(c);
        if (pool == null) return;
        float g = Math.max(0.45f, gain(c, 0.92f));
        int id = 0;
        switch (s) {
            case NAV: id = loadedNav ? idNav : 0; break;
            case NAV_SCROLL: id = loadedNavScroll ? idNavScroll : 0; break;
            case CLICK: id = loadedClick ? idClick : 0; break;
            case BACK: id = loadedBack ? idBack : 0; break;
            case DOCK: id = loadedDock ? idDock : 0; break;
            case WRAP: id = loadedWrap ? idWrap : 0; break;
            case ENTER: id = loadedEnter ? idEnter : 0; break;
            case STARTUP: id = loadedStartup ? idStartup : 0; break;
        }
        if (id > 0) pool.play(id, g, g, 1, 0, 1.0f);
    }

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

    public static void playClick(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedClick || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastClickMs < 40) return;
        lastClickMs = now;
        pool.play(idClick, g, g, 1, 0, 1.0f);
    }

    public static void playEnter(Context c) {
        float g = gain(c, 0.96f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedEnter || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastEnterMs < 80) return;
        lastEnterMs = now;
        pool.play(idEnter, g, g, 1, 0, 1.0f);
    }

    public static void playBack(Context c) {
        float g = gain(c, 0.94f);
        if (g <= 0f) return;
        ensureInit(c);
        if (!loadedBack || pool == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastBackMs < 40) return;
        lastBackMs = now;
        pool.play(idBack, g, g, 1, 0, 1.0f);
    }

    // ---- Custom UI Sounds Manager (Settings › App › Sounds) ----

    /** Opens the Prism Home UI Sounds tab dialog: master On/Off toggle + per-sound custom import boxes when On. */
    public static void openSoundsManager(Activity a, Runnable onChanged) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        boolean dark = OnyxTheme.dark(a);
        int cardBg = dark ? 0xFF3A3A3A : 0xFFFFFFFF;
        int ink = dark ? 0xFFF7F7F7 : 0xFF222222;
        int quiet = dark ? 0xFFB0B4BC : 0xFF646870;
        int accent = OnyxTheme.focusBase(a);
        int hairline = dark ? 0xFF535353 : 0xFFD0D0D0;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(PUi.dp(a, 18), PUi.dp(a, 8), PUi.dp(a, 18), PUi.dp(a, 8));

        // 1. Master UI Sounds On / Off row
        boolean isOn = !OnyxTheme.muteUiSounds(a);
        LinearLayout toggleRow = PUi.row(a);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(PUi.dp(a, 14), PUi.dp(a, 12), PUi.dp(a, 14), PUi.dp(a, 12));
        toggleRow.setFocusable(true);
        toggleRow.setClickable(true);
        toggleRow.setBackground(focusBox(a, cardBg, hairline, accent));

        LinearLayout tCol = new LinearLayout(a);
        tCol.setOrientation(LinearLayout.VERTICAL);
        TextView tLabel = new TextView(a);
        tLabel.setText("UI Sounds");
        tLabel.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
        tLabel.setTextSize(15f);
        tLabel.setTextColor(ink);
        tCol.addView(tLabel, PUi.fill());
        TextView tSub = new TextView(a);
        tSub.setText(isOn ? "On · Custom audio files can be imported below" : "Off · Turn on to customize individual UI sounds");
        tSub.setTypeface(OnyxTheme.switchFont(a));
        tSub.setTextSize(12.5f);
        tSub.setTextColor(quiet);
        tCol.addView(tSub, PUi.fill());
        toggleRow.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(a);
        sw.setChecked(isOn);
        sw.setFocusable(false);
        sw.setClickable(false);
        toggleRow.addView(sw, PUi.wrap());
        root.addView(toggleRow, PUi.fill());

        // 2. Collapsible Custom Sound Slots container (shown whenever UI Sounds is ON)
        LinearLayout slotsWrap = new LinearLayout(a);
        slotsWrap.setOrientation(LinearLayout.VERTICAL);
        slotsWrap.setVisibility(isOn ? View.VISIBLE : View.GONE);

        TextView head = new TextView(a);
        head.setText("Import Custom UI Sounds (.wav, .ogg, .mp3)");
        head.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
        head.setTextSize(13f);
        head.setTextColor(OnyxTheme.focusInk(a));
        PUi.add(slotsWrap, head, 14);

        ScrollView sv = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 270));
        svlp.topMargin = PUi.dp(a, 8);
        slotsWrap.addView(sv, svlp);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        Runnable populateSlots = () -> {
            list.removeAllViews();
            for (Slot s : Slot.values()) {
                LinearLayout row = PUi.row(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(PUi.dp(a, 14), PUi.dp(a, 10), PUi.dp(a, 14), PUi.dp(a, 10));
                row.setFocusable(true);
                row.setClickable(true);
                row.setBackground(focusBox(a, cardBg, hairline, accent));

                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView name = new TextView(a);
                name.setText(s.label);
                name.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
                name.setTextSize(14f);
                name.setTextColor(ink);
                col.addView(name, PUi.fill());

                String cur = customLabel(a, s);
                TextView sub = new TextView(a);
                sub.setText(cur != null ? "Custom: " + cur : "Default · " + s.desc);
                sub.setTypeface(OnyxTheme.switchFont(a));
                sub.setTextSize(12f);
                sub.setTextColor(cur != null ? OnyxTheme.focusInk(a) : quiet);
                col.addView(sub, PUi.fill());
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView action = new TextView(a);
                action.setText(cur != null ? "Change" : "Import");
                action.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
                action.setTextSize(12.5f);
                action.setTextColor(OnyxTheme.focusInk(a));
                row.addView(action, PUi.wrap());

                row.setOnFocusChangeListener((v, has) -> { if (has) playNav(a); });
                row.setOnClickListener(v -> {
                    playClick(a);
                    String hasCustom = customLabel(a, s);
                    String[] opts = hasCustom != null
                            ? new String[]{"Import audio file…", "Preview sound", "Reset to default"}
                            : new String[]{"Import audio file…", "Preview default"};
                    AlertDialog subDlg = new AlertDialog.Builder(a)
                            .setTitle(s.label)
                            .setItems(opts, (d2, which) -> {
                                if (which == 0) {
                                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                                    pickAudio(a, s, () -> {
                                        if (onChanged != null) onChanged.run();
                                        openSoundsManager(a, onChanged);
                                    });
                                } else if (which == 1) {
                                    playSlotPreview(a, s);
                                } else if (which == 2) {
                                    resetSlot(a, s);
                                    Toast.makeText(a, s.label + " reset to default", Toast.LENGTH_SHORT).show();
                                    if (onChanged != null) onChanged.run();
                                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                                    openSoundsManager(a, onChanged);
                                }
                            })
                            .setNegativeButton("Cancel", null)
                            .create();
                    OnyxTheme.styleDialog(subDlg);
                    subDlg.show();
                });

                LinearLayout.LayoutParams rlp = PUi.fill();
                rlp.bottomMargin = PUi.dp(a, 8);
                list.addView(row, rlp);
            }
        };
        populateSlots.run();
        root.addView(slotsWrap, PUi.fill());

        toggleRow.setOnClickListener(v -> {
            boolean nowOn = !sw.isChecked();
            sw.setChecked(nowOn);
            OnyxTheme.muteUiSounds(a, !nowOn);
            dev.peanuts.ui.Sounds.on(a, nowOn);
            tSub.setText(nowOn ? "On · Custom audio files can be imported below" : "Off · Turn on to customize individual UI sounds");
            slotsWrap.setVisibility(nowOn ? View.VISIBLE : View.GONE);
            if (nowOn) playClick(a);
            if (onChanged != null) onChanged.run();
        });

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("UI Sounds")
                .setView(root)
                .setPositiveButton("Done", (d, w) -> playClick(a));
        if (customCount(a) > 0) {
            b.setNeutralButton("Reset all", (d, w) -> {
                resetAll(a);
                Toast.makeText(a, "All UI sounds reset to default", Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            });
        }
        AlertDialog d = b.create();
        dlgRef[0] = d;
        OnyxTheme.styleDialog(d);
        d.show();
        toggleRow.post(toggleRow::requestFocus);
    }

    private static StateListDrawable focusBox(Context c, int bgCol, int hairline, int accent) {
        GradientDrawable norm = new GradientDrawable();
        norm.setColor(bgCol);
        norm.setCornerRadius(PUi.dp(c, 6));
        norm.setStroke(Math.max(1, PUi.dp(c, 1)), hairline);

        GradientDrawable foc = new GradientDrawable();
        foc.setColor(bgCol);
        foc.setCornerRadius(PUi.dp(c, 6));
        foc.setStroke(PUi.dp(c, 2.5f), accent);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, foc);
        sld.addState(new int[]{android.R.attr.state_pressed}, foc);
        sld.addState(new int[]{}, norm);
        return sld;
    }

    private static void pickAudio(Activity a, Slot s, Runnable after) {
        pendingSlot = s;
        pendingAfterPick = after;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*");
            a.startActivityForResult(i, REQ_UI_SOUND);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(a, "No audio file picker available on this device.", Toast.LENGTH_LONG).show();
        }
    }

    /** Called from MainActivity.onActivityResult via LibrarySettings.result(). */
    public static boolean result(Activity a, int request, int result, Intent data) {
        if (request != REQ_UI_SOUND) return false;
        Slot s = pendingSlot;
        Runnable after = pendingAfterPick;
        pendingSlot = null;
        pendingAfterPick = null;
        Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri == null || s == null) return true;
        try {
            File dir = soundDir(a);
            if (!dir.isDirectory()) dir.mkdirs();
            File dst = customFile(a, s);
            File tmp = new File(dir, s.key + ".tmp");
            long total = 0;
            try (InputStream in = a.getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new java.io.IOException("no stream");
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 2 * 1024 * 1024) throw new java.io.IOException("Audio file must be under 2 MB");
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            if (total < 64) { tmp.delete(); throw new java.io.IOException("Audio file is empty"); }
            if (!tmp.renameTo(dst)) { tmp.delete(); throw new java.io.IOException("Could not save sound"); }
            String disp = displayName(a, uri);
            prefs(a).edit().putString("name_" + s.key, disp != null ? disp : "Custom audio").apply();
            reload(a);
            Toast.makeText(a, s.label + " updated (" + (disp != null ? disp : "custom") + ")", Toast.LENGTH_SHORT).show();
            if (after != null) after.run();
        } catch (Throwable t) {
            Toast.makeText(a, "Could not import sound: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Throwable ignored) {}
        return null;
    }

    public static void resetSlot(Context c, Slot s) {
        File f = customFile(c, s);
        if (f.isFile()) f.delete();
        prefs(c).edit().remove("name_" + s.key).apply();
        reload(c);
    }

    public static void resetAll(Context c) {
        for (Slot s : Slot.values()) {
            File f = customFile(c, s);
            if (f.isFile()) f.delete();
        }
        prefs(c).edit().clear().apply();
        reload(c);
    }
}

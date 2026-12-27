package dev.onyx.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

/**
 * Organized Appearance settings rows (Home interface, Theme style, Accent color, Color mode,
 * Background pattern, Cover style, Focus indicator, Grid density, Controller hints),
 * placed into Settings › Appearance by SettingsSections.
 */
public final class AppearanceSettings {
    private AppearanceSettings() {}

    public static void add(Activity a, LinearLayout card) {
        PUi.Setting layoutRow = new PUi.Setting(a, "", "Home interface", null)
                .value(OnyxTheme.homeLayout(a).label + " · " + OnyxTheme.homeLayout(a).summary)
                .chevron(a);
        layoutRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickHomeLayout(a)));
        card.addView(layoutRow.view);

        PUi.Setting styleRow = new PUi.Setting(a, "", "Theme style", null)
                .value(OnyxTheme.style(a).label + " · " + OnyxTheme.style(a).summary)
                .chevron(a);
        styleRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickStyle(a)));
        card.addView(styleRow.view);

        PUi.Setting accentRow = new PUi.Setting(a, "", "Accent color", null)
                .value(OnyxTheme.accent(a).label)
                .chevron(a);
        accentRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickAccent(a)));
        card.addView(accentRow.view);

        PUi.Setting modeRow = new PUi.Setting(a, "", "Color mode", null)
                .value(OnyxTheme.mode(a).label)
                .chevron(a);
        modeRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickMode(a)));
        card.addView(modeRow.view);

        PUi.Setting patternRow = new PUi.Setting(a, "", "Background pattern", null)
                .value(OnyxTheme.pattern(a).label)
                .chevron(a);
        patternRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickPattern(a)));
        card.addView(patternRow.view);

        PUi.Setting coverRow = new PUi.Setting(a, "", "Cover style", null)
                .value(OnyxTheme.coverLook(a).label)
                .chevron(a);
        coverRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickCover(a)));
        card.addView(coverRow.view);

        PUi.Setting focusRow = new PUi.Setting(a, "", "Focus indicator", null)
                .value(OnyxTheme.focusLook(a).label)
                .chevron(a);
        focusRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickFocus(a)));
        card.addView(focusRow.view);

        final PUi.Setting[] sgdbHolder = new PUi.Setting[1];
        PUi.Setting sgdbRow = new PUi.Setting(a, "", "SteamGridDB API key", null)
                .value(sgdbKeySummary(a))
                .chevron(a);
        sgdbRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> editSteamGridDbKey(a, sgdbHolder[0])));
        sgdbHolder[0] = sgdbRow;
        card.addView(sgdbRow.view);

        PUi.Setting rescrapeRow = new PUi.Setting(a, "", "Re-scrape artwork", null)
                .value("Clear cached backgrounds & logos and fetch fresh artwork")
                .chevron(a);
        rescrapeRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> rescrapeArtwork(a)));
        card.addView(rescrapeRow.view);

        PUi.Setting densityRow = new PUi.Setting(a, "", "Grid density", null)
                .value(OnyxTheme.density(a).label)
                .chevron(a);
        densityRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickDensity(a)));
        card.addView(densityRow.view);

        final PUi.Setting[] hintsHolder = new PUi.Setting[1];
        PUi.Setting hintsRow = new PUi.Setting(a, "", "Controller hints", null)
                .value(OnyxTheme.controllerHints(a) ? "Shown below Classic Grid while a controller is used" : "Hidden on Classic Grid")
                .toggle(a, OnyxTheme.controllerHints(a), (b, on) -> {
                    OnyxTheme.controllerHints(a, on);
                    if (hintsHolder[0] != null) hintsHolder[0].value(on ? "Shown below Classic Grid while a controller is used" : "Hidden on Classic Grid");
                });
        hintsHolder[0] = hintsRow;
        card.addView(hintsRow.view);

        final PUi.Setting[] muteHolder = new PUi.Setting[1];
        PUi.Setting muteRow = new PUi.Setting(a, "", "Mute UI sounds", null)
                .value(OnyxTheme.muteUiSounds(a) ? "Menu navigation, click, back, and startup sounds are muted" : "Switch menu sounds play gently while navigating")
                .toggle(a, OnyxTheme.muteUiSounds(a), (b, on) -> {
                    OnyxTheme.muteUiSounds(a, on);
                    if (muteHolder[0] != null) muteHolder[0].value(on ? "Menu navigation, click, back, and startup sounds are muted" : "Switch menu sounds play gently while navigating");
                });
        muteHolder[0] = muteRow;
        card.addView(muteRow.view);

        final PUi.Setting[] volHolder = new PUi.Setting[1];
        PUi.Setting volRow = new PUi.Setting(a, "", "UI sound volume", null)
                .value(OnyxTheme.uiSoundVolume(a) + "%")
                .chevron(a);
        volRow.view.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> pickUiVolume(a, volHolder[0])));
        volHolder[0] = volRow;
        card.addView(volRow.view);

        final PUi.Setting[] battHolder = new PUi.Setting[1];
        PUi.Setting battRow = new PUi.Setting(a, "", "Console battery (%)", null)
                .value(OnyxTheme.showBatteryPct(a) ? "Shows numeric battery percentage beside the battery icon" : "Shows battery icon only")
                .toggle(a, OnyxTheme.showBatteryPct(a), (b, on) -> {
                    OnyxTheme.showBatteryPct(a, on);
                    if (battHolder[0] != null) battHolder[0].value(on ? "Shows numeric battery percentage beside the battery icon" : "Shows battery icon only");
                });
        battHolder[0] = battRow;
        card.addView(battRow.view);

        final PUi.Setting[] clockHolder = new PUi.Setting[1];
        PUi.Setting clockRow = new PUi.Setting(a, "", "24-hour clock", null)
                .value(OnyxTheme.clock24Hour(a) ? "Top-right clock uses 24-hour time (14:30)" : "Top-right clock uses 12-hour time (2:30 PM)")
                .toggle(a, OnyxTheme.clock24Hour(a), (b, on) -> {
                    OnyxTheme.clock24Hour(a, on);
                    if (clockHolder[0] != null) clockHolder[0].value(on ? "Top-right clock uses 24-hour time (14:30)" : "Top-right clock uses 12-hour time (2:30 PM)");
                });
        clockHolder[0] = clockRow;
        card.addView(clockRow.view);
    }

    private static void pickUiVolume(Activity a, PUi.Setting row) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = PUi.dp(a, 18);
        box.setPadding(pad, pad, pad, PUi.dp(a, 8));
        int cur = OnyxTheme.uiSoundVolume(a);
        TextView lbl = PUi.text(a, cur == 0 ? "Muted (0%)" : cur + "%", 18, dev.nxnative.android.R.color.bn_text, 700);
        lbl.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(lbl, PUi.fill());
        android.widget.SeekBar bar = new android.widget.SeekBar(a);
        bar.setMax(100);
        bar.setProgress(cur);
        bar.setKeyProgressIncrement(10);
        final long[] lastPreviewMs = {0L};
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                lbl.setText(p == 0 ? "Muted (0%)" : p + "%");
                if (fromUser) {
                    if (p > 0 && OnyxTheme.muteUiSounds(a)) OnyxTheme.muteUiSounds(a, false);
                    OnyxTheme.uiSoundVolume(a, p);
                    if (row != null) row.value(p + "%");
                    long now = android.os.SystemClock.uptimeMillis();
                    if (p > 0 && now - lastPreviewMs[0] >= 110) {
                        lastPreviewMs[0] = now;
                        OnyxSounds.playNav(a);
                    }
                }
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) { OnyxSounds.playClick(a); }
        });
        PUi.add(box, bar, 14);
        AlertDialog d = PUi.sheet(a, "UI sound volume", box)
                .setPositiveButton("Done", (x, w) -> OnyxSounds.playClick(a))
                .create();
        OnyxTheme.styleDialog(d);
        d.show();
        bar.post(bar::requestFocus);
    }

    private static android.graphics.drawable.Drawable focusForeground(Activity a, float radiusDp) {
        android.graphics.drawable.StateListDrawable sld = new android.graphics.drawable.StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, OnyxDrawables.focusFrame(a, radiusDp));
        sld.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        return sld;
    }

    private static String sgdbKeySummary(Activity a) {
        String k = dev.peanuts.PeanutsPrefs.steamGridDbKey(a);
        if (k == null || k.isEmpty()) return "Not set";
        String tail = k.length() >= 4 ? k.substring(k.length() - 4) : k;
        return "Connected (\u2022\u2022\u2022\u2022" + tail + ")";
    }

    private static void editSteamGridDbKey(Activity a, PUi.Setting row) {
        boolean dark = OnyxTheme.dark(a);
        int bgSurf = dark ? 0xFF262626 : 0xFFF5F5F5;
        int ink = dark ? 0xFFF7F7F7 : 0xFF222222;
        int quiet = dark ? 0xFFB8B8B8 : 0xFF646464;
        int accent = OnyxTheme.accentColor(a);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = PUi.dp(a, 20);
        box.setPadding(pad, PUi.dp(a, 14), pad, PUi.dp(a, 6));

        TextView intro = new TextView(a);
        intro.setText("Add a free SteamGridDB API key for crisp textless hero backgrounds and transparent logos across Switch 1, Switch 2, and indie games.");
        intro.setTypeface(OnyxTheme.switchFont(a));
        intro.setTextSize(13.5f);
        intro.setTextColor(ink);
        intro.setLineSpacing(0f, 1.25f);
        box.addView(intro, PUi.fill());

        TextView urlHint = new TextView(a);
        urlHint.setText("Get a free key at: steamgriddb.com/profile/preferences/api");
        urlHint.setTypeface(OnyxTheme.switchFont(a));
        urlHint.setTextSize(12f);
        urlHint.setTextColor(accent);
        PUi.add(box, urlHint, 8);

        android.widget.EditText input = new android.widget.EditText(a);
        input.setSingleLine(true);
        input.setHint("Paste SteamGridDB API key");
        input.setText(dev.peanuts.PeanutsPrefs.steamGridDbKey(a));
        input.setSelection(input.getText().length());
        input.setTypeface(android.graphics.Typeface.MONOSPACE);
        input.setTextSize(13.5f);
        input.setTextColor(ink);
        input.setHintTextColor(quiet);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        int inPadH = PUi.dp(a, 14), inPadV = PUi.dp(a, 12);
        input.setPadding(inPadH, inPadV, inPadH, inPadV);
        GradientDrawable fieldBg = new GradientDrawable();
        fieldBg.setColor(bgSurf);
        fieldBg.setCornerRadius(PUi.dp(a, 6));
        fieldBg.setStroke(PUi.dp(a, 1.5f), accent);
        input.setBackground(fieldBg);
        PUi.add(box, input, 14);

        TextView status = new TextView(a);
        status.setTypeface(OnyxTheme.switchFont(a));
        status.setTextSize(12.5f);
        status.setTextColor(quiet);
        status.setText(dev.peanuts.PeanutsPrefs.steamGridDbKey(a).isEmpty()
                ? "Stored locally on device and never written to logs."
                : "Key saved. Tap Test & Save to verify or replace it.");
        PUi.add(box, status, 10);

        AlertDialog.Builder b = PUi.sheet(a, "SteamGridDB API key", box)
                .setPositiveButton("Test & Save", null)
                .setNegativeButton("Cancel", null);
        if (!dev.peanuts.PeanutsPrefs.steamGridDbKey(a).isEmpty()) {
            b.setNeutralButton("Clear key", (dlg, w) -> {
                dev.peanuts.PeanutsPrefs.steamGridDbKey(a, "");
                if (row != null) row.value(sgdbKeySummary(a));
                OnyxSounds.playClick(a);
                android.widget.Toast.makeText(a, "SteamGridDB API key cleared", android.widget.Toast.LENGTH_SHORT).show();
            });
        }
        AlertDialog d = b.create();
        OnyxTheme.styleDialog(d);
        d.show();

        android.widget.Button saveBtn = d.getButton(AlertDialog.BUTTON_POSITIVE);
        if (saveBtn != null) {
            saveBtn.setOnClickListener(v -> {
                String key = input.getText() == null ? "" : input.getText().toString().trim();
                if (key.isEmpty()) {
                    dev.peanuts.PeanutsPrefs.steamGridDbKey(a, "");
                    if (row != null) row.value(sgdbKeySummary(a));
                    d.dismiss();
                    return;
                }
                saveBtn.setEnabled(false);
                status.setTextColor(accent);
                status.setText("Verifying key with SteamGridDB\u2026");
                new Thread(() -> {
                    int code = dev.peanuts.ui.LaunchArt.testSteamGridDbKey(key);
                    a.runOnUiThread(() -> {
                        if (!d.isShowing()) return;
                        saveBtn.setEnabled(true);
                        if (code == 200) {
                            dev.peanuts.PeanutsPrefs.steamGridDbKey(a, key);
                            dev.peanuts.ui.LaunchArt.clearAllCache(a);
                            if (row != null) row.value(sgdbKeySummary(a));
                            OnyxSounds.playClick(a);
                            d.dismiss();
                            android.widget.Toast.makeText(a, "SteamGridDB connected — artwork will refresh automatically", android.widget.Toast.LENGTH_LONG).show();
                        } else if (code == 401 || code == 403) {
                            status.setTextColor(0xFFE53935);
                            status.setText("Invalid API key (HTTP " + code + "). Check the key and try again.");
                        } else {
                            // Offline or transient network error: still allow saving so user isn't blocked offline
                            dev.peanuts.PeanutsPrefs.steamGridDbKey(a, key);
                            if (row != null) row.value(sgdbKeySummary(a));
                            OnyxSounds.playClick(a);
                            d.dismiss();
                            android.widget.Toast.makeText(a, "Key saved (could not reach SteamGridDB right now)", android.widget.Toast.LENGTH_LONG).show();
                        }
                    });
                }, "prism-sgdb-test").start();
            });
        }
        input.post(input::requestFocus);
    }

    private static void rescrapeArtwork(Activity a) {
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Re-scrape artwork")
                .setMessage("Clears all cached scraped backgrounds and marquee logos so every title fetches fresh textless art when hovered. Custom banners you chose yourself are kept.")
                .setPositiveButton("Re-scrape now", (dlg, w) -> {
                    OnyxSounds.playClick(a);
                    new Thread(() -> {
                        int cleared = dev.peanuts.ui.LaunchArt.clearAllCache(a);
                        a.runOnUiThread(() -> android.widget.Toast.makeText(
                                a,
                                cleared > 0 ? "Cleared artwork for " + cleared + " titles — refreshing on hover" : "Artwork cache cleared",
                                android.widget.Toast.LENGTH_SHORT).show());
                    }, "prism-art-clear").start();
                })
                .setNegativeButton("Cancel", null)
                .create();
        OnyxTheme.styleDialog(d);
        d.show();
    }

    private static void apply(Activity a) {
        a.recreate();
    }

    private static void pickHomeLayout(Activity a) {
        OnyxTheme.HomeLayout[] all = OnyxTheme.HomeLayout.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.HomeLayout cur = OnyxTheme.homeLayout(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label + " — " + all[i].summary; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Home interface")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.homeLayout(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }

    private static View styleSwatch(Activity a, OnyxTheme.Style s) {
        boolean d = OnyxTheme.dark(a);
        int ac = OnyxTheme.accentColor(a);
        boolean oled = s == OnyxTheme.Style.OLED;
        int bg = oled ? (d ? 0xFF000000 : 0xFFFFFFFF) : (d ? 0xFF2D2D2D : 0xFFEBEBEB);
        int card = oled ? (d ? 0xFF0B0E14 : 0xFFF8FAFC) : (d ? 0xFF383838 : 0xFFFFFFFF);
        int stroke = oled ? (d ? 0xFF334155 : 0xFFCBD5E1) : (d ? 0xFF555555 : 0xFFC8C8C8);

        GradientDrawable outer = new GradientDrawable();
        outer.setColor(bg);
        outer.setCornerRadius(PUi.dp(a, 8));
        outer.setStroke(PUi.dp(a, 1), OnyxTheme.stroke(a));

        GradientDrawable inner = new GradientDrawable();
        inner.setColor(card);
        inner.setCornerRadius(PUi.dp(a, 4));
        inner.setStroke(PUi.dp(a, 1.25f), stroke);

        GradientDrawable pill = new GradientDrawable();
        pill.setColor(ac);
        pill.setCornerRadius(PUi.dp(a, 3));

        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{outer, inner, pill});
        layers.setLayerInset(1, PUi.dp(a, 6), PUi.dp(a, 6), PUi.dp(a, 6), PUi.dp(a, 6));
        layers.setLayerInset(2, PUi.dp(a, 12), PUi.dp(a, 14), PUi.dp(a, 12), PUi.dp(a, 14));

        View sw = new View(a);
        sw.setBackground(layers);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(PUi.dp(a, 52), PUi.dp(a, 38));
        lp.setMarginEnd(PUi.dp(a, 14));
        sw.setLayoutParams(lp);
        return sw;
    }

    private static void pickStyle(Activity a) {
        OnyxTheme.Style[] all = OnyxTheme.Style.values();
        OnyxTheme.Style cur = OnyxTheme.style(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        AlertDialog[] holder = new AlertDialog[1];
        for (OnyxTheme.Style s : all) {
            boolean on = s == cur;
            LinearLayout row = PUi.row(a);
            row.setPadding(PUi.dp(a, 12), PUi.dp(a, 10), PUi.dp(a, 12), PUi.dp(a, 10));
            row.setDefaultFocusHighlightEnabled(false);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(on ? OnyxDrawables.well(a, 12) : OnyxDrawables.ripple(a, new android.graphics.drawable.ColorDrawable(0), 12));
            row.setForeground(focusForeground(a, 12));
            row.addView(styleSwatch(a, s));

            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView title = PUi.text(a, s.label + (on ? "  ✓" : ""), 15,
                    on ? dev.nxnative.android.R.color.bn_accent : dev.nxnative.android.R.color.bn_text, 700);
            TextView sub = PUi.small(a, s.summary);
            col.addView(title);
            PUi.add(col, sub, 2);
            row.addView(col, PUi.weight());
            row.setOnClickListener(v -> {
                Haptics.play(v, Haptics.Word.CLICK);
                if (holder[0] != null) holder[0].dismiss();
                if (s != cur) { OnyxTheme.style(a, s); apply(a); }
            });
            PUi.add(list, row, list.getChildCount() == 0 ? 0 : 8);
        }
        holder[0] = PUi.sheet(a, "Theme style", list).setNegativeButton("Cancel", null).show();
    }

    private static void pickAccent(Activity a) {
        OnyxTheme.Accent[] all = OnyxTheme.Accent.values();
        OnyxTheme.Accent cur = OnyxTheme.accent(a);
        boolean dark = OnyxTheme.dark(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        AlertDialog[] holder = new AlertDialog[1];
        for (OnyxTheme.Accent ac : all) {
            boolean on = ac == cur;
            LinearLayout row = PUi.row(a);
            row.setPadding(PUi.dp(a, 14), PUi.dp(a, 11), PUi.dp(a, 14), PUi.dp(a, 11));
            row.setDefaultFocusHighlightEnabled(false);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(on ? OnyxDrawables.well(a, 12) : OnyxDrawables.ripple(a, new android.graphics.drawable.ColorDrawable(0), 12));
            row.setForeground(focusForeground(a, 12));

            View dot = new View(a);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(dark ? ac.darkColor : ac.lightColor);
            dg.setStroke(PUi.dp(a, 1.5f), OnyxTheme.stroke(a));
            dot.setBackground(dg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(PUi.dp(a, 24), PUi.dp(a, 24));
            dlp.setMarginEnd(PUi.dp(a, 14));
            row.addView(dot, dlp);

            TextView label = PUi.text(a, ac.label + (on ? "  ✓" : ""), 15,
                    on ? dev.nxnative.android.R.color.bn_accent : dev.nxnative.android.R.color.bn_text, 600);
            label.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(label, PUi.weight());

            row.setOnClickListener(v -> {
                Haptics.play(v, Haptics.Word.CLICK);
                if (holder[0] != null) holder[0].dismiss();
                if (ac != cur) { OnyxTheme.accent(a, ac); apply(a); }
            });
            PUi.add(list, row, list.getChildCount() == 0 ? 0 : 6);
        }
        holder[0] = PUi.sheet(a, "Accent color", list).setNegativeButton("Cancel", null).show();
    }

    private static void pickMode(Activity a) {
        OnyxTheme.Mode[] all = OnyxTheme.Mode.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.Mode cur = OnyxTheme.mode(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Color mode")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.mode(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }

    private static void pickPattern(Activity a) {
        OnyxTheme.Pattern[] all = OnyxTheme.Pattern.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.Pattern cur = OnyxTheme.pattern(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Background pattern")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.pattern(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }

    private static void pickCover(Activity a) {
        OnyxTheme.CoverLook[] all = OnyxTheme.CoverLook.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.CoverLook cur = OnyxTheme.coverLook(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Cover style")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.coverLook(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }

    private static void pickFocus(Activity a) {
        OnyxTheme.FocusLook[] all = OnyxTheme.FocusLook.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.FocusLook cur = OnyxTheme.focusLook(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Focus indicator")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.focusLook(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }

    private static void pickDensity(Activity a) {
        OnyxTheme.Density[] all = OnyxTheme.Density.values();
        String[] labels = new String[all.length];
        int sel = 0;
        OnyxTheme.Density cur = OnyxTheme.density(a);
        for (int i = 0; i < all.length; i++) { labels[i] = all[i].label; if (all[i] == cur) sel = i; }
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Grid density")
                .setSingleChoiceItems(labels, sel, (dlg, w) -> {
                    dlg.dismiss();
                    if (all[w] != cur) { OnyxTheme.density(a, all[w]); apply(a); }
                })
                .setNegativeButton("Cancel", null).show();
        OnyxTheme.styleDialog(d);
    }
}

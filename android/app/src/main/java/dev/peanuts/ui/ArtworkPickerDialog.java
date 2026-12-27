package dev.peanuts.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.onyx.ui.CatalogArt;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.peanuts.PeanutsPrefs;

/**
 * Switch-inspired, 100% controller-navigable Per-Game Multi-Source Artwork Picker for Game Options:
 * - Supports Cover ("grids"), Background ("heroes"), and Marquee Logo ("logos").
 * - Offers 3 selectable scraper sources in a clean Switch segmented tab bar:
 *     1. SteamGridDB (when API key is configured; shows a clean setup prompt when unset)
 *     2. LaunchBox DB (free, no API key required — covers, fanart backgrounds, clear logos)
 *     3. Steam & Web (free, no API key required — Steam Store CDN heroes/covers/screenshots & Wikimedia logos)
 * - Always offers "Choose photo from device" and "Reset to auto".
 */
final class ArtworkPickerDialog {
    private ArtworkPickerDialog() {}

    enum Kind {
        COVER("Cover art", "grids", 1.0f, 3),
        HERO("Background art", "heroes", 16f / 9f, 2),
        LOGO("Marquee logo", "logos", 2.2f, 2);

        final String title, sgdbKind;
        final float aspect;
        final int cols;
        Kind(String title, String sgdbKind, float aspect, int cols) {
            this.title = title; this.sgdbKind = sgdbKind; this.aspect = aspect; this.cols = cols;
        }
    }

    private enum Source {
        SGDB("SteamGridDB"),
        LAUNCHBOX("LaunchBox DB"),
        STEAM_WEB("Steam & Web");

        final String label;
        Source(String label) { this.label = label; }
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "prism-art-picker");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 2);
        return t;
    });

    static void open(Activity a, String titleId, String gameName, Kind kind,
                     Runnable onPickDevice, Runnable onReset, Runnable onApplied) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        final boolean dark = OnyxTheme.dark(a);
        final int cardBg = dark ? 0xFF3A3A3A : 0xFFFFFFFF;
        final int ink = dark ? 0xFFF7F7F7 : 0xFF222222;
        final int quiet = dark ? 0xFFB0B4BC : 0xFF646870;
        final int accent = OnyxTheme.focusBase(a);
        final int hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        final String apiKey = PeanutsPrefs.steamGridDbKey(a);
        final boolean hasKey = !apiKey.isEmpty();
        final boolean isSwitch2 = titleId != null && titleId.trim().toUpperCase(Locale.ROOT).startsWith("04");

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(PUi.dp(a, 18), PUi.dp(a, 10), PUi.dp(a, 18), PUi.dp(a, 10));

        final AlertDialog[] dlgRef = new AlertDialog[1];

        // 1. Top action row: Choose from device photos + Reset to automatic
        LinearLayout actions = PUi.row(a);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        TextView pickBtn = actionChip(a, "Choose photo from device", accent, dark, true, () -> {
            OnyxSounds.playClick(a);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (onPickDevice != null) onPickDevice.run();
        });
        actions.addView(pickBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (onReset != null) {
            TextView resetBtn = actionChip(a, "Reset to auto", cardBg, dark, false, () -> {
                OnyxSounds.playClick(a);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                onReset.run();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.setMarginStart(PUi.dp(a, 10));
            actions.addView(resetBtn, rlp);
        }
        root.addView(actions, PUi.fill());

        // Divider
        View div = new View(a);
        div.setBackgroundColor(hairline);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1)));
        dlp.topMargin = PUi.dp(a, 12);
        dlp.bottomMargin = PUi.dp(a, 10);
        root.addView(div, dlp);

        // 2. Multi-source Switch-styled scraper tab bar (SteamGridDB | LaunchBox DB | Steam & Web)
        LinearLayout sourceBar = PUi.row(a);
        sourceBar.setGravity(Gravity.CENTER_VERTICAL);
        final Source[] sources = Source.values();
        final TextView[] tabViews = new TextView[sources.length];
        final Source[] activeSource = { hasKey ? Source.SGDB : Source.LAUNCHBOX };
        final int[] loadGen = { 0 };
        final boolean[] closed = { false };

        // Content area below tabs
        TextView status = new TextView(a);
        status.setTypeface(OnyxTheme.switchFont(a));
        status.setTextSize(12.5f);
        status.setTextColor(quiet);

        ProgressBar spin = new ProgressBar(a);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 28));
        spLp.gravity = Gravity.CENTER_HORIZONTAL;
        spLp.topMargin = PUi.dp(a, 14);
        spLp.bottomMargin = PUi.dp(a, 14);

        // Greyed-out SteamGridDB key prompt (only shown when SteamGridDB tab is selected without a key)
        LinearLayout locked = new LinearLayout(a);
        locked.setOrientation(LinearLayout.VERTICAL);
        locked.setPadding(PUi.dp(a, 16), PUi.dp(a, 16), PUi.dp(a, 16), PUi.dp(a, 16));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(cardBg);
        lbg.setCornerRadius(PUi.dp(a, 8));
        lbg.setStroke(Math.max(1, PUi.dp(a, 1)), hairline);
        locked.setBackground(lbg);
        locked.setAlpha(0.72f);

        TextView lTitle = new TextView(a);
        lTitle.setText("Enter SteamGridDB API token to browse SteamGridDB");
        lTitle.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
        lTitle.setTextSize(14f);
        lTitle.setTextColor(ink);
        locked.addView(lTitle, PUi.fill());

        TextView lSub = new TextView(a);
        lSub.setText("Add your free key in Settings › Appearance › SteamGridDB API key, or switch to LaunchBox DB or Steam & Web above to scrape for free right now.");
        lSub.setTypeface(OnyxTheme.switchFont(a));
        lSub.setTextSize(12.5f);
        lSub.setTextColor(quiet);
        lSub.setLineSpacing(0f, 1.25f);
        PUi.add(locked, lSub, 6);
        locked.setVisibility(View.GONE);

        ScrollView galleryScroll = new ScrollView(a);
        galleryScroll.setVerticalScrollBarEnabled(true);
        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(kind.cols);
        grid.setUseDefaultMargins(false);
        galleryScroll.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 275));
        glp.topMargin = PUi.dp(a, 8);
        galleryScroll.setVisibility(View.GONE);

        final Runnable[] loadSourceRef = new Runnable[1];

        Runnable styleTabs = () -> {
            int onAcc = OnyxTheme.onAccent(a);
            int bright = OnyxTheme.focusBright(a);
            for (int i = 0; i < sources.length; i++) {
                boolean sel = sources[i] == activeSource[0];
                TextView tv = tabViews[i];
                tv.setSelected(sel);
                tv.setTextColor(sel ? onAcc : (i == 0 && !hasKey ? quiet : ink));

                GradientDrawable norm = new GradientDrawable();
                norm.setColor(sel ? accent : cardBg);
                norm.setCornerRadius(PUi.dp(a, 6));
                norm.setStroke(Math.max(1, PUi.dp(a, 1)), sel ? accent : hairline);

                GradientDrawable foc = new GradientDrawable();
                foc.setColor(sel ? accent : cardBg);
                foc.setCornerRadius(PUi.dp(a, 6));
                foc.setStroke(PUi.dp(a, 2.5f), sel ? bright : accent);

                StateListDrawable sld = new StateListDrawable();
                sld.addState(new int[]{android.R.attr.state_focused}, foc);
                sld.addState(new int[]{android.R.attr.state_pressed}, foc);
                sld.addState(new int[]{}, norm);
                tv.setBackground(sld);
            }
        };

        for (int i = 0; i < sources.length; i++) {
            final Source src = sources[i];
            TextView tv = new TextView(a);
            tv.setText(src.label);
            tv.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
            tv.setTextSize(12.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setPadding(PUi.dp(a, 8), PUi.dp(a, 9), PUi.dp(a, 8), PUi.dp(a, 9));
            tv.setFocusable(true);
            tv.setClickable(true);
            tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(a); });
            tv.setOnClickListener(v -> {
                OnyxSounds.playClick(a);
                if (activeSource[0] == src) return;
                activeSource[0] = src;
                styleTabs.run();
                loadSourceRef[0].run();
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) tlp.setMarginStart(PUi.dp(a, 6));
            sourceBar.addView(tv, tlp);
            tabViews[i] = tv;
        }
        styleTabs.run();
        root.addView(sourceBar, PUi.fill());
        PUi.add(root, status, 10);
        root.addView(spin, spLp);
        LinearLayout.LayoutParams llp = PUi.fill();
        llp.topMargin = PUi.dp(a, 8);
        root.addView(locked, llp);
        root.addView(galleryScroll, glp);

        loadSourceRef[0] = () -> {
            final int gen = ++loadGen[0];
            final Source src = activeSource[0];
            grid.removeAllViews();
            galleryScroll.scrollTo(0, 0);
            galleryScroll.setVisibility(View.GONE);
            locked.setVisibility(View.GONE);

            if (src == Source.SGDB && !hasKey) {
                spin.setVisibility(View.GONE);
                status.setText("SteamGridDB requires a free API key. LaunchBox DB and Steam & Web work without a key.");
                locked.setVisibility(View.VISIBLE);
                return;
            }

            spin.setVisibility(View.VISIBLE);
            status.setText("Searching " + src.label + " for \"" + gameName + "\"\u2026");

            IO.execute(() -> {
                List<LaunchArt.SgdbItem> items;
                if (src == Source.SGDB) {
                    items = LaunchArt.searchSteamGridDbGallery(gameName, kind.sgdbKind, apiKey);
                } else if (src == Source.LAUNCHBOX) {
                    items = LaunchArt.searchLaunchBoxGallery(gameName, kind.sgdbKind, isSwitch2);
                } else {
                    items = LaunchArt.searchSteamWebGallery(gameName, kind.sgdbKind);
                }
                UI.post(() -> {
                    AlertDialog d = dlgRef[0];
                    if (closed[0] || gen != loadGen[0] || d == null || !d.isShowing()) return;
                    spin.setVisibility(View.GONE);
                    if (items.isEmpty()) {
                        String alt = src == Source.SGDB ? "LaunchBox DB or Steam & Web"
                                : src == Source.LAUNCHBOX ? "Steam & Web" + (hasKey ? " or SteamGridDB" : "")
                                : "LaunchBox DB" + (hasKey ? " or SteamGridDB" : "");
                        status.setText("No " + src.label + " " + kind.title.toLowerCase(Locale.ROOT)
                                + " found for \"" + gameName + "\". Try " + alt + " above, or pick a device photo.");
                        return;
                    }
                    status.setText(src.label + " · " + items.size() + " found (press A to apply, D-pad to browse):");
                    galleryScroll.setVisibility(View.VISIBLE);
                    int availW = Math.max(PUi.dp(a, 320), root.getWidth() - PUi.dp(a, 36));
                    int gap = PUi.dp(a, 8);
                    int cellW = Math.max(PUi.dp(a, 100), (availW - gap * (kind.cols - 1)) / kind.cols);
                    int cellH = Math.max(PUi.dp(a, 72), Math.round(cellW / kind.aspect));

                    for (int i = 0; i < items.size(); i++) {
                        final LaunchArt.SgdbItem item = items.get(i);
                        FrameLayout cell = new FrameLayout(a);
                        cell.setFocusable(true);
                        cell.setFocusableInTouchMode(false);
                        cell.setClickable(true);
                        int cellBg = kind == Kind.LOGO ? (dark ? 0xFF1A1D22 : 0xFF282C34) : cardBg;

                        GradientDrawable normBg = new GradientDrawable();
                        normBg.setColor(cellBg);
                        normBg.setCornerRadius(PUi.dp(a, 6));
                        normBg.setStroke(Math.max(1, PUi.dp(a, 1)), hairline);

                        GradientDrawable focBg = new GradientDrawable();
                        focBg.setColor(cellBg);
                        focBg.setCornerRadius(PUi.dp(a, 6));
                        focBg.setStroke(PUi.dp(a, 3), accent);

                        StateListDrawable bgState = new StateListDrawable();
                        bgState.addState(new int[]{android.R.attr.state_focused}, focBg);
                        bgState.addState(new int[]{android.R.attr.state_pressed}, focBg);
                        bgState.addState(new int[]{}, normBg);
                        cell.setBackground(bgState);
                        int pad = PUi.dp(a, 3);
                        cell.setPadding(pad, pad, pad, pad);

                        ImageView iv = new ImageView(a);
                        iv.setScaleType(kind == Kind.LOGO ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                        if (kind == Kind.LOGO) {
                            int lp = PUi.dp(a, 8);
                            iv.setPadding(lp, lp, lp, lp);
                        }
                        cell.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                        cell.setOnFocusChangeListener((v, has) -> {
                            if (has) OnyxSounds.playNav(a);
                        });
                        cell.setOnClickListener(v -> {
                            OnyxSounds.playClick(a);
                            status.setText("Downloading & applying full-res " + kind.title.toLowerCase(Locale.ROOT) + "\u2026");
                            spin.setVisibility(View.VISIBLE);
                            cell.setEnabled(false);
                            IO.execute(() -> {
                                boolean ok = applyFromUrl(a, titleId, kind, item.fullUrl);
                                UI.post(() -> {
                                    if (ok) {
                                        if (d.isShowing()) d.dismiss();
                                        Toast.makeText(a, kind.title + " updated", Toast.LENGTH_SHORT).show();
                                        if (onApplied != null) onApplied.run();
                                    } else if (d.isShowing()) {
                                        spin.setVisibility(View.GONE);
                                        cell.setEnabled(true);
                                        status.setText("Failed to download image. Try another option.");
                                    }
                                });
                            });
                        });

                        GridLayout.LayoutParams cp = new GridLayout.LayoutParams();
                        cp.width = cellW;
                        cp.height = cellH;
                        cp.setMargins(i % kind.cols == 0 ? 0 : gap, 0, 0, gap);
                        grid.addView(cell, cp);

                        // Async load thumbnail
                        final String thumb = item.thumbUrl;
                        IO.execute(() -> {
                            byte[] raw = LaunchArt.downloadPublic(thumb);
                            if (raw == null || closed[0] || gen != loadGen[0]) return;
                            BitmapFactory.Options o = new BitmapFactory.Options();
                            o.inJustDecodeBounds = true;
                            BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                            int s = 1;
                            while (s < 8 && (o.outWidth / (s * 2) >= cellW || o.outHeight / (s * 2) >= cellH)) s *= 2;
                            o.inJustDecodeBounds = false;
                            o.inSampleSize = s;
                            Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                            if (bm != null) {
                                UI.post(() -> {
                                    if (!closed[0] && gen == loadGen[0]) iv.setImageBitmap(bm);
                                    else bm.recycle();
                                });
                            }
                        });
                    }
                    if (grid.getChildCount() > 0 && !sourceBar.hasFocus()) {
                        grid.getChildAt(0).post(() -> grid.getChildAt(0).requestFocus());
                    }
                });
            });
        };

        AlertDialog d = new Sheet(a)
                .setTitle(kind.title + " · " + gameName)
                .setView(root)
                .setNegativeButton("Close", null)
                .create();
        d.setOnDismissListener(x -> closed[0] = true);
        dlgRef[0] = d;
        d.show();
        OnyxTheme.styleDialog(d);
        tabViews[hasKey ? 0 : 1].post(() -> tabViews[hasKey ? 0 : 1].requestFocus());
        loadSourceRef[0].run();
    }

    private static boolean applyFromUrl(Activity a, String titleId, Kind kind, String url) {
        try {
            byte[] raw = LaunchArt.downloadPublic(url);
            if (raw == null || raw.length < 256) return false;
            if (kind == Kind.COVER) {
                GamePictures.applyCoverBytes(a, titleId, raw);
                CatalogArt.clearCache();
                BottomShowcaseView.clearMemoryCaches();
                return true;
            } else if (kind == Kind.HERO) {
                GamePictures.applyBannerBytes(a, titleId, raw);
                BottomShowcaseView.clearMemoryCaches();
                return true;
            } else {
                boolean ok = GamePictures.applyLogoBytes(a, titleId, raw);
                if (ok) BottomShowcaseView.clearMemoryCaches();
                return ok;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static TextView actionChip(Activity a, String label, int bgCol, boolean dark, boolean primary, Runnable onClick) {
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTypeface(android.graphics.Typeface.create(OnyxTheme.switchFont(a), android.graphics.Typeface.BOLD));
        tv.setTextSize(13.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextColor(primary ? OnyxTheme.onAccent(a) : (dark ? 0xFFF7F7F7 : 0xFF222222));
        tv.setPadding(PUi.dp(a, 14), PUi.dp(a, 11), PUi.dp(a, 14), PUi.dp(a, 11));
        tv.setFocusable(true);
        tv.setClickable(true);

        int accent = OnyxTheme.focusBase(a);
        int bright = OnyxTheme.focusBright(a);
        GradientDrawable norm = new GradientDrawable();
        norm.setColor(bgCol);
        norm.setCornerRadius(PUi.dp(a, 6));
        norm.setStroke(Math.max(1, PUi.dp(a, 1)), primary ? accent : (dark ? 0xFF555555 : 0xFFCCCCCC));

        GradientDrawable foc = new GradientDrawable();
        foc.setColor(bgCol);
        foc.setCornerRadius(PUi.dp(a, 6));
        foc.setStroke(PUi.dp(a, 2.5f), primary ? bright : accent);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, foc);
        sld.addState(new int[]{android.R.attr.state_pressed}, foc);
        sld.addState(new int[]{}, norm);
        tv.setBackground(sld);
        tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(a); });
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }
}

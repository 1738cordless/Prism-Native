package dev.onyx.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.nxnative.android.R;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure Nintendo Switch OS "Supported Software" catalog sub-screen (opened from the eShop icon on Switch Home
 * or the bottom catalog button in All Software).
 * - Fixed opaque Switch top bar (eShop bag icon + "Supported Software" + library count + Find + hairline)
 * - Bundled cover art thumbnails for all supported titles (even before installation)
 * - Flush bottom Switch footer cleanly aligned with the bottom edge.
 */
public final class QlaunchSupported {
    private QlaunchSupported() {}

    public static final int TAB_ALL = 0, TAB_OWNED = 1, TAB_MISSING = 2, TAB_DUAL = 3, TAB_SWITCH1 = 4, TAB_SWITCH2 = 5;

    /**
     * Tracks which filter tab was just activated so rebuilding the catalog view after clicking a tab
     * keeps controller focus (and the cyan Switch outline) locked on that exact tab button instead of
     * dropping focus or jumping to Find. Reset to -1 whenever the catalog is opened fresh.
     */
    private static int pendingTabFocus = -1;

    /** Resets tab focus preservation so opening Supported Software fresh always focuses the first game card. */
    public static void resetTabFocus() {
        pendingTabFocus = -1;
    }

    /** Releases decoded catalog cover bitmaps so the background launcher leaves more RAM for running games on 8 GB handhelds. */
    public static void clearCache() {
        CatalogArt.clearCache();
    }

    private static Bitmap cachedCatalogArt(String titleId) {
        return CatalogArt.peekCover(titleId);
    }

    /** Synchronously loads a cached catalog cover icon for building/history cards when no NUP icon is loaded yet. */
    public static Bitmap loadCatalogArtSync(Context c, String titleId) {
        return CatalogArt.loadCoverSync(c, titleId);
    }

    private static void loadCatalogArtAsync(Context c, String titleId, ImageView target, View fallback, boolean owned) {
        if (titleId == null || titleId.isEmpty()) return;
        final String id = titleId.toUpperCase(Locale.ROOT);
        target.setTag(id);
        CatalogArt.loadCoverAsync(c, id, ready -> {
            if (ready == null || !id.equals(target.getTag()) || !target.isAttachedToWindow()) return;
            target.setImageBitmap(ready);
            target.setVisibility(View.VISIBLE);
            target.setAlpha(0f);
            target.animate().alpha(owned ? 1f : 0.88f).setDuration(110).start();
            if (fallback != null) fallback.setVisibility(View.GONE);
        });
    }

    public static final class Entry {
        public final String titleId, name, version;
        public final boolean owned, ready, building, companion;
        public final Bitmap icon;
        public final Runnable onTap, onOptions;

        public Entry(String titleId, String name, String version, boolean owned, boolean ready,
                     boolean building, boolean companion, Bitmap icon, Runnable onTap, Runnable onOptions) {
            this.titleId = titleId;
            this.name = name;
            this.version = version == null ? "" : version;
            this.owned = owned;
            this.ready = ready;
            this.building = building;
            this.companion = companion;
            this.icon = icon;
            this.onTap = onTap;
            this.onOptions = onOptions;
        }
    }

    public static final class Callbacks {
        public final Runnable onBack;
        public final Runnable onFind;
        public final java.util.function.IntConsumer onTabChange;
        public final int activeTab;
        public final String findQuery;

        public Callbacks(Runnable onBack, Runnable onFind, java.util.function.IntConsumer onTabChange,
                         int activeTab, String findQuery) {
            this.onBack = onBack;
            this.onFind = onFind;
            this.onTabChange = onTabChange;
            this.activeTab = activeTab;
            this.findQuery = findQuery == null ? "" : findQuery;
        }
    }

    public static View build(Activity a, List<Entry> allEntries, Callbacks cb) {
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        Typeface swFont = OnyxTheme.switchFont(a);
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp > hDp;
        int cardBg = pal.dark ? 0xFF383A40 : 0xFFFFFFFF;
        int cardRim = pal.dark ? 0xFF4A4D55 : 0xFFD8DBE0;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setClipChildren(true);
        root.setClipToPadding(true);

        OnyxTheme.applyWindow(a);

        int ownedCount = 0, dualCount = 0, s2Count = 0;
        for (Entry e : allEntries) {
            if (e.owned) ownedCount++;
            if (e.companion) dualCount++;
            if (DualScreenBadge.isSwitch2(e.titleId)) s2Count++;
        }
        int s1Count = allEntries.size() - s2Count;
        int missingCount = allEntries.size() - ownedCount;

        // ---- 1. FIXED FULL-BLEED OPAQUE SWITCH TOP BAR ----
        LinearLayout topWrap = new LinearLayout(a);
        topWrap.setOrientation(LinearLayout.VERTICAL);
        topWrap.setBackgroundColor(pal.bg);
        topWrap.setElevation(PUi.dp(a, 2));

        LinearLayout header = PUi.row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(PUi.dp(a, 8), PUi.dp(a, 2), PUi.dp(a, 8), PUi.dp(a, 10));

        ImageView bagIcon = new ImageView(a);
        bagIcon.setImageResource(R.drawable.ic_sw_eshop);
        bagIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams bdlp = new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 28));
        bdlp.setMarginEnd(PUi.dp(a, 12));
        header.addView(bagIcon, bdlp);

        TextView heading = new TextView(a);
        heading.setText("Supported Software");
        heading.setTextSize(landscape ? 22 : 19);
        heading.setTextColor(pal.fg);
        heading.setTypeface(swFont);
        heading.setSingleLine(true);
        header.addView(heading, PUi.weight());

        TextView countChip = new TextView(a);
        countChip.setText(ownedCount + " / " + allEntries.size() + " in library");
        countChip.setTextSize(12);
        countChip.setTextColor(pal.cyan);
        countChip.setTypeface(swFont);
        countChip.setPadding(PUi.dp(a, 10), PUi.dp(a, 5), PUi.dp(a, 10), PUi.dp(a, 5));
        countChip.setBackground(PUi.round((pal.cyan & 0x00FFFFFF) | 0x22000000, PUi.dp(a, 999),
                (pal.cyan & 0x00FFFFFF) | 0x66000000, PUi.dp(a, 1)));
        header.addView(countChip, PUi.wrap());

        final List<QlaunchHome.PulsingFrameDrawable> frames = new ArrayList<>();
        final java.util.concurrent.atomic.AtomicBoolean suppressFocusFx = new java.util.concurrent.atomic.AtomicBoolean(true);

        View findBtn = focusPill(a, cb.findQuery.isEmpty() ? "Find" : "Find: " + cb.findQuery, !cb.findQuery.isEmpty(), pal, swFont, frames, null, suppressFocusFx);
        findBtn.setId(View.generateViewId());
        findBtn.setOnClickListener(v -> {
            pendingTabFocus = -1;
            Haptics.play(v, Haptics.Word.CLICK);
            if (cb.onFind != null) cb.onFind.run();
        });
        LinearLayout.LayoutParams flp = PUi.wrap();
        flp.setMarginStart(PUi.dp(a, 6));
        header.addView(findBtn, flp);
        topWrap.addView(header, PUi.fill());

        View topHairline = new View(a);
        topHairline.setBackgroundColor(pal.footerRule);
        topWrap.addView(topHairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, Math.round(a.getResources().getDisplayMetrics().density * 0.85f))));
        root.addView(topWrap, PUi.fill());

        // ---- 2. SCROLLABLE CATALOG CONTENT ----
        ScrollView scroll = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, android.graphics.Rect rectangle, boolean immediate) {
                if (!isInTouchMode()) return false;
                return super.requestChildRectangleOnScreen(child, rectangle, immediate);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        final SwitchMotion.SmoothScroller supportedScroller = new SwitchMotion.SmoothScroller(scroll);

        java.util.function.Consumer<View> smoothTrack = target -> {
            if (target == null || !target.isAttachedToWindow() || scroll.getHeight() <= 0 || scroll.getChildCount() == 0) return;
            int vh = scroll.getHeight();
            int maxY = Math.max(0, scroll.getChildAt(0).getHeight() - vh);
            if (maxY <= 0) return;
            int[] tLoc = new int[2], sLoc = new int[2];
            target.getLocationInWindow(tLoc);
            scroll.getLocationInWindow(sLoc);
            int visTop = tLoc[1] - sLoc[1];
            int visBot = visTop + target.getHeight();
            int margin = Math.max(PUi.dp(a, 52), Math.min(Math.round(vh * 0.24f), PUi.dp(a, 120)));
            int delta = 0;
            if (visTop < margin) delta = visTop - margin;
            else if (visBot > vh - margin) delta = visBot - (vh - margin);
            if (delta == 0) return;
            int curY = scroll.getScrollY();
            int wantY = Math.max(0, Math.min(maxY, curY + delta));
            if (Math.abs(wantY - curY) < 2) return;
            supportedScroller.glideTo(wantY);
        };

        LinearLayout listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(PUi.dp(a, 4), PUi.dp(a, 10), PUi.dp(a, 4), PUi.dp(a, 12));

        // Filter pills
        LinearLayout barRow = PUi.row(a);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        barRow.setPadding(PUi.dp(a, 4), 0, PUi.dp(a, 4), PUi.dp(a, 10));

        HorizontalScrollView tabScroll = new HorizontalScrollView(a);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setClipToPadding(false);
        tabScroll.setClipChildren(false);
        LinearLayout tabs = PUi.row(a);
        tabs.setClipChildren(false);
        tabs.setClipToPadding(false);
        int[] tabIds = {TAB_ALL, TAB_SWITCH1, TAB_SWITCH2, TAB_OWNED, TAB_MISSING, TAB_DUAL};
        String[] labels = {
                "All (" + allEntries.size() + ")",
                "Switch (" + s1Count + ")",
                "Switch 2 (" + s2Count + ")",
                "In Library (" + ownedCount + ")",
                "Not Added (" + missingCount + ")",
                "Dual Screen (" + dualCount + ")"
        };
        java.util.function.Consumer<View> scrollTabVisible = target -> {
            if (target == null || !target.isAttachedToWindow() || tabScroll.getWidth() <= 0) return;
            int pad = PUi.dp(a, 18);
            int curX = tabScroll.getScrollX();
            int vw = tabScroll.getWidth();
            int left = target.getLeft();
            int right = target.getRight();
            if (left - pad < curX) tabScroll.smoothScrollTo(Math.max(0, left - pad), 0);
            else if (right + pad > curX + vw) tabScroll.smoothScrollTo(Math.max(0, right + pad - vw), 0);
        };
        final List<View> tabViews = new ArrayList<>();
        View activeTabRef = null;
        for (int t = 0; t < labels.length; t++) {
            final int id = tabIds[t];
            View p = focusPill(a, labels[t], cb.activeTab == id, pal, swFont, frames, scrollTabVisible, suppressFocusFx);
            p.setId(View.generateViewId());
            p.setOnClickListener(v -> {
                pendingTabFocus = id;
                Haptics.play(v, Haptics.Word.CLICK);
                OnyxSounds.playClick(a);
                if (cb.onTabChange != null) cb.onTabChange.accept(id);
            });
            LinearLayout.LayoutParams lp = PUi.wrap();
            if (t > 0) lp.setMarginStart(PUi.dp(a, 2));
            tabs.addView(p, lp);
            tabViews.add(p);
            if (cb.activeTab == id) activeTabRef = p;
        }
        final View activeTabView = activeTabRef != null ? activeTabRef : (tabViews.isEmpty() ? null : tabViews.get(0));
        tabScroll.addView(tabs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        barRow.addView(tabScroll, PUi.weight());
        listBox.addView(barRow, PUi.fill());

        // Filter entries
        String q = cb.findQuery.toLowerCase(Locale.ROOT);
        List<Entry> shown = new ArrayList<>();
        for (Entry e : allEntries) {
            if (cb.activeTab == TAB_OWNED && !e.owned) continue;
            if (cb.activeTab == TAB_MISSING && e.owned) continue;
            if (cb.activeTab == TAB_DUAL && !e.companion) continue;
            if (cb.activeTab == TAB_SWITCH1 && DualScreenBadge.isSwitch2(e.titleId)) continue;
            if (cb.activeTab == TAB_SWITCH2 && !DualScreenBadge.isSwitch2(e.titleId)) continue;
            if (!q.isEmpty() && !e.name.toLowerCase(Locale.ROOT).contains(q)
                    && !e.titleId.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(e);
        }

        int cols = wDp >= 860 ? 3 : wDp >= 560 ? 2 : 1;
        int gapPx = PUi.dp(a, 8);
        View firstCardRef = null;
        final List<View> topRowCards = new ArrayList<>();

        for (int i = 0; i < shown.size(); i += cols) {
            LinearLayout row = PUi.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int k = 0; k < cols; k++) {
                View cell;
                if (i + k < shown.size()) {
                    cell = entryCard(a, shown.get(i + k), pal, swFont, cardBg, cardRim, frames, smoothTrack, suppressFocusFx);
                    if (i == 0) {
                        cell.setId(View.generateViewId());
                        if (firstCardRef == null) firstCardRef = cell;
                        topRowCards.add(cell);
                    }
                } else {
                    cell = new View(a);
                    cell.setFocusable(false);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (k > 0) lp.setMarginStart(gapPx);
                row.addView(cell, lp);
            }
            PUi.add(listBox, row, i == 0 ? 0 : 8);
        }
        final View firstCard = firstCardRef;

        // Wire clean deterministic directional navigation between Find, Filter tabs, and the game grid
        if (activeTabView != null) {
            findBtn.setNextFocusDownId(activeTabView.getId());
        } else if (firstCard != null) {
            findBtn.setNextFocusDownId(firstCard.getId());
        }
        for (int t = 0; t < tabViews.size(); t++) {
            View tv = tabViews.get(t);
            tv.setNextFocusUpId(findBtn.getId());
            if (firstCard != null) tv.setNextFocusDownId(firstCard.getId());
            if (t > 0) tv.setNextFocusLeftId(tabViews.get(t - 1).getId());
            if (t + 1 < tabViews.size()) tv.setNextFocusRightId(tabViews.get(t + 1).getId());
        }
        if (activeTabView != null) {
            for (View topCard : topRowCards) {
                topCard.setNextFocusUpId(activeTabView.getId());
            }
        }

        if (shown.isEmpty()) {
            TextView empty = new TextView(a);
            empty.setText(q.isEmpty() ? "No titles in this tab." : "No supported games match \"" + cb.findQuery + "\".");
            empty.setTextSize(14);
            empty.setTextColor(pal.fg2);
            empty.setTypeface(swFont);
            empty.setPadding(PUi.dp(a, 6), PUi.dp(a, 24), PUi.dp(a, 6), PUi.dp(a, 24));
            listBox.addView(empty, PUi.fill());
        }

        scroll.addView(listBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 3. FLUSH PINNED BOTTOM SWITCH FOOTER (anchored flush to bottom edge, aligned 1:1 with top bar) ----
        LinearLayout footerWrap = new LinearLayout(a);
        footerWrap.setOrientation(LinearLayout.VERTICAL);
        footerWrap.setBackgroundColor(pal.bg);
        footerWrap.setElevation(PUi.dp(a, 4));

        View footHairline = new View(a);
        footHairline.setBackgroundColor(pal.footerRule);
        footerWrap.addView(footHairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, Math.round(a.getResources().getDisplayMetrics().density * 0.85f))));

        LinearLayout footRow = PUi.row(a);
        footRow.setGravity(Gravity.CENTER_VERTICAL);
        footRow.setPadding(PUi.dp(a, 8), PUi.dp(a, 9), PUi.dp(a, 8), PUi.dp(a, 9));

        String leftCount = shown.size() + " supported " + (shown.size() == 1 ? "title" : "titles");
        TextView leftTv = new TextView(a);
        leftTv.setText(leftCount);
        leftTv.setTextSize(14);
        leftTv.setTextColor(pal.fg2);
        leftTv.setTypeface(swFont);
        leftTv.setSingleLine(true);
        leftTv.setIncludeFontPadding(false);
        footRow.addView(leftTv, PUi.wrap());

        footRow.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));

        Runnable backWithSound = () -> {
            OnyxSounds.playBack(a);
            QlaunchHome.requestEntranceFade("supported");
            if (cb.onBack != null) cb.onBack.run();
        };
        LinearLayout backChip = PUi.row(a);
        backChip.setGravity(Gravity.CENTER_VERTICAL);
        backChip.setClickable(true);
        backChip.setPadding(PUi.dp(a, 4), PUi.dp(a, 2), PUi.dp(a, 2), PUi.dp(a, 2));
        backChip.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.CLICK); backWithSound.run(); });

        TextView bCap = new TextView(a);
        bCap.setText("B");
        bCap.setTextSize(11);
        bCap.setTextColor(pal.bg);
        bCap.setTypeface(Typeface.create(Typeface.SANS_SERIF, 700, false));
        bCap.setGravity(Gravity.CENTER);
        bCap.setIncludeFontPadding(false);
        android.graphics.drawable.GradientDrawable bCircle = new android.graphics.drawable.GradientDrawable();
        bCircle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bCircle.setColor(pal.fg);
        bCap.setBackground(bCircle);
        int bSz = PUi.dp(a, 21);
        backChip.addView(bCap, new LinearLayout.LayoutParams(bSz, bSz));

        TextView bLabel = new TextView(a);
        bLabel.setText("Back");
        bLabel.setTextSize(15);
        bLabel.setTextColor(pal.fg);
        bLabel.setTypeface(swFont);
        bLabel.setSingleLine(true);
        bLabel.setIncludeFontPadding(false);
        LinearLayout.LayoutParams blp = PUi.wrap();
        blp.setMarginStart(PUi.dp(a, 7));
        backChip.addView(bLabel, blp);
        footRow.addView(backChip, PUi.wrap());

        footerWrap.addView(footRow, PUi.fill());
        root.addView(footerWrap, PUi.fill());

        // Apply exact matched left/right/top/bottom insets synchronously AND on every WindowInsets change
        final int baseH = PUi.dp(a, landscape ? 28 : 16);
        final int baseTop = PUi.dp(a, landscape ? 14 : 18);
        Runnable applyDefaultInsets = () -> {
            topWrap.setPadding(baseH, baseTop, baseH, 0);
            scroll.setPadding(baseH, 0, baseH, 0);
            footerWrap.setPadding(baseH, 0, baseH, 0);
        };
        applyDefaultInsets.run();

        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int cornerPad = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 10));
            int hEdge = Math.max(baseH, cornerPad);
            int padL = cut.left + hEdge;
            int padR = cut.right + hEdge;
            int padT = Math.max(cut.top + PUi.dp(a, 6), baseTop);
            int padB = cut.bottom;
            topWrap.setPadding(padL, padT, padR, 0);
            scroll.setPadding(padL, 0, padR, 0);
            footerWrap.setPadding(padL, 0, padR, padB);
            return in;
        });

        final boolean restoreTab = (pendingTabFocus == cb.activeTab && activeTabView != null);
        if (restoreTab) pendingTabFocus = -1;
        final View initialFocusTarget = restoreTab ? activeTabView : (firstCard != null ? firstCard : activeTabView);

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.requestApplyInsets();
                Runnable applyInitialFocus = () -> {
                    if (!v.isAttachedToWindow() || initialFocusTarget == null) return;
                    if (restoreTab && activeTabView != null) {
                        int x = Math.max(0, activeTabView.getLeft() - PUi.dp(a, 18));
                        tabScroll.scrollTo(x, 0);
                    }
                    SwitchFocus.focusNow(initialFocusTarget);
                    suppressFocusFx.set(false);
                };
                v.post(applyInitialFocus);
                v.postDelayed(() -> {
                    if (!v.isAttachedToWindow() || initialFocusTarget == null) return;
                    View cur = a.getCurrentFocus();
                    if (cur == null || !cur.isShown() || !cur.isAttachedToWindow()) {
                        SwitchFocus.focusNow(initialFocusTarget);
                    }
                    suppressFocusFx.set(false);
                }, 70);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                supportedScroller.cancel();
                for (QlaunchHome.PulsingFrameDrawable f : frames) f.stop();
            }
        });
        return root;
    }

    private static View entryCard(Activity a, Entry e, QlaunchHome.Palette pal, Typeface swFont,
                                  int cardBg, int cardRim, List<QlaunchHome.PulsingFrameDrawable> frames,
                                  java.util.function.Consumer<View> onFocusTrack,
                                  java.util.concurrent.atomic.AtomicBoolean suppressFocusFx) {
        int ringPad = PUi.dp(a, 4);
        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(ringPad, ringPad, ringPad, ringPad);
        wrap.setTag(QlaunchHome.OWN_FOCUS_TAG);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setDefaultFocusHighlightEnabled(false);
        wrap.setContentDescription(e.name);

        QlaunchHome.PulsingFrameDrawable border = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        frames.add(border);
        wrap.setForeground(border);

        LinearLayout card = PUi.row(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(PUi.round(cardBg, PUi.dp(a, 6), cardRim, PUi.dp(a, 1)));
        int p10 = PUi.dp(a, 10);
        card.setPadding(p10, p10, p10, p10);

        int artPx = PUi.dp(a, 48);
        FrameLayout art = new FrameLayout(a);
        art.setBackgroundColor(pal.dark ? 0xFF4A4E58 : 0xFFCBD2DC);
        final float r2 = PUi.dp(a, 4);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r2); }
        });
        art.setClipToOutline(true);

        Bitmap coverArt = e.icon != null ? e.icon : cachedCatalogArt(e.titleId);
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (coverArt != null) {
            iv.setImageBitmap(coverArt);
            if (!e.owned) iv.setAlpha(0.88f);
            art.addView(iv, new FrameLayout.LayoutParams(artPx, artPx));
        } else {
            TextView tv = new TextView(a);
            tv.setText(e.name.isEmpty() ? "?" : e.name.substring(0, 1).toUpperCase());
            tv.setTextSize(17);
            tv.setTextColor(0xFFFFFFFF);
            tv.setTypeface(swFont);
            tv.setGravity(Gravity.CENTER);
            if (!e.owned) tv.setAlpha(0.55f);
            art.addView(tv, new FrameLayout.LayoutParams(artPx, artPx));
            iv.setVisibility(View.GONE);
            art.addView(iv, new FrameLayout.LayoutParams(artPx, artPx));
            loadCatalogArtAsync(a, e.titleId, iv, tv, e.owned);
        }
        card.addView(art, new LinearLayout.LayoutParams(artPx, artPx));

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(PUi.dp(a, 12), 0, PUi.dp(a, 4), 0);

        TextView name = new TextView(a);
        name.setText(e.name);
        name.setTextSize(14);
        name.setTextColor(e.owned ? pal.fg : pal.fg2);
        name.setTypeface(swFont);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(name);

        LinearLayout meta = PUi.row(a);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        String stLabel;
        int stCol;
        if (e.building) { stLabel = "Building…"; stCol = pal.cyan; }
        else if (e.ready) { stLabel = "✓ Ready"; stCol = pal.dark ? 0xFF34D399 : 0xFF047857; }
        else if (e.owned) { stLabel = "Build needed"; stCol = pal.dark ? 0xFFFFB74D : 0xFFB45309; }
        else { stLabel = "Not added"; stCol = pal.fg2; }

        TextView badge = new TextView(a);
        badge.setText(stLabel);
        badge.setTextSize(11);
        badge.setTextColor(stCol);
        badge.setTypeface(swFont);
        badge.setSingleLine(true);
        meta.addView(badge, PUi.wrap());

        if (!e.version.isEmpty()) {
            TextView ver = new TextView(a);
            ver.setText("·  " + e.version);
            ver.setTextSize(11);
            ver.setTextColor(pal.fg2);
            ver.setTypeface(swFont);
            ver.setSingleLine(true);
            LinearLayout.LayoutParams vp = PUi.wrap();
            vp.setMarginStart(PUi.dp(a, 6));
            meta.addView(ver, vp);
        }
        PUi.add(info, meta, 3);
        boolean isS2 = DualScreenBadge.isSwitch2(e.titleId);
        if (isS2 || e.companion) {
            LinearLayout badges = PUi.row(a);
            badges.setGravity(Gravity.CENTER_VERTICAL);
            if (isS2) {
                TextView s2 = DualScreenBadge.s2Pill(a, swFont, 0.86f);
                badges.addView(s2, PUi.wrap());
            }
            if (e.companion) {
                LinearLayout ds = DualScreenBadge.compact(a, pal.cyan, pal.dark, swFont);
                LinearLayout.LayoutParams dlp = PUi.wrap();
                if (isS2) dlp.setMarginStart(PUi.dp(a, 6));
                badges.addView(ds, dlp);
            }
            PUi.add(info, badges, 4, PUi.wrap());
        }
        card.addView(info, PUi.weight());
        wrap.addView(card, PUi.fill());

        wrap.setOnFocusChangeListener((v, f) -> {
            border.setActive(f);
            if (f) {
                if (!suppressFocusFx.get()) {
                    Haptics.play(v, Haptics.Word.TICK);
                    OnyxSounds.playNav(a);
                }
                String action = e.building ? "Progress" : e.ready ? "Start" : e.owned ? "Build" : "";
                String tag = e.building ? "Building\u2026" : e.ready ? "Ready" : e.owned ? "Build needed" : "Supported title";
                dev.peanuts.ui.BottomScreen.hoverGame(a, e.titleId, e.name, e.icon,
                        action, tag, e.ready, e.building, 0, true, e.onTap, e.onOptions);
                if (onFocusTrack != null) onFocusTrack.accept(v);
            }
        });
        wrap.setOnClickListener(v -> {
            Haptics.play(v, e.ready ? Haptics.Word.HEAVY : Haptics.Word.CLICK);
            if (e.onTap != null) e.onTap.run();
        });
        wrap.setOnLongClickListener(v -> {
            if (e.onOptions != null) { e.onOptions.run(); return true; }
            return false;
        });
        return wrap;
    }

    /**
     * Pill button wrapped in a pulsing cyan Switch focus frame so Find and Filter tabs show the exact
     * same unmistakable cyan outline as game cards when navigated with a controller.
     */
    private static View focusPill(Activity a, String text, boolean active, QlaunchHome.Palette pal, Typeface swFont,
                                  List<QlaunchHome.PulsingFrameDrawable> frames,
                                  java.util.function.Consumer<View> onFocusTrack,
                                  java.util.concurrent.atomic.AtomicBoolean suppressFocusFx) {
        int ringPad = PUi.dp(a, 4);
        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(ringPad, ringPad, ringPad, ringPad);
        wrap.setTag(QlaunchHome.OWN_FOCUS_TAG);
        wrap.setFocusable(true);
        wrap.setClickable(true);
        wrap.setSelected(active);
        wrap.setDefaultFocusHighlightEnabled(false);
        wrap.setContentDescription(text);

        QlaunchHome.PulsingFrameDrawable border = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        frames.add(border);
        wrap.setForeground(border);

        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(active ? pal.onCyan : pal.fg);
        tv.setTypeface(swFont);
        tv.setSingleLine(true);
        tv.setPadding(PUi.dp(a, 12), PUi.dp(a, 6), PUi.dp(a, 12), PUi.dp(a, 6));
        tv.setBackground(PUi.round(active ? pal.cyan : pal.circleFill, PUi.dp(a, 999),
                active ? pal.cyan : pal.circleRim, PUi.dp(a, 1)));
        wrap.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        wrap.setOnFocusChangeListener((v, f) -> {
            border.setActive(f);
            if (f) {
                if (!suppressFocusFx.get()) {
                    Haptics.play(v, Haptics.Word.TICK);
                    OnyxSounds.playDock(a);
                }
                dev.peanuts.ui.BottomScreen.hoverContext(a, "Supported Software",
                        "Filter or search the full Switch 1 and Switch 2 supported catalog.", "eshop");
                if (onFocusTrack != null) onFocusTrack.accept(v);
            }
        });
        return wrap;
    }
}

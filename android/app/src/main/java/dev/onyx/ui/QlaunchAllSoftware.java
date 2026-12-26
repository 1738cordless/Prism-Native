package dev.onyx.ui;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 1:1 Nintendo Switch "All Software" screen matching Horizon OS:
 * - Crisp opaque top bar: sharp 2x2 hollow outline grid + "All Software" on left, [L] Groups & [R] Sort/Filter keycaps on right, full hairline below
 * - Inset 6-column dense square grid scrolling cleanly under the hairline with subtle right-edge Switch scrollbar
 * - Right-aligned live sort/filter caption (e.g. "By Time Last Played") inside the top of the scroll
 * - Signature Switch white speech-bubble title callout with triangular pointer caret (▲ below Row 0, ▼ above Row 1+)
 * - Centered white "Supported Software Catalog" Switch button with orange eShop bag icon at the bottom of the grid
 * - [L] Groups and [R] Sort/Filter, including the app's build and catalog actions
 * - Flush bottom Switch footer: Pro Controller + LEDs on left, (+) Options · (B) Back · (A) Start on right.
 */
public final class QlaunchAllSoftware {
    private QlaunchAllSoftware() {}

    public static final int TAB_ALL = 0, TAB_READY = 1, TAB_BUILD = 2, TAB_UNSUPPORTED = 3, TAB_SWITCH2 = 4;

    private static String lastSelectedId = "";
    private static String lastViewKey = "";
    private static String activeCustomGroup = "";

    public static void clearCustomGroup() { activeCustomGroup = ""; }

    public static final class Callbacks {
        public final Runnable onBack;
        public final Runnable onFind;
        public final Runnable onClearFind;
        public final Runnable onSupportedCatalog;
        public final IntConsumer onTabChange;
        public final Consumer<String> onSetSort;
        public final Consumer<Boolean> onSetGrouped;
        public final int activeTab;
        public final String findQuery;
        public final String sortMode;
        public final String sortLabel;
        public final boolean sortGrouped;

        public Callbacks(Runnable onBack, Runnable onFind, Runnable onClearFind, Runnable onSupportedCatalog,
                         IntConsumer onTabChange, Consumer<String> onSetSort, Consumer<Boolean> onSetGrouped,
                         int activeTab, String findQuery, String sortMode, String sortLabel, boolean sortGrouped) {
            this.onBack = onBack;
            this.onFind = onFind;
            this.onClearFind = onClearFind;
            this.onSupportedCatalog = onSupportedCatalog;
            this.onTabChange = onTabChange;
            this.onSetSort = onSetSort;
            this.onSetGrouped = onSetGrouped;
            this.activeTab = activeTab;
            this.findQuery = findQuery == null ? "" : findQuery;
            this.sortMode = sortMode == null ? "last" : sortMode;
            this.sortLabel = sortLabel == null || sortLabel.isEmpty() ? "By Time Last Played" : sortLabel;
            this.sortGrouped = sortGrouped;
        }
    }

    public static View build(Activity a, List<QlaunchHome.Item> allItems, Callbacks cb, Map<String, ImageView> iconViewsOut) {
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        Typeface swFont = OnyxTheme.switchFont(a);
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp > hDp;
        int chromeInset = PUi.dp(a, landscape ? wDp * .0234f : 12);
        int headerInset = PUi.dp(a, landscape ? wDp * .053f : 14);
        int ruleColor = pal.dark ? 0xFF9D9D9D : 0xFF646464;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Content above the bottom Switch footer fades cleanly on enter/exit while the footer stays stationary (1:1 Switch OS)
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        OnyxTheme.applyWindow(a);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int cornerPad = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 10));
            int extra = Math.max(0, cornerPad - headerInset);
            v.setPadding(cut.left + extra, cut.top, cut.right + extra, cut.bottom);
            return in;
        });
        root.requestApplyInsets();

        // Filter items according to active custom group (if any) or built-in filter tab
        QlaunchGroups.Group customGroup = !activeCustomGroup.isEmpty() ? QlaunchGroups.find(a, activeCustomGroup) : null;
        if (!activeCustomGroup.isEmpty() && customGroup == null) activeCustomGroup = "";

        List<QlaunchHome.Item> sourceItems;
        if (customGroup != null) {
            java.util.Map<String, QlaunchHome.Item> byId = new java.util.HashMap<>();
            for (QlaunchHome.Item it : allItems) {
                if (it.titleId != null) byId.put(it.titleId.toUpperCase(java.util.Locale.ROOT), it);
            }
            sourceItems = new ArrayList<>();
            for (String tid : customGroup.titleIds) {
                QlaunchHome.Item hit = byId.get(tid.toUpperCase(java.util.Locale.ROOT));
                if (hit != null) sourceItems.add(hit);
            }
        } else {
            sourceItems = allItems;
        }

        List<QlaunchHome.Item> supportedList = new ArrayList<>();
        List<QlaunchHome.Item> unsupportedList = new ArrayList<>();
        int readyCount = 0, buildCount = 0, unsupCount = 0, s2Count = 0;
        for (QlaunchHome.Item it : allItems) {
            if (DualScreenBadge.isSwitch2(it.titleId)) s2Count++;
            if (it.ready) readyCount++;
            else if (it.supported || it.building) buildCount++;
            else unsupCount++;
        }
        for (QlaunchHome.Item it : sourceItems) {
            if (customGroup == null) {
                if (cb.activeTab == TAB_READY && !it.ready) continue;
                if (cb.activeTab == TAB_BUILD && (it.ready || (!it.supported && !it.building))) continue;
                if (cb.activeTab == TAB_UNSUPPORTED && (it.supported || it.building)) continue;
                if (cb.activeTab == TAB_SWITCH2 && !DualScreenBadge.isSwitch2(it.titleId)) continue;
            }
            if (customGroup != null || !cb.sortGrouped || it.supported || it.building) supportedList.add(it);
            else unsupportedList.add(it);
        }

        List<QlaunchHome.Item> flatShown = new ArrayList<>(supportedList.size() + unsupportedList.size());
        flatShown.addAll(supportedList);
        flatShown.addAll(unsupportedList);

        final int rCnt = readyCount, bCnt = buildCount, uCnt = unsupCount, sw2Cnt = s2Count;
        final List<QlaunchHome.PulsingFrameDrawable> frames = new ArrayList<>();
        final List<View> tileSlots = new ArrayList<>();
        final List<List<View>> tileRows = new ArrayList<>();
        final int[] selIdx = {0};
        final boolean[] catalogFocused = {false};
        final View[] catalogBtnRef = {null};
        final Runnable[] positionCalloutRef = {null};

        // Preserve the title across scans, sorting and searches if it remains visible.
        String viewKey = activeCustomGroup + "|" + cb.activeTab;
        if (!viewKey.equals(lastViewKey)) {
            lastViewKey = viewKey;
            lastSelectedId = "";
        } else if (!lastSelectedId.isEmpty()) {
            for (int i = 0; i < flatShown.size(); i++) {
                if (lastSelectedId.equals(flatShown.get(i).titleId)) {
                    selIdx[0] = i;
                    break;
                }
            }
        }

        Runnable restoreFocusAfterMenu = () -> {
            if (!root.isAttachedToWindow()) return;
            View target = catalogFocused[0] && catalogBtnRef[0] != null
                    ? catalogBtnRef[0]
                    : !tileSlots.isEmpty() ? tileSlots.get(Math.max(0, Math.min(tileSlots.size() - 1, selIdx[0]))) : null;
            if (target != null) {
                target.post(() -> {
                    if (root.isAttachedToWindow() && root.hasWindowFocus()) {
                        target.requestFocus();
                        if (positionCalloutRef[0] != null) positionCalloutRef[0].run();
                    }
                });
            }
        };

        final Runnable[] openGroupsMenuRef = {null};
        final Runnable[] openSortMenuRef = {null};

        openGroupsMenuRef[0] = () -> {
            OnyxSounds.playClick(a);
            QlaunchGroups.show(a, allItems, activeCustomGroup, groupName -> {
                activeCustomGroup = groupName == null ? "" : groupName;
                if (cb.onTabChange != null) cb.onTabChange.accept(TAB_ALL);
            }, () -> {
                if (openSortMenuRef[0] != null) openSortMenuRef[0].run();
            }, restoreFocusAfterMenu);
        };

        openSortMenuRef[0] = () -> {
            List<QlaunchMenu.Entry> entries = new ArrayList<>();
            entries.add(QlaunchMenu.Entry.section("Sort"));
            entries.add(QlaunchMenu.Entry.choice("By Time Last Played", "",
                    "last".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("last"); }));
            entries.add(QlaunchMenu.Entry.choice("By Play Time (Longest First)", "",
                    "time".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("time"); }));
            entries.add(QlaunchMenu.Entry.choice("By Play Time (Shortest First)", "",
                    "time_short".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("time_short"); }));
            entries.add(QlaunchMenu.Entry.choice("By Title", "",
                    "az".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("az"); }));
            entries.add(QlaunchMenu.Entry.choice("By Recently Added", "",
                    "added".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("added"); }));
            entries.add(QlaunchMenu.Entry.choice("By Dual-Screen Compatible", "",
                    "companion".equals(cb.sortMode), () -> { if (cb.onSetSort != null) cb.onSetSort.accept("companion"); }));

            entries.add(QlaunchMenu.Entry.section("Filter"));
            entries.add(QlaunchMenu.Entry.choice("All Software", "",
                    activeCustomGroup.isEmpty() && cb.activeTab == TAB_ALL,
                    () -> { activeCustomGroup = ""; if (cb.onTabChange != null) cb.onTabChange.accept(TAB_ALL); }));
            entries.add(QlaunchMenu.Entry.choice("Ready to Play (" + rCnt + ")", "",
                    activeCustomGroup.isEmpty() && cb.activeTab == TAB_READY,
                    () -> { activeCustomGroup = ""; if (cb.onTabChange != null) cb.onTabChange.accept(TAB_READY); }));
            entries.add(QlaunchMenu.Entry.choice("Build Needed (" + bCnt + ")", "",
                    activeCustomGroup.isEmpty() && cb.activeTab == TAB_BUILD,
                    () -> { activeCustomGroup = ""; if (cb.onTabChange != null) cb.onTabChange.accept(TAB_BUILD); }));
            entries.add(QlaunchMenu.Entry.choice("Switch 2 (" + sw2Cnt + ")", "",
                    activeCustomGroup.isEmpty() && cb.activeTab == TAB_SWITCH2,
                    () -> { activeCustomGroup = ""; if (cb.onTabChange != null) cb.onTabChange.accept(TAB_SWITCH2); }));
            entries.add(QlaunchMenu.Entry.choice("Not Supported Yet (" + uCnt + ")", "",
                    activeCustomGroup.isEmpty() && cb.activeTab == TAB_UNSUPPORTED,
                    () -> { activeCustomGroup = ""; if (cb.onTabChange != null) cb.onTabChange.accept(TAB_UNSUPPORTED); }));

            entries.add(QlaunchMenu.Entry.section("Search"));
            entries.add(QlaunchMenu.Entry.action(
                    cb.findQuery.isEmpty() ? "Find Software…" : "Search: \"" + cb.findQuery + "\"",
                    cb.findQuery.isEmpty() ? "Type a title using Switch keyboard" : "Change search text",
                    () -> { if (cb.onFind != null) cb.onFind.run(); }));
            if (!cb.findQuery.isEmpty()) {
                entries.add(QlaunchMenu.Entry.action("Clear Search Filter", "Show all titles in this view",
                        () -> { if (cb.onClearFind != null) cb.onClearFind.run(); }));
            }

            entries.add(QlaunchMenu.Entry.section("Display"));
            entries.add(QlaunchMenu.Entry.toggle("Keep Sections Grouped", "Separate Ready, Build needed & Not supported",
                    cb.sortGrouped, on -> { if (cb.onSetGrouped != null) cb.onSetGrouped.accept(on); }));

            QlaunchMenu.Options opts = new QlaunchMenu.Options();
            opts.shoulderBadge = "R";
            opts.onL1 = () -> { if (openGroupsMenuRef[0] != null) openGroupsMenuRef[0].run(); };
            opts.onDismiss = restoreFocusAfterMenu;
            OnyxSounds.playClick(a);
            QlaunchMenu.show(a, "Sort/Filter Software", entries, opts);
        };

        Runnable openGroupsMenu = openGroupsMenuRef[0];
        Runnable openSortMenu = openSortMenuRef[0];

        // ---- 1. FIXED OPAQUE SWITCH TOP BAR (exact Horizon OS All Software header + hairline) ----
        LinearLayout header = PUi.row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(pal.bg);
        header.setPadding(headerInset, 0, PUi.dp(a, landscape ? wDp * .032f : 6), 0);

        QlaunchHome.GridGlyphView gg = new QlaunchHome.GridGlyphView(a, pal.fg);
        int gridIcon = PUi.dp(a, landscape ? Math.max(22, hDp * .063f) : 22);
        LinearLayout.LayoutParams gglp = new LinearLayout.LayoutParams(gridIcon, gridIcon);
        gglp.setMarginEnd(PUi.dp(a, landscape ? wDp * .014f : 6));
        header.addView(gg, gglp);

        TextView heading = new TextView(a);
        heading.setText(customGroup != null ? customGroup.name : "All Software");
        heading.setTextSize(landscape ? Math.max(18, hDp * .044f) : 17);
        heading.setTextColor(pal.fg);
        heading.setTypeface(swFont);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(heading, PUi.weight());

        View groupsKey = switchKeycapAction(a, "L", "Groups", landscape, pal, swFont, v -> { Haptics.play(v, Haptics.Word.CLICK); openGroupsMenu.run(); });
        groupsKey.setId(View.generateViewId());
        header.addView(groupsKey, PUi.wrap());

        View sortKey = switchKeycapAction(a, "R", "Sort/Filter", landscape, pal, swFont, v -> { Haptics.play(v, Haptics.Word.CLICK); openSortMenu.run(); });
        sortKey.setId(View.generateViewId());
        LinearLayout.LayoutParams sklp = PUi.wrap();
        sklp.setMarginStart(PUi.dp(a, landscape ? 12 : 4));
        header.addView(sortKey, sklp);

        body.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                PUi.dp(a, landscape ? Math.max(40, hDp * .12f) : 48)));

        View topHairline = new View(a);
        topHairline.setBackgroundColor(ruleColor);
        LinearLayout.LayoutParams topRuleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        topRuleLp.setMargins(chromeInset, 0, chromeInset, 0);
        body.addView(topHairline, topRuleLp);

        // ---- 2. SCROLLING INSET 6-COLUMN GRID + SWITCH SPEECH-BUBBLE TOOLTIP OVERLAY ----
        FrameLayout scrollStage = new FrameLayout(a);
        scrollStage.setClipChildren(true);
        scrollStage.setClipToPadding(true);

        // Override focus auto-scroll so ONLY our smooth 150ms Switch row animator drives scrollY — zero jump or callout glitching!
        ScrollView scroll = new ScrollView(a) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) { return 0; }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        // Inset grid container cleanly inside hairlines (exact 1:1 match to Switch All Software: 138 px inset, 13 px gap, 262 px covers on 1080p!)
        float gridInsetRatio = landscape ? .072f : .045f;
        float cellMoatRatio = landscape ? .0034f : .008f;
        int gridWidth = Math.max(PUi.dp(a, wDp), QlaunchHome.fullDisplayBounds(a).width());
        int gridInsetH = Math.round(gridWidth * gridInsetRatio);
        int tileMoat = Math.max(2, Math.round(gridWidth * cellMoatRatio));
        int cols = landscape ? 6 : (wDp >= 460 ? 4 : 3);
        int tilePx = Math.max(1, (gridWidth - 2 * gridInsetH) / cols - 2 * tileMoat);
        LinearLayout gridBox = new LinearLayout(a);
        gridBox.setOrientation(LinearLayout.VERTICAL);
        gridBox.setClipChildren(true);
        gridBox.setClipToPadding(true);
        int captionTop = PUi.dp(a, landscape ? hDp * .034f : 10);
        int gridBottom = PUi.dp(a, 30);
        gridBox.setPadding(gridInsetH, captionTop, gridInsetH, gridBottom);

        // Right-aligned live sort & filter caption inside scroll (matches "By Time Last Played" in Switch video!)
        String groupPrefix = cb.activeTab == TAB_READY ? "Ready to Play · "
                : cb.activeTab == TAB_BUILD ? "Build Needed · "
                : cb.activeTab == TAB_SWITCH2 ? "Switch 2 · "
                : cb.activeTab == TAB_UNSUPPORTED ? "Not Supported Yet · "
                : "";
        String searchSuffix = cb.findQuery.isEmpty() ? "" : " · \"" + cb.findQuery + "\"";
        TextView sortCaption = new TextView(a);
        sortCaption.setText(groupPrefix + cb.sortLabel + searchSuffix);
        sortCaption.setTextSize(landscape ? Math.max(11, hDp * .028f) : 13);
        sortCaption.setTextColor(pal.fg);
        sortCaption.setTypeface(swFont);
        sortCaption.setGravity(Gravity.END);
        sortCaption.setSingleLine(true);
        sortCaption.setEllipsize(TextUtils.TruncateAt.END);
        int captionGap = PUi.dp(a, landscape ? hDp * .032f : 8);
        sortCaption.setPadding(tileMoat, 0, tileMoat, captionGap);
        gridBox.addView(sortCaption, PUi.fill());

        // Authentic Switch white speech-bubble title callout with triangular pointer caret (▲ below Row 0, ▼ above Row 1+)
        SwitchCalloutView callout = new SwitchCalloutView(a, pal);
        callout.setVisibility(View.INVISIBLE);

        // Subtle right-edge Nintendo Switch scrollbar thumb (sits in the right margin outside the inset grid!)
        View scrollThumb = new View(a);
        scrollThumb.setBackground(PUi.round(pal.dark ? 0xFF666666 : 0xFFC6C6C6, PUi.dp(a, 2), 0, 0));
        scrollThumb.setVisibility(View.INVISIBLE);


        final TextView[] footerStartText = new TextView[1];
        final View[] footerOptWrap = new View[1];
        final Runnable[] currentStart = { null };
        final Runnable[] currentOptions = { null };
        final QlaunchHome.PulsingFrameDrawable[] catalogBorderRef = { null };

        Runnable updateScrollThumb = () -> {
            int vh = scroll.getHeight();
            int ch = gridBox.getHeight();
            if (vh <= 0 || ch <= vh + PUi.dp(a, 8)) {
                scrollThumb.setVisibility(View.INVISIBLE);
                return;
            }
            int cap = PUi.dp(a, 2);
            int trackH = Math.max(1, vh - cap * 2);
            int thumbH = Math.max(PUi.dp(a, 34), Math.round(trackH * ((float) vh / ch)));
            float frac = Math.max(0f, Math.min(1f, (float) scroll.getScrollY() / Math.max(1, ch - vh)));
            ViewGroup.LayoutParams lp = scrollThumb.getLayoutParams();
            if (lp.height != thumbH) {
                lp.height = thumbH;
                scrollThumb.setLayoutParams(lp);
            }
            scrollThumb.setTranslationY(cap + frac * Math.max(0, trackH - thumbH));
            scrollThumb.setVisibility(View.VISIBLE);
        };

        Runnable positionCallout = () -> {
            if (catalogFocused[0] || flatShown.isEmpty() || tileSlots.isEmpty()) {
                callout.setVisibility(View.INVISIBLE);
                return;
            }
            int idx = Math.max(0, Math.min(tileSlots.size() - 1, selIdx[0]));
            View tile = tileSlots.get(idx);
            if (tile.getWidth() == 0 || scrollStage.getWidth() == 0) return;
            int[] tileLoc = new int[2], stageLoc = new int[2];
            tile.getLocationInWindow(tileLoc);
            scrollStage.getLocationInWindow(stageLoc);
            int relX = tileLoc[0] - stageLoc[0];
            int relY = tileLoc[1] - stageLoc[1];
            int viewport = scrollStage.getHeight();
            if (relY >= viewport || relY + tile.getHeight() <= 0) {
                callout.setVisibility(View.INVISIBLE);
                return;
            }
            int tileCenterX = relX + tile.getWidth() / 2;

            // Measure callout synchronously before positioning so there is ZERO 1-frame jump
            int maxW = Math.max(1, Math.min(scrollStage.getWidth() - PUi.dp(a, 24), PUi.dp(a, landscape ? 400 : 280)));
            callout.setMaxWidthPx(maxW);
            callout.measure(
                    View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int cw = callout.getMeasuredWidth();
            int ch = callout.getMeasuredHeight();

            // 1:1 Nintendo Switch rule: Row 0 ALWAYS places the callout BELOW (▲); Row 1+ ALWAYS places it ABOVE (▼).
            // Never flip dynamically on relY mid-scroll, which caused the callout to jump/glitch when navigating bottom -> top!
            boolean placeBelow = tile.getParent() == tileSlots.get(0).getParent();
            callout.setPointerUp(placeBelow);

            float tx = tileCenterX - cw * 0.5f;
            float maxX = Math.max(0f, scrollStage.getWidth() - cw - PUi.dp(a, 14));
            tx = Math.max(PUi.dp(a, 8), Math.min(maxX, tx));
            float rawTy = placeBelow ? (relY + tile.getHeight() - 1) : (relY - ch + 1);
            float ty = Math.max(PUi.dp(a, 2), Math.min(Math.max(0f, viewport - ch - PUi.dp(a, 2)), rawTy));
            callout.setPointerCenterX(tileCenterX - tx);
            callout.setTranslationX(tx);
            callout.setTranslationY(ty);
            callout.setVisibility(View.VISIBLE);
        };
        positionCalloutRef[0] = positionCallout;

        final SwitchMotion.SmoothScroller gridScroller = new SwitchMotion.SmoothScroller(scroll);
        final SwitchMotion.FocusOverlay gridFocusOverlay = new SwitchMotion.FocusOverlay(a, pal.cyan, pal.cyanBright);
        gridFocusOverlay.setClipView(scroll);
        final float gridTileCornerPx = PUi.dp(a, 2.5f);
        final boolean[] gridFocusReady = {false};
        final PathInterpolator switchEase = SwitchMotion.SWITCH_EASE;

        scroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            gridFocusOverlay.syncPosition();
            positionCallout.run();
            updateScrollThumb.run();
        });

        Consumer<Integer> smoothScrollY = targetY -> {
            int maxY = Math.max(0, gridBox.getHeight() - scroll.getHeight());
            int clamped = Math.max(0, Math.min(maxY, targetY));
            gridScroller.glideTo(clamped);
        };

        Runnable smoothFrameSelectedRow = () -> {
            if (tileSlots.isEmpty()) return;
            int idx = Math.max(0, Math.min(tileSlots.size() - 1, selIdx[0]));
            View tile = tileSlots.get(idx);
            View parentRow = tile.getParent() instanceof View ? (View) tile.getParent() : tile;
            int vh = scroll.getHeight();
            if (vh <= 0) return;
            int curY = scroll.getScrollY();
            int rowTop = parentRow.getTop();
            int rowBot = parentRow.getBottom();
            int topMargin = Math.max(Math.min(tile.getHeight() / 2, vh / 4), PUi.dp(a, 54));
            int botMargin = Math.min(tile.getHeight() / 2, vh / 4);
            int targetY = curY;
            if (tile.getParent() == tileSlots.get(0).getParent()) {
                targetY = 0;   // Row 0 snaps cleanly to show the right-aligned sort caption!
            } else if (rowTop < curY + topMargin) {
                targetY = rowTop - topMargin;
            } else if (rowBot > curY + vh - botMargin) {
                targetY = rowBot - vh + botMargin;
            }
            smoothScrollY.accept(targetY);
        };

        Runnable updateSel = () -> {
            catalogFocused[0] = false;
            if (catalogBorderRef[0] != null) catalogBorderRef[0].setActive(false);
            for (int k = 0; k < frames.size(); k++) frames.get(k).setActive(k == selIdx[0]);
            if (flatShown.isEmpty()) {
                gridFocusOverlay.hide();
                callout.setVisibility(View.INVISIBLE);
                if (footerStartText[0] != null) footerStartText[0].setText("Back");
                if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                currentStart[0] = cb.onBack;
                currentOptions[0] = null;
                QlaunchHome.setActiveOptionsAction(null);
                dev.peanuts.ui.BottomScreen.hoverContext(a, "All Software",
                        cb.findQuery.isEmpty() ? "No software titles in this view." : "No software matches \"" + cb.findQuery + "\".", "all");
                return;
            }
            int idx = Math.max(0, Math.min(flatShown.size() - 1, selIdx[0]));
            selIdx[0] = idx;
            QlaunchHome.Item cur = flatShown.get(idx);
            lastSelectedId = cur.titleId == null ? "" : cur.titleId;
            boolean needsBuild = !cur.ready && !cur.building && cur.supported;
            callout.setTitle(cur.name, needsBuild);
            if (footerStartText[0] != null) footerStartText[0].setText(cur.actionLabel);
            if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.VISIBLE);
            currentStart[0] = cur.onStart;
            currentOptions[0] = cur.onOptions;
            QlaunchHome.setActiveOptionsAction(cur.onOptions);
            dev.peanuts.ui.BottomScreen.hoverGame(a, cur.titleId, cur.name, cur.icon,
                    cur.actionLabel, cur.statusTag, cur.ready, cur.building, cur.buildPercent, cur.supported,
                    cur.onStart, cur.onOptions);
            gridFocusOverlay.focusTo(tileSlots.get(idx), false, gridTileCornerPx, 0f, gridFocusReady[0]);
            smoothFrameSelectedRow.run();
            positionCallout.run();
            callout.post(positionCallout);
        };

        int globalIndex = 0;
        if (!supportedList.isEmpty()) {
            globalIndex = appendGridSection(a, gridBox, supportedList, cols, tilePx, tileMoat, pal,
                    iconViewsOut, frames, tileSlots, tileRows, selIdx, updateSel, openGroupsMenu, openSortMenu, globalIndex);
        }

        if (!unsupportedList.isEmpty()) {
            if (!supportedList.isEmpty()) {
                LinearLayout sepRow = PUi.row(a);
                sepRow.setGravity(Gravity.CENTER_VERTICAL);
                sepRow.setPadding(PUi.dp(a, 6), PUi.dp(a, 18), PUi.dp(a, 6), PUi.dp(a, 8));
                TextView sec = new TextView(a);
                sec.setText("Not Supported Yet (" + unsupportedList.size() + ")");
                sec.setTextSize(13);
                sec.setTextColor(pal.fg2);
                sec.setTypeface(swFont);
                sepRow.addView(sec, PUi.wrap());
                View line = new View(a);
                line.setBackgroundColor(pal.hairline);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, Math.max(1, PUi.dp(a, 1)), 1f);
                llp.setMarginStart(PUi.dp(a, 12));
                sepRow.addView(line, llp);
                gridBox.addView(sepRow, PUi.fill());
            }
            appendGridSection(a, gridBox, unsupportedList, cols, tilePx, tileMoat, pal,
                    iconViewsOut, frames, tileSlots, tileRows, selIdx, updateSel, openGroupsMenu, openSortMenu, globalIndex);
        }

        if (flatShown.isEmpty()) {
            LinearLayout emptyBox = new LinearLayout(a);
            emptyBox.setOrientation(LinearLayout.VERTICAL);
            emptyBox.setGravity(Gravity.CENTER);
            emptyBox.setPadding(PUi.dp(a, 16), PUi.dp(a, 48), PUi.dp(a, 16), PUi.dp(a, 32));
            TextView empty = new TextView(a);
            empty.setText(cb.findQuery.isEmpty() ? "No software titles in this group." : "No software matches \"" + cb.findQuery + "\".");
            empty.setTextSize(15.5f);
            empty.setTextColor(pal.fg2);
            empty.setTypeface(swFont);
            empty.setGravity(Gravity.CENTER);
            emptyBox.addView(empty, PUi.wrap());
            gridBox.addView(emptyBox, PUi.fill());
        }

        // ---- 2b. AUTHENTIC BOTTOM SWITCH BUTTON (matches "Redownload Software" in Switch video frame_59!) ----
        FrameLayout catalogWrap = new FrameLayout(a);
        int catPad = PUi.dp(a, 4);
        catalogWrap.setPadding(catPad, catPad, catPad, catPad);
        catalogWrap.setId(View.generateViewId());
        catalogWrap.setTag(QlaunchHome.OWN_FOCUS_TAG);
        catalogWrap.setFocusable(true);
        catalogWrap.setClickable(true);
        catalogWrap.setDefaultFocusHighlightEnabled(false);

        QlaunchHome.PulsingFrameDrawable catBorder = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        catalogBorderRef[0] = catBorder;
        catalogWrap.setForeground(catBorder);
        catalogBtnRef[0] = catalogWrap;

        LinearLayout catCard = PUi.row(a);
        catCard.setGravity(Gravity.CENTER_VERTICAL);
        catCard.setBackground(PUi.round(pal.dark ? 0xFF383A40 : 0xFFFFFFFF, PUi.dp(a, 4),
                pal.dark ? 0xFF4C4F58 : 0xFFDCDCE0, Math.max(1, PUi.dp(a, 1))));
        catCard.setElevation(PUi.dp(a, 2.5f));
        catCard.setPadding(PUi.dp(a, 16), 0, PUi.dp(a, 16), 0);

        ImageView bagIcon = new ImageView(a);
        bagIcon.setImageResource(dev.nxnative.android.R.drawable.ic_sw_eshop);
        bagIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int bagSize = PUi.dp(a, 27);
        catCard.addView(bagIcon, new LinearLayout.LayoutParams(bagSize, bagSize));

        TextView catLabel = new TextView(a);
        catLabel.setText("Supported Software Catalog");
        catLabel.setTextSize(15.5f);
        catLabel.setTextColor(pal.fg);
        catLabel.setTypeface(swFont);
        catLabel.setSingleLine(true);
        catLabel.setEllipsize(TextUtils.TruncateAt.END);
        catLabel.setGravity(Gravity.CENTER);
        catCard.addView(catLabel, PUi.weight());
        catCard.addView(new View(a), new LinearLayout.LayoutParams(bagSize, 1));

        catalogWrap.addView(catCard, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 50)));

        catalogWrap.setOnFocusChangeListener((v, hasFocus) -> {
            catBorder.setActive(hasFocus);
            if (hasFocus) {
                catalogFocused[0] = true;
                for (QlaunchHome.PulsingFrameDrawable f : frames) f.setActive(false);
                gridFocusOverlay.focusTo(v, false, false, PUi.dp(a, 5f), 0f, gridFocusReady[0]);
                callout.setVisibility(View.INVISIBLE);
                if (footerStartText[0] != null) footerStartText[0].setText("OK");
                if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                currentStart[0] = cb.onSupportedCatalog;
                currentOptions[0] = null;
                QlaunchHome.setActiveOptionsAction(null);
                dev.peanuts.ui.BottomScreen.hoverContext(a, "Supported Software Catalog",
                        "Browse all Switch 1 and Switch 2 titles supported by Prism Native.", "eshop");
                OnyxSounds.playNav(a);
                Haptics.play(v, Haptics.Word.TICK);
                smoothScrollY.accept(Math.max(0, gridBox.getHeight() - scroll.getHeight()));
            }
        });
        catalogWrap.setOnClickListener(v -> {
            OnyxSounds.playEnter(a);
            Haptics.play(v, Haptics.Word.CLICK);
            if (cb.onSupportedCatalog != null) cb.onSupportedCatalog.run();
        });

        LinearLayout catRow = PUi.row(a);
        catRow.setGravity(Gravity.CENTER_HORIZONTAL);
        catRow.setPadding(0, PUi.dp(a, 32), 0, PUi.dp(a, 8));
        int catWidthPx = Math.round((gridWidth - 2 * gridInsetH) * (landscape ? .62f : .97f));
        catRow.addView(catalogWrap, new LinearLayout.LayoutParams(catWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT));
        gridBox.addView(catRow, PUi.fill());

        // Deterministic D-pad wiring:
        // Use real rows: grouping can leave a short row in the middle of the grid.
        for (int r = 0; r < tileRows.size(); r++) {
            List<View> row = tileRows.get(r);
            List<View> above = r > 0 ? tileRows.get(r - 1) : null;
            List<View> below = r + 1 < tileRows.size() ? tileRows.get(r + 1) : null;
            for (int c = 0; c < row.size(); c++) {
                View tile = row.get(c);
                tile.setNextFocusLeftId(row.get(Math.max(0, c - 1)).getId());
                tile.setNextFocusRightId(row.get(Math.min(row.size() - 1, c + 1)).getId());
                View up = above == null ? (c < (row.size() + 1) / 2 ? groupsKey : sortKey)
                        : above.get(Math.min(above.size() - 1, c));
                View down = below == null ? catalogWrap : below.get(Math.min(below.size() - 1, c));
                tile.setNextFocusUpId(up.getId());
                tile.setNextFocusDownId(down.getId());
            }
        }
        groupsKey.setNextFocusRightId(sortKey.getId());
        sortKey.setNextFocusLeftId(groupsKey.getId());
        catalogWrap.setNextFocusLeftId(catalogWrap.getId());
        catalogWrap.setNextFocusRightId(catalogWrap.getId());
        catalogWrap.setNextFocusDownId(catalogWrap.getId());
        if (!tileRows.isEmpty()) {
            List<View> first = tileRows.get(0), last = tileRows.get(tileRows.size() - 1);
            groupsKey.setNextFocusDownId(first.get(0).getId());
            sortKey.setNextFocusDownId(first.get(first.size() - 1).getId());
            catalogWrap.setNextFocusUpId(last.get(0).getId());
        } else {
            groupsKey.setNextFocusDownId(catalogWrap.getId());
            sortKey.setNextFocusDownId(catalogWrap.getId());
            catalogWrap.setNextFocusUpId(groupsKey.getId());
        }

        for (QlaunchHome.PulsingFrameDrawable f : frames) f.setSilent(true);
        catBorder.setSilent(true);

        scroll.addView(gridBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scrollStage.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollStage.addView(gridFocusOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollStage.addView(callout, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams stlp = new FrameLayout.LayoutParams(Math.max(2, PUi.dp(a, 2)), PUi.dp(a, 48), Gravity.TOP | Gravity.END);
        stlp.setMarginEnd(PUi.dp(a, landscape ? wDp * .010f : 4));
        scrollStage.addView(scrollThumb, stlp);
        body.addView(scrollStage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // The actual viewport can be narrower than Configuration on cutout or split-window displays.
        scrollStage.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int width = r - l;
            if (width <= 0 || width == oldR - oldL) return;
            int inset = Math.round(width * gridInsetRatio);
            int moat = Math.max(2, Math.round(width * cellMoatRatio));
            int artSize = Math.max(1, (width - 2 * inset) / cols - 2 * moat);
            gridBox.setPadding(inset, captionTop, inset, gridBottom);
            sortCaption.setPadding(moat, 0, moat, captionGap);
            for (View slot : tileSlots) {
                slot.setPadding(moat, moat, moat, moat);
                View art = ((FrameLayout) slot).getChildAt(0);
                ViewGroup.LayoutParams lp = art.getLayoutParams();
                lp.width = lp.height = artSize;
                art.setLayoutParams(lp);
            }
            ViewGroup.LayoutParams catLp = catalogWrap.getLayoutParams();
            catLp.width = Math.round((width - 2 * inset) * (landscape ? .62f : .97f));
            catalogWrap.setLayoutParams(catLp);
        });
        gridBox.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (catalogFocused[0]) smoothScrollY.accept(gridBox.getHeight() - scroll.getHeight());
            else smoothFrameSelectedRow.run();
            positionCallout.run();
            updateScrollThumb.run();
        });

        // ---- 3. FLUSH BOTTOM SWITCH FOOTER (Pro Controller left, (+) Options · (B) Back · (A) Start right) ----
        final boolean[] leaving = {false};
        Runnable exitAnimated = () -> {
            if (leaving[0]) return;
            leaving[0] = true;
            gridFocusOverlay.hide();
            body.animate().cancel();
            body.animate().alpha(0f).setDuration(185).setInterpolator(switchEase)
                    .withEndAction(() -> {
                        QlaunchHome.requestEntranceFade("all");
                        if (cb.onBack != null) cb.onBack.run();
                    }).start();
        };
        Runnable backWithSound = () -> {
            OnyxSounds.playBack(a);
            exitAnimated.run();
        };
        LinearLayout footer = QlaunchHome.buildFooter(a, pal, footerStartText, footerOptWrap,
                () -> { if (currentOptions[0] != null) currentOptions[0].run(); },
                () -> { if (currentStart[0] != null) currentStart[0].run(); },
                null, backWithSound);
        footer.setPadding(chromeInset, 0, chromeInset, 0);
        View footerRule = footer.getChildAt(0);
        footerRule.setBackgroundColor(ruleColor);
        footerRule.getLayoutParams().height = 1;
        View footerRow = footer.getChildAt(1);
        footerRow.setPadding(headerInset - chromeInset, 0, headerInset - chromeInset, 0);
        footerRow.setMinimumHeight(PUi.dp(a, landscape ? Math.max(38, hDp * .10f) : 44));
        PUi.add(root, footer, 0);

        updateSel.run();

        final android.view.ViewTreeObserver.OnWindowFocusChangeListener winFocusListener = hasFocus -> {
            if (hasFocus && root.isAttachedToWindow() && root.findFocus() == null) {
                View target = !tileSlots.isEmpty()
                        ? tileSlots.get(Math.max(0, Math.min(tileSlots.size() - 1, selIdx[0])))
                        : catalogWrap;
                target.post(() -> {
                    if (root.isAttachedToWindow() && root.findFocus() == null) SwitchFocus.focusNow(target);
                });
            }
        };

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.requestApplyInsets();
                v.getViewTreeObserver().addOnWindowFocusChangeListener(winFocusListener);
                QlaunchHome.setActiveBackAction(exitAnimated);
                QlaunchHome.setActiveShoulderActions(openGroupsMenu, openSortMenu);
                if (!frames.isEmpty()) {
                    int idx = Math.max(0, Math.min(frames.size() - 1, selIdx[0]));
                    frames.get(idx).setActive(true);
                    QlaunchHome.setActiveOptionsAction(currentOptions[0]);
                    View target = tileSlots.get(idx);
                    target.setFocusedByDefault(true);
                    target.post(() -> {
                        if (root.isAttachedToWindow() && root.hasWindowFocus() && root.findFocus() == null) SwitchFocus.focusNow(target);
                        positionCallout.run();
                        updateScrollThumb.run();
                        gridFocusReady[0] = true;
                    });
                } else {
                    catalogWrap.post(() -> {
                        if (root.isAttachedToWindow() && root.findFocus() == null) catalogWrap.requestFocus();
                        gridFocusReady[0] = true;
                    });
                }
            }
            @Override public void onViewDetachedFromWindow(View v) {
                gridScroller.cancel();
                gridFocusOverlay.stop();
                body.animate().cancel();
                v.getViewTreeObserver().removeOnWindowFocusChangeListener(winFocusListener);
                QlaunchHome.setActiveBackAction(null);
                QlaunchHome.setActiveOptionsAction(null);
                QlaunchHome.setActiveShoulderActions(null, null);
                catBorder.stop();
                for (QlaunchHome.PulsingFrameDrawable f : frames) f.stop();
            }
        });

        // 1:1 Switch Horizon OS pure cross-fade into All Software (no scale/zoom; bottom footer stays stationary)
        body.setAlpha(0f);
        body.animate().alpha(1f).setStartDelay(35).setDuration(225).setInterpolator(switchEase).start();
        return root;
    }

    private static int appendGridSection(Activity a, LinearLayout parent, List<QlaunchHome.Item> items,
                                         int cols, int tilePx, int tileMoat, QlaunchHome.Palette pal,
                                         Map<String, ImageView> iconViewsOut,
                                         List<QlaunchHome.PulsingFrameDrawable> frames,
                                         List<View> tileSlots, List<List<View>> tileRows,
                                         int[] selIdx, Runnable updateSel,
                                         Runnable onL1, Runnable onR1, int startGlobalIdx) {
        int gIdx = startGlobalIdx;
        for (int i = 0; i < items.size(); i += cols) {
            LinearLayout row = PUi.row(a);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            List<View> rowSlots = new ArrayList<>(cols);
            tileRows.add(rowSlots);
            for (int k = 0; k < cols && i + k < items.size(); k++) {
                final int idx = gIdx++;
                final QlaunchHome.Item item = items.get(i + k);
                QlaunchHome.TileHolder th = QlaunchHome.buildSoftwareTile(a, item, tilePx, pal, iconViewsOut);
                th.slot.setPadding(tileMoat, tileMoat, tileMoat, tileMoat);
                th.slot.setId(View.generateViewId());
                frames.add(th.border);
                tileSlots.add(th.slot);
                rowSlots.add(th.slot);

                th.slot.setOnFocusChangeListener((v, f) -> {
                    if (f) {
                        boolean changed = selIdx[0] != idx;
                        selIdx[0] = idx;
                        updateSel.run();
                        if (changed) {
                            OnyxSounds.playNav(a);
                            Haptics.play(v, Haptics.Word.TICK);
                        }
                    }
                });
                th.slot.setOnClickListener(v -> {
                    if (selIdx[0] != idx || !th.border.isActive()) {
                        selIdx[0] = idx;
                        updateSel.run();
                        OnyxSounds.playNav(a);
                        Haptics.play(v, Haptics.Word.TICK);
                    } else {
                        OnyxSounds.playEnter(a);
                        Haptics.play(v, item.ready ? Haptics.Word.HEAVY : Haptics.Word.CLICK);
                        if (item.onStart != null) item.onStart.run();
                    }
                });
                th.slot.setOnLongClickListener(v -> {
                    selIdx[0] = idx;
                    updateSel.run();
                    OnyxSounds.playClick(a);
                    Haptics.play(v, Haptics.Word.HEAVY);
                    if (item.onOptions != null) item.onOptions.run();
                    return true;
                });
                th.slot.setOnKeyListener((v, code, ev) -> {
                    if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) {
                        if (code == KeyEvent.KEYCODE_BUTTON_Y || code == KeyEvent.KEYCODE_BUTTON_START) {
                            OnyxSounds.playClick(a);
                            Haptics.play(v, Haptics.Word.HEAVY);
                            if (item.onOptions != null) item.onOptions.run();
                            return true;
                        }
                        if (code == KeyEvent.KEYCODE_BUTTON_L1 && onL1 != null) {
                            Haptics.play(v, Haptics.Word.CLICK);
                            onL1.run();
                            return true;
                        }
                        if (code == KeyEvent.KEYCODE_BUTTON_R1 && onR1 != null) {
                            Haptics.play(v, Haptics.Word.CLICK);
                            onR1.run();
                            return true;
                        }
                    }
                    return false;
                });

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                row.addView(th.slot, lp);
            }
            parent.addView(row, PUi.fill());
        }
        return gIdx;
    }

    /** Exact 1:1 Nintendo Switch [L] Groups / [R] Sort/Filter keycap + label header action. */
    private static View switchKeycapAction(Activity a, String key, String label, boolean landscape, QlaunchHome.Palette pal, Typeface font, View.OnClickListener click) {
        LinearLayout row = PUi.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = PUi.dp(a, landscape ? 7 : 3);
        row.setPadding(padH, PUi.dp(a, 5), padH, PUi.dp(a, 5));
        row.setTag(QlaunchHome.OWN_FOCUS_TAG);
        row.setDefaultFocusHighlightEnabled(false);
        row.setOnClickListener(click);
        row.setFocusable(false);
        row.setFocusableInTouchMode(false);

        QlaunchHome.SwitchButtonGlyphView cap = new QlaunchHome.SwitchButtonGlyphView(a, key, pal.fg, pal.dark ? 0xFF202020 : 0xFFFFFFFF);
        boolean isShoulder = "L".equals(key) || "R".equals(key);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                PUi.dp(a, isShoulder ? 27f : 22f), PUi.dp(a, isShoulder ? 21.5f : 22f));
        clp.setMarginEnd(PUi.dp(a, 8));
        row.addView(cap, clp);

        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(landscape ? 15 : 12);
        tv.setTextColor(pal.fg);
        tv.setTypeface(font);
        tv.setSingleLine(true);
        row.addView(tv, PUi.wrap());

        row.setOnFocusChangeListener((v, has) -> {
            if (has) {
                OnyxSounds.playNav(a);
                Haptics.play(v, Haptics.Word.TICK);
            }
            v.setBackground(has ? PUi.round(pal.dark ? 0x22FFFFFF : 0xCCFFFFFF, PUi.dp(a, 5), pal.cyan, PUi.dp(a, 2.5f)) : null);
        });
        return row;
    }

    /**
     * Authentic Nintendo Switch white speech-bubble title callout with triangular pointer caret (▲ / ▼)
     * matching Switch Horizon OS "All Software" (e.g. Good Job!, Moonscars, Super Mario Bros. Wonder, Viewfinder).
     */
    static final class SwitchCalloutView extends LinearLayout {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bubblePath = new Path();
        private final RectF bodyRect = new RectF();
        private final TextView titleTv;
        private final QlaunchHome.CloudDownloadGlyph cloud;
        private final int triH, triHalfW, rad, padH, padV;
        private boolean pointerUp = true;
        private float pointerCenterX = -1f;
        private int maxWidthPx = Integer.MAX_VALUE;

        SwitchCalloutView(Context c, QlaunchHome.Palette pal) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER);
            setWillNotDraw(false);
            triH = PUi.dp(c, 8);
            triHalfW = PUi.dp(c, 8.5f);
            rad = PUi.dp(c, 6);
            padH = PUi.dp(c, 22);
            padV = PUi.dp(c, 9);

            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(pal.dark ? 0xED32343A : 0xEEFFFFFF);
            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(pal.dark ? 0x44000000 : 0x16000000);

            cloud = new QlaunchHome.CloudDownloadGlyph(c, pal.cyan);
            LayoutParams clp = new LayoutParams(PUi.dp(c, 17), PUi.dp(c, 15));
            clp.setMarginEnd(PUi.dp(c, 7));
            cloud.setVisibility(GONE);
            addView(cloud, clp);

            titleTv = new TextView(c);
            titleTv.setTextSize(17.5f);
            titleTv.setTextColor(pal.cyan);
            titleTv.setTypeface(OnyxTheme.switchFont(c));
            titleTv.setGravity(Gravity.CENTER);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            addView(titleTv, PUi.wrap());

            updatePadding();
        }

        void setMaxWidthPx(int px) {
            if (maxWidthPx == px) return;
            maxWidthPx = px;
            requestLayout();
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.EXACTLY && width > maxWidthPx) {
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        void setTitle(String text, boolean showCloud) {
            titleTv.setText(text);
            cloud.setVisibility(showCloud ? VISIBLE : GONE);
        }

        void setPointerUp(boolean up) {
            if (pointerUp != up) {
                pointerUp = up;
                updatePadding();
                invalidate();
            }
        }

        void setPointerCenterX(float cx) {
            pointerCenterX = cx;
            invalidate();
        }

        private void updatePadding() {
            setPadding(padH, padV + (pointerUp ? triH : 0), padH, padV + (pointerUp ? 0 : triH));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float top = pointerUp ? triH : 0f;
            float bot = pointerUp ? h - 2.5f : h - triH - 2.5f;
            float px = pointerCenterX < 0 ? w * 0.5f : Math.max(rad + triHalfW + 4f, Math.min(w - rad - triHalfW - 4f, pointerCenterX));

            // Single continuous non-overlapping path (rounded rect + seamless caret) so translucent white never double-blends a seam line!
            bubblePath.reset();
            bubblePath.moveTo(rad, top);
            if (pointerUp) {
                bubblePath.lineTo(px - triHalfW, top);
                bubblePath.lineTo(px, 0f);
                bubblePath.lineTo(px + triHalfW, top);
            }
            bubblePath.lineTo(w - rad, top);
            bubblePath.quadTo(w, top, w, top + rad);
            bubblePath.lineTo(w, bot - rad);
            bubblePath.quadTo(w, bot, w - rad, bot);
            if (!pointerUp) {
                bubblePath.lineTo(px + triHalfW, bot);
                bubblePath.lineTo(px, h - 1f);
                bubblePath.lineTo(px - triHalfW, bot);
            }
            bubblePath.lineTo(rad, bot);
            bubblePath.quadTo(0f, bot, 0f, bot - rad);
            bubblePath.lineTo(0f, top + rad);
            bubblePath.quadTo(0f, top, rad, top);
            bubblePath.close();

            canvas.save();
            if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(bubblePath);
            canvas.translate(0f, 2.2f);
            canvas.drawPath(bubblePath, shadowPaint);
            canvas.restore();
            canvas.drawPath(bubblePath, bgPaint);
            super.onDraw(canvas);
        }
    }
}

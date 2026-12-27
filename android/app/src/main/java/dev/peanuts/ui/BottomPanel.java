package dev.peanuts.ui;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

import dev.nxnative.android.BananaBackgroundView;
import dev.nxnative.android.BuildConfig;
import dev.nxnative.android.R;
import dev.onyx.ui.DualScreenBadge;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;

/**
 * The bottom screen's window: Switch Native Home game showcase, standby/context panel,
 * Settings/info explainer, build monitor, classic game card, and launch handoff.
 * Styled to match Prism Native's Switch Horizon OS Light (#EBEBEB/#FFFFFF) & Dark (#2D2D2D/#383838)
 * environment with M PLUS 2 typography, crisp 1 dp hairlines, cyan accent bars, Split Dual Prism
 * branding, and strictly monochrome black/white icons (zero blue icons).
 */
public final class BottomPanel extends Presentation {
    static final int LOGO = 0, CARD = 1, BUILD = 2, LAUNCH = 3, EXPLAIN = 4, CRACKED = 5, VIEW = 6, SHOWCASE = 7;
    private static final float DIM = 0.5f;

    private SwitchBottomPalette pal;
    private String themeSig = "";

    private FrameLayout root, stage;
    private BananaBackgroundView bg;
    private View scrim, hint;
    private LinearLayout hintPromptWrap;
    private boolean dimmed, active = true, pad = true;
    private int page = -1;
    private int pageGen = 0;
    private View[] pages;
    private boolean hintOn;
    private boolean wide, tall, small;
    private int coverDp;
    private final BackgroundTap tap = new BackgroundTap();
    private final int[] at = new int[2];
    private final int madeW, madeH, madeDpi;

    // showcase page (Home / All Software / Supported hovered game)
    private BottomShowcaseView showcase;

    // logo / standby / Home dock context page
    private LinearLayout logoBrandBox, logoContextBox;
    private TextView logoCtxTitle, logoCtxSubtitle;
    private BottomScreen.HoverContext shownCtx;

    // classic grid card page
    private LinearLayout cardBox;
    private TextView cardTile, cardName, cardState, cardLine1, cardLine2;
    private LinearLayout cardMark, cardLine1Row;
    private LinearLayout cardStats;
    private final TextView[] statValue = new TextView[3];
    private View cardBadge;
    private PUi.Action cardPrimary, cardSecond;
    private PUi.Action cardTogether;
    private TextView cardTogetherLine, cardNearby;
    private BottomScreen.Card shownCard, slidingTo;

    // build page
    private TextView buildTile, buildName, buildStatus, buildBody, buildPct;
    private ProgressBar buildBar;
    private PUi.Action buildStop, buildOff, buildOpen;
    private BottomScreen.BuildInfo shownBuild;

    // Switch Native explanation page (Settings & Game Options help / info on bottom screen)
    private LinearLayout exRoot, exBody, exNowBox, exChips, exList, exKeys, exSwitchWrap;
    private TextView exSwitchOff, exSwitchOn;
    private ImageView exIcon;
    private TextView exTitle, exPlace, exText, exNow, exDefault, exFooterPlace;
    private BottomScreen.Explain shownExplain;

    // About / Cracked counter page
    private TextView crCount, crNext;
    private View crFill;
    private LinearLayout crChips;
    private final Runnable crUpdate = this::bindCracked;

    // Custom view host (e.g., UsersPage)
    private FrameLayout viewBox;

    // Start / launch handoff page
    private StartView start;
    private String launchId;

    @SuppressWarnings("deprecation")   // getRealMetrics
    BottomPanel(Activity owner, Display display) {
        super(owner, display, R.style.Theme_Banana);
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        display.getRealMetrics(m);
        madeW = m.widthPixels; madeH = m.heightPixels; madeDpi = m.densityDpi;
    }

    int page() { return page; }

    /** True while Light/Dark mode, theme style, and accent match the panel's built palette. */
    boolean matchesTheme() {
        return themeSig.equals(SwitchBottomPalette.signature(getContext()));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Themes.apply(getContext());
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);   // controller stays on top screen
        getWindow().setDecorFitsSystemWindows(false);                            // edge-to-edge on second display
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        Context c = getContext();
        pal = new SwitchBottomPalette(c);
        themeSig = SwitchBottomPalette.signature(c);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(pal.bg));

        root = new FrameLayout(c);
        root.setBackgroundColor(pal.bg);

        bg = new BananaBackgroundView(c);
        bg.stopWhenIdle();
        bg.setOnPop(() -> { bg.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); BottomScreen.popped(); });
        boolean switchHome = OnyxTheme.isSwitchHome(c);
        bg.setVisibility(switchHome ? View.GONE : View.VISIBLE);
        root.addView(bg, fill());

        stage = new FrameLayout(c);
        root.addView(stage, fill());

        View pcCard = PcBar.card(c);
        pcCard.setBackground(pal.panelSurface(c, 8));
        pal.tintIconsMonochrome(pcCard);
        FrameLayout.LayoutParams pcp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        pcp.setMargins(PUi.dp(c, 16), PUi.dp(c, 16), PUi.dp(c, 16), 0);
        root.addView(pcCard, pcp);

        scrim = new View(c);
        scrim.setBackgroundColor(0xFF000000);
        scrim.setClickable(true);
        scrim.setAlpha(dimmed ? DIM : 0f);
        scrim.setVisibility(dimmed ? View.VISIBLE : View.GONE);
        root.addView(scrim, fill());

        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController ctrl = getWindow().getInsetsController();
            if (ctrl != null) {
                ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                ctrl.hide(WindowInsets.Type.systemBars());
            }
        }
        build();
    }

    @Override protected void onStart() { super.onStart(); setActive(active); }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        Ambient.poke(android.os.SystemClock.uptimeMillis());
        if (bg != null && bg.getVisibility() == View.VISIBLE && root != null) {
            bg.getLocationInWindow(at);
            float x = e.getX() - at[0], y = e.getY() - at[1], slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: tap.down(x, y, page != LAUNCH && page != SHOWCASE && emptyAt(root, x, y)); break;
                case MotionEvent.ACTION_MOVE: tap.move(x, y, slop); break;
                case MotionEvent.ACTION_UP: if (tap.up(x, y, slop, e.getEventTime() - e.getDownTime(), ViewConfiguration.getLongPressTimeout())) bg.popAt(x, y); break;
                default: tap.cancel();
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private static boolean emptyAt(ViewGroup g, float x, float y) {
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View v = g.getChildAt(i);
            float vx = x + g.getScrollX() - v.getLeft(), vy = y + g.getScrollY() - v.getTop();
            if (vx < 0 || vy < 0 || vx >= v.getWidth() || vy >= v.getHeight() || v.getVisibility() != View.VISIBLE) continue;
            if (v.getBackground() != null) return false;
            if (v instanceof ViewGroup && !emptyAt((ViewGroup) v, vx, vy)) return false;
        }
        return true;
    }

    @Override protected void onStop() {
        if (bg != null) bg.setRunning(false);
        if (start != null) start.setAnimating(false);
        if (showcase != null) showcase.stopAnimations();
        super.onStop();
    }

    void setActive(boolean on) {
        active = on;
        if (on) Ambient.poke(android.os.SystemClock.uptimeMillis());
        if (bg != null) bg.setRunning(on && bg.getVisibility() == View.VISIBLE);
        if (start != null) start.setAnimating(on && page == LAUNCH);
    }

    void dim(boolean on) {
        if (on == dimmed) return;
        dimmed = on;
        if (scrim == null) return;
        scrim.animate().cancel();
        if (on) scrim.setVisibility(View.VISIBLE);
        float to = on ? DIM : 0f;
        if (!Motion.on() || !scrim.isShown()) { scrim.setAlpha(to); if (!on) scrim.setVisibility(View.GONE); return; }
        scrim.animate().alpha(to).setDuration(on ? Motion.FOCUS : Motion.SNAP).setInterpolator(Motion.OUT)
                .withEndAction(() -> { if (!dimmed) scrim.setVisibility(View.GONE); });
    }

    @SuppressWarnings("deprecation")   // getRealMetrics
    boolean fits() {
        Display d = getDisplay();
        if (d == null || !d.isValid()) return false;
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        d.getRealMetrics(m);
        return m.widthPixels == madeW && m.heightPixels == madeH && m.densityDpi == madeDpi;
    }

    void appear() {
        if (stage == null) return;
        for (View v : new View[] {stage, hint}) {
            if (v == null) continue;
            v.animate().cancel();
            if (Motion.on()) { v.setAlpha(0f); v.animate().alpha(1f).setDuration(Motion.ENTER).setInterpolator(Motion.OUT); }
            else v.setAlpha(1f);
        }
    }

    void fadeOut(Runnable after) {
        if (stage == null || !Motion.on() || !stage.isShown()) { after.run(); return; }
        if (hint != null) {
            hint.animate().cancel();
            hint.animate().alpha(0f).setDuration(Motion.EXIT);
        }
        stage.animate().cancel();
        stage.animate().alpha(0f).setDuration(Motion.EXIT * 2).setInterpolator(Motion.IN).withEndAction(after);
    }

    // ---- Layout ----

    private void build() {
        Context c = getContext();
        Configuration cf = c.getResources().getConfiguration();
        int w = cf.screenWidthDp, h = cf.screenHeightDp;
        wide = w >= 600 && w >= h * 1.25f;
        tall = h >= 320;
        small = !wide && h < 480;
        coverDp = wide ? clamp(Math.round(h * 0.40f), 120, 260) : clamp(Math.round(h * 0.25f), 72, 120);

        stage.removeAllViews();
        start = new StartView(c);
        showcase = new BottomShowcaseView(c, pal);

        pages = new View[] {
                page(logoPage()),
                page(cardPage()),
                buildPage(),
                start,
                explainPage(),
                crackedPage(),
                page(viewPage()),
                showcase
        };
        for (View v : pages) {
            v.setVisibility(View.GONE);
            stage.addView(v, fill());
        }

        if (hint != null) root.removeView(hint);
        hint = settingsBar(c);
        hint.setVisibility(View.GONE);
        hintOn = false;
        ((ScrollView) pages[CARD]).getChildAt(0).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(() -> {
            if (page == CARD) setHint(cardFits());
        }));
        root.addView(hint, root.indexOfChild(stage) + 1,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        applyKeys();
    }

    private boolean cardFits() {
        ScrollView s = (ScrollView) pages[CARD];
        View f = s.getChildAt(0);
        return !s.isLaidOut() || f.getHeight() - f.getPaddingBottom() <= s.getHeight() - PUi.dp(getContext(), 56);
    }

    private View page(View column) {
        Context c = getContext();
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FrameLayout f = new FrameLayout(c);
        int pad = PUi.dp(c, wide ? 24 : 18);
        f.setPadding(pad, pad, pad, pad + (tall ? PUi.dp(c, 58) : 0));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        f.addView(new MaxWidth(c, PUi.dp(c, wide ? 880 : 560), column), lp);
        s.addView(f, fill());
        for (ViewGroup g : new ViewGroup[] {s, f, (ViewGroup) column.getParent(), (ViewGroup) column}) {
            g.setClipChildren(false);
            g.setClipToPadding(false);
        }
        return s;
    }

    /** Authentic Switch bottom footer bar: crisp 1 dp rule, Pro Controller glyph, monochrome (X) Settings prompt. */
    private View settingsBar(Context c) {
        hintPromptWrap = PUi.row(c);
        hintPromptWrap.setGravity(Gravity.CENTER_VERTICAL);
        int edgePx = PUi.dp(c, wide ? 24 : 16);
        return pal.buildFooter(c, OnyxTheme.APP_NAME, hintPromptWrap, edgePx);
    }

    /** Switch Native standby / Home dock-focus context page (Split Dual Prism emblem, M PLUS 2, cyan accent bar). */
    private View logoPage() {
        Context c = getContext();
        FrameLayout box = new FrameLayout(c);

        // 1. Default Standby branding (upright Split Dual Prism emblem, M PLUS 2 name, crisp version pill)
        logoBrandBox = column(c);
        logoBrandBox.setGravity(Gravity.CENTER_HORIZONTAL);
        logoBrandBox.addView(pal.prismBadge(c, wide ? 92 : 76));

        TextView title = pal.text(c, OnyxTheme.APP_NAME, wide ? 24 : 21, pal.ink, true);
        title.setGravity(Gravity.CENTER);
        PUi.add(logoBrandBox, title, 16, PUi.wrap());

        String verStr = BuildConfig.VERSION_NAME != null && !BuildConfig.VERSION_NAME.isEmpty()
                ? "v" + BuildConfig.VERSION_NAME
                : (BuildConfig.NX_PEANUTS_ID != null ? BuildConfig.NX_PEANUTS_ID : "");
        if (!verStr.isEmpty()) {
            TextView ver = pal.text(c, verStr, 12.5f, pal.ink2, false);
            ver.setGravity(Gravity.CENTER);
            ver.setPadding(PUi.dp(c, 12), PUi.dp(c, 4), PUi.dp(c, 12), PUi.dp(c, 4));
            ver.setBackground(pal.panelSurface(c, 999));
            PUi.add(logoBrandBox, ver, 8, PUi.wrap());
        }
        box.addView(logoBrandBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 2. Focused Home non-game destination panel (All Software, Dock icons, User avatars)
        logoContextBox = column(c);
        logoContextBox.setBackground(pal.panelSurface(c, 6));
        int cp = PUi.dp(c, wide ? 24 : 20);
        logoContextBox.setPadding(cp, cp, cp, cp);
        logoContextBox.setVisibility(View.GONE);

        LinearLayout eyebrowRow = PUi.row(c);
        eyebrowRow.setGravity(Gravity.CENTER_VERTICAL);
        eyebrowRow.addView(pal.prismMark(c, 22));
        TextView eyebrow = pal.text(c, OnyxTheme.APP_NAME, 12.5f, pal.ink2, false);
        LinearLayout.LayoutParams elp = PUi.wrap();
        elp.setMarginStart(PUi.dp(c, 8));
        eyebrowRow.addView(eyebrow, elp);
        logoContextBox.addView(eyebrowRow, PUi.fill());

        PUi.add(logoContextBox, pal.rule(c, false), 12);

        LinearLayout titleRow = PUi.row(c);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        View bar = pal.accentBar(c, 26);
        LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) bar.getLayoutParams();
        blp.setMarginEnd(PUi.dp(c, 12));
        titleRow.addView(bar, blp);

        logoCtxTitle = pal.text(c, "", wide ? 22 : 20, pal.ink, true);
        logoCtxTitle.setMaxLines(2);
        logoCtxTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(logoCtxTitle, PUi.weight());
        PUi.add(logoContextBox, titleRow, 14);

        logoCtxSubtitle = pal.text(c, "", 14.5f, pal.ink2, false);
        logoCtxSubtitle.setLineSpacing(0f, 1.35f);
        logoCtxSubtitle.setMaxLines(4);
        logoCtxSubtitle.setEllipsize(TextUtils.TruncateAt.END);
        PUi.add(logoContextBox, logoCtxSubtitle, 10);

        box.addView(logoContextBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return box;
    }

    /** Classic Grid game card page, restyled to match Switch Native palette, M PLUS 2, and monochrome icons. */
    private View cardPage() {
        Context c = getContext();
        LinearLayout col = column(c);
        cardBox = column(c);
        cardBox.setBackground(pal.panelSurface(c, 8));
        int cp = PUi.dp(c, 18);
        cardBox.setPadding(cp, cp, cp, cp);

        LinearLayout top = PUi.row(c);
        top.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        cardTile = PUi.tile(c, "?", coverDp);
        top.addView(cardTile);

        LinearLayout info = column(c);
        info.setPadding(PUi.dp(c, 16), 0, 0, 0);
        cardName = pal.text(c, "", wide ? 24 : 20, pal.ink, true);
        cardName.setMaxLines(wide ? 3 : 2);
        cardName.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(cardName);

        cardMark = PUi.row(c);
        PUi.add(info, cardMark, 8);
        cardState = pal.text(c, "", 13.5f, pal.ink, false);

        cardLine1Row = PUi.row(c);
        cardBadge = companionBadge(c);
        cardLine1Row.addView(cardBadge);
        cardLine1 = pal.text(c, "", 13f, pal.ink2, false);
        LinearLayout.LayoutParams l1 = PUi.wrap();
        l1.leftMargin = PUi.dp(c, 8);
        cardLine1Row.addView(cardLine1, l1);
        PUi.add(info, cardLine1Row, 8);

        cardLine2 = pal.text(c, "", 13f, pal.ink2, false);
        PUi.add(info, cardLine2, 4);
        top.addView(info, PUi.weight());
        cardBox.addView(top);

        cardStats = stats(c);
        if (wide) PUi.add(info, cardStats, 12); else PUi.add(cardBox, cardStats, 14);

        cardPrimary = PUi.action(c, 0, "Play", PUi.Kind.PRIMARY, v -> act(v, shownCard == null || slidingTo != null ? null : shownCard.primary, true));
        cardPrimary.label.setTypeface(pal.fontBold);
        setKey(cardPrimary, "A");
        cardSecond = keyButton(c, "Y", "Game page", v -> act(v, shownCard == null || slidingTo != null ? null : shownCard.second, false));
        if (wide) {
            PUi.add(info, PUi.pair(c, cardPrimary, cardSecond), 16);
            cardSecond.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
        } else {
            PUi.add(cardBox, cardPrimary, 16);
        }

        cardTogether = keyButton(c, null, dev.peanuts.local.LocalText.PLAY_TOGETHER, v -> act(v, shownCard == null || slidingTo != null ? null : shownCard.together, false));
        cardTogetherLine = pal.text(c, "", 12.5f, pal.ink2, false);
        cardNearby = pal.text(c, "", 12.5f, pal.ink2, false);
        LinearLayout under = wide ? info : cardBox;
        PUi.add(under, wide ? cardTogether : PUi.pair(c, cardSecond, cardTogether), 10);
        PUi.add(under, cardTogetherLine, 8);
        PUi.add(under, cardNearby, 4);
        col.addView(cardBox);
        return col;
    }

    /**
     * Overhauled Switch Native System Settings / Game Options / Info Explanation page:
     * - Full-width architectural Switch header with cyan vertical accent bar + strictly monochrome black/white icon + M PLUS 2 title + 1 dp strong rule
     * - Clean scrollable M PLUS 2 body with flat Switch toggle strip, cyan-accented Current Value strip, subtle Default pill, and hairline-divided section rows
     * - Pinned Switch footer with crisp 1 dp strong rule, Pro Controller glyph, and strictly monochrome button prompts (zero blue icons!)
     */
    private View explainPage() {
        Context c = getContext();
        int edgePx = PUi.dp(c, wide ? 24 : 16);

        exRoot = column(c);
        exRoot.setBackgroundColor(pal.bg);

        // 1. Top Switch Header Bar
        LinearLayout headerWrap = column(c);
        headerWrap.setPadding(edgePx, PUi.dp(c, wide ? 14 : 12), edgePx, 0);

        LinearLayout headerRow = PUi.row(c);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 10));

        View bar = pal.accentBar(c, 26);
        LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) bar.getLayoutParams();
        blp.setMarginEnd(PUi.dp(c, 12));
        headerRow.addView(bar, blp);

        exIcon = new ImageView(c);
        exIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        exIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(PUi.dp(c, 24), PUi.dp(c, 24));
        ilp.setMarginEnd(PUi.dp(c, 10));
        headerRow.addView(exIcon, ilp);

        LinearLayout titleCol = column(c);
        exTitle = pal.text(c, "", wide ? 20 : 18.5f, pal.ink, true);
        exTitle.setMaxLines(2);
        exTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(exTitle, PUi.fill());

        exPlace = pal.text(c, "", 12.5f, pal.ink2, false);
        exPlace.setSingleLine(true);
        exPlace.setEllipsize(TextUtils.TruncateAt.END);
        PUi.add(titleCol, exPlace, 2);

        headerRow.addView(titleCol, PUi.weight());
        headerWrap.addView(headerRow, PUi.fill());
        headerWrap.addView(pal.rule(c, true));
        exRoot.addView(headerWrap, PUi.fill());

        // 2. Middle Scrollable Detail Pane
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        exBody = column(c);
        exBody.setPadding(edgePx + PUi.dp(c, 8), PUi.dp(c, 16), edgePx + PUi.dp(c, 8), PUi.dp(c, 16));

        exText = pal.text(c, "", wide ? 15.5f : 14.5f, pal.ink, false);
        exText.setLineSpacing(0f, 1.38f);
        exBody.addView(exText, PUi.fill());

        // Flat Switch-style Off | On interactive control (touchable to flip top screen toggle)
        exSwitchWrap = PUi.row(c);
        exSwitchWrap.setBackground(pal.panelSurface(c, 4));
        int sp = PUi.dp(c, 3);
        exSwitchWrap.setPadding(sp, sp, sp, sp);
        exSwitchOff = makeSwitchSeg(c, "Off", false);
        exSwitchOn = makeSwitchSeg(c, "On", true);
        exSwitchWrap.addView(exSwitchOff, new LinearLayout.LayoutParams(0, PUi.dp(c, 42), 1f));
        View segGap = new View(c);
        exSwitchWrap.addView(segGap, new LinearLayout.LayoutParams(PUi.dp(c, 3), 1));
        exSwitchWrap.addView(exSwitchOn, new LinearLayout.LayoutParams(0, PUi.dp(c, 42), 1f));
        exSwitchWrap.setVisibility(View.GONE);
        PUi.add(exBody, exSwitchWrap, 14);

        // Flat Switch-style Current Value strip with cyan left bar + 1 dp hairline
        LinearLayout nowOuter = PUi.row(c);
        nowOuter.setGravity(Gravity.CENTER_VERTICAL);
        nowOuter.setBackground(pal.panelSurface(c, 4));
        int np = PUi.dp(c, 12);
        nowOuter.setPadding(np, PUi.dp(c, 10), np, PUi.dp(c, 10));
        View nowBar = pal.accentBar(c, 28);
        LinearLayout.LayoutParams nblp = (LinearLayout.LayoutParams) nowBar.getLayoutParams();
        nblp.setMarginEnd(PUi.dp(c, 12));
        nowOuter.addView(nowBar, nblp);

        LinearLayout nowCol = column(c);
        TextView nowLabel = pal.text(c, "CURRENT VALUE", 10.5f, pal.ink2, true);
        nowLabel.setLetterSpacing(0.08f);
        nowCol.addView(nowLabel, PUi.fill());
        exNow = pal.text(c, "", 15f, pal.ink, true);
        exNow.setMaxLines(4);
        exNow.setEllipsize(TextUtils.TruncateAt.END);
        PUi.add(nowCol, exNow, 3);
        nowOuter.addView(nowCol, PUi.weight());

        exNowBox = nowOuter;
        exNowBox.setVisibility(View.GONE);
        PUi.add(exBody, exNowBox, 14);

        // Subtle Switch hairline Default chip
        exChips = PUi.row(c);
        exDefault = pal.text(c, "", 12.5f, pal.ink2, false);
        exDefault.setPadding(PUi.dp(c, 11), PUi.dp(c, 5), PUi.dp(c, 11), PUi.dp(c, 5));
        exDefault.setBackground(pal.panelSurface(c, 4));
        exChips.addView(exDefault, PUi.wrap());
        exChips.setVisibility(View.GONE);
        PUi.add(exBody, exChips, 12);

        // Section rows summary list (1:1 QlaunchSettings horizontal hairline rows)
        exList = column(c);
        exList.setVisibility(View.GONE);
        PUi.add(exBody, exList, 12);

        FrameLayout centerWrap = new FrameLayout(c);
        centerWrap.addView(new MaxWidth(c, PUi.dp(c, wide ? 860 : 560), exBody),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        scroll.addView(centerWrap, fill());
        exRoot.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 3. Pinned Switch Bottom Footer
        LinearLayout footerWrap = column(c);
        footerWrap.setBackgroundColor(pal.bg);
        footerWrap.setPadding(edgePx, 0, edgePx, PUi.dp(c, 6));
        footerWrap.addView(pal.rule(c, true));

        LinearLayout footRow = PUi.row(c);
        footRow.setGravity(Gravity.CENTER_VERTICAL);
        footRow.setPadding(PUi.dp(c, 6), PUi.dp(c, 8), PUi.dp(c, 6), PUi.dp(c, 4));

        ImageView procon = new ImageView(c);
        procon.setImageResource(pal.dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        procon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        procon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        footRow.addView(procon, new LinearLayout.LayoutParams(PUi.dp(c, 26), PUi.dp(c, 26)));

        exFooterPlace = pal.text(c, "", 13f, pal.ink2, false);
        exFooterPlace.setSingleLine(true);
        exFooterPlace.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams fplp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fplp.setMarginStart(PUi.dp(c, 10));
        fplp.setMarginEnd(PUi.dp(c, 8));
        footRow.addView(exFooterPlace, fplp);

        exKeys = PUi.row(c);
        exKeys.setGravity(Gravity.CENTER_VERTICAL);
        footRow.addView(exKeys, PUi.wrap());

        footerWrap.addView(footRow, PUi.fill());
        exRoot.addView(footerWrap, PUi.fill());
        return exRoot;
    }

    private TextView makeSwitchSeg(Context c, String label, boolean targetOn) {
        TextView tv = pal.text(c, label, 14f, pal.ink, true);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setOnClickListener(v -> {
            BottomScreen.Explain e = shownExplain;
            if (e == null || e.flip == null || e.on == null || e.on == targetOn) return;
            Haptics.play(v, Haptics.Word.CLICK);
            e.flip.run();
        });
        return tv;
    }

    private void updateSwitchSeg(boolean on) {
        Context c = getContext();
        GradientDrawable activeBg = new GradientDrawable();
        activeBg.setColor(pal.cyan);
        activeBg.setCornerRadius(PUi.dp(c, 3));

        exSwitchOff.setBackground(on ? null : activeBg);
        exSwitchOff.setTextColor(on ? pal.ink2 : pal.onCyan);

        exSwitchOn.setBackground(on ? activeBg : null);
        exSwitchOn.setTextColor(on ? pal.onCyan : pal.ink2);
    }

    /** Switch-style monochrome footer controller prompts (black in Light mode, white in Dark mode — zero blue!). */
    private void bindKeys(BottomScreen.Explain e) {
        if (exKeys == null) return;
        exKeys.removeAllViews();
        boolean show = pad && e != null && e.keys != null && !e.keys.isEmpty();
        exKeys.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        Context c = getContext();
        boolean joined = false;
        for (String[] k : e.keys) {
            boolean isShoulder = "L".equals(k[0]) || "R".equals(k[0]);
            QlaunchHome.SwitchButtonGlyphView glyph = new QlaunchHome.SwitchButtonGlyphView(c, k[0], pal.ink, pal.bg);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                    PUi.dp(c, isShoulder ? 24f : 20f), PUi.dp(c, 20f));
            if (exKeys.getChildCount() > 0) gp.setMarginStart(PUi.dp(c, joined ? 4 : 14));
            exKeys.addView(glyph, gp);
            joined = k.length < 2 || k[1].isEmpty();
            if (!joined) {
                TextView t = pal.text(c, k[1], 14f, pal.ink, false);
                t.setSingleLine(true);
                LinearLayout.LayoutParams tp = PUi.wrap();
                tp.setMarginStart(PUi.dp(c, 6));
                exKeys.addView(t, tp);
            }
        }
    }

    /** Settings › About on bottom screen: Switch Native style with M PLUS 2, cyan progress bar, monochrome checkmarks. */
    private View crackedPage() {
        Context c = getContext();
        int edgePx = PUi.dp(c, wide ? 24 : 16);
        LinearLayout outer = column(c);
        outer.setBackgroundColor(pal.bg);

        LinearLayout headerWrap = column(c);
        headerWrap.setPadding(edgePx, PUi.dp(c, wide ? 14 : 12), edgePx, 0);
        LinearLayout headerRow = PUi.row(c);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 10));
        View bar = pal.accentBar(c, 24);
        LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) bar.getLayoutParams();
        blp.setMarginEnd(PUi.dp(c, 12));
        headerRow.addView(bar, blp);
        headerRow.addView(pal.prismMark(c, 24));
        TextView hTitle = pal.text(c, "About " + OnyxTheme.APP_NAME, wide ? 20 : 18.5f, pal.ink, true);
        LinearLayout.LayoutParams hlp = PUi.weight();
        hlp.setMarginStart(PUi.dp(c, 10));
        headerRow.addView(hTitle, hlp);
        headerWrap.addView(headerRow, PUi.fill());
        headerWrap.addView(pal.rule(c, true));
        outer.addView(headerWrap, PUi.fill());

        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout col = column(c);
        col.setGravity(Gravity.CENTER);
        col.setPadding(edgePx + PUi.dp(c, 8), PUi.dp(c, 20), edgePx + PUi.dp(c, 8), PUi.dp(c, 20));
        col.addView(pal.prismBadge(c, wide ? 88 : 72));

        crCount = pal.text(c, "", 28, pal.ink, true);
        crCount.setFontFeatureSettings("tnum");
        crCount.setGravity(Gravity.CENTER);
        PUi.add(col, crCount, 14, PUi.wrap());

        LinearLayout next = column(c);
        LinearLayout labels = PUi.row(c);
        labels.addView(pal.text(c, "Next milestone", 13, pal.ink2, false), PUi.weight());
        crNext = pal.text(c, "", 13, pal.ink2, true);
        crNext.setFontFeatureSettings("tnum");
        labels.addView(crNext, PUi.wrap());
        next.addView(labels, PUi.fill());

        FrameLayout track = new FrameLayout(c);
        track.setBackground(PUi.round(pal.well, PUi.dp(c, 999), pal.hairline, Math.max(1, PUi.dp(c, 1))));
        crFill = new View(c);
        crFill.setBackground(PUi.round(pal.cyan, PUi.dp(c, 999), 0, 0));
        crFill.setPivotX(0f);
        track.addView(crFill, fill());
        track.setClipToOutline(true);
        track.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f); }
        });
        PUi.add(next, track, 6, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(c, 8)));
        PUi.add(col, new MaxWidth(c, PUi.dp(c, 440), next), 14, PUi.fill());

        crChips = PUi.row(c);
        crChips.setGravity(Gravity.CENTER);
        PUi.add(col, crChips, 16, PUi.wrap());

        scroll.addView(col, fill());
        outer.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return outer;
    }

    private void bindCracked() {
        Context c = getContext();
        long n = Cracked.total(c);
        crCount.setText(AboutPage.number(n) + " cracked");
        long goal = CrackedCount.next(n);
        crNext.setText(AboutPage.number(goal));
        crFill.setScaleX(Math.max(0.02f, CrackedCount.progress(n)));
        crChips.removeAllViews();
        for (long m : CrackedCount.around(n)) {
            boolean reached = m <= n;
            TextView t = pal.text(c, AboutPage.number(m), 12f, reached ? pal.ink : pal.ink2, reached);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(PUi.dp(c, reached ? 9 : 11), PUi.dp(c, 5), PUi.dp(c, 11), PUi.dp(c, 5));
            GradientDrawable bg = PUi.round(reached ? pal.surface : Color.TRANSPARENT, PUi.dp(c, 4), pal.hairline, Math.max(1, PUi.dp(c, 1)));
            if (!reached) bg.setStroke(Math.max(1, PUi.dp(c, 1)), pal.hairline, PUi.dp(c, 4), PUi.dp(c, 3));
            t.setBackground(bg);
            if (reached) {
                Drawable ok = pal.monoPeanutsIcon(c, "check");
                if (ok != null) {
                    int s = PUi.dp(c, 14);
                    ok.setBounds(0, 0, s, s);
                    t.setCompoundDrawablesRelative(ok, null, null, null);
                    t.setCompoundDrawablePadding(PUi.dp(c, 5));
                }
            }
            t.setContentDescription(AboutPage.number(m) + (reached ? ", reached" : ""));
            LinearLayout.LayoutParams lp = PUi.wrap();
            if (crChips.getChildCount() > 0) lp.setMarginStart(PUi.dp(c, 6));
            crChips.addView(t, lp);
        }
    }

    private View viewPage() {
        Context c = getContext();
        LinearLayout col = column(c);
        viewBox = new FrameLayout(c);
        col.addView(viewBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return col;
    }

    /** Switch Native Build Progress page on the bottom screen. */
    private View buildPage() {
        Context c = getContext();
        int edgePx = PUi.dp(c, wide ? 24 : 16);
        LinearLayout outer = column(c);
        outer.setBackgroundColor(pal.bg);

        LinearLayout headerWrap = column(c);
        headerWrap.setPadding(edgePx, PUi.dp(c, wide ? 14 : 12), edgePx, 0);
        LinearLayout top = PUi.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 4), PUi.dp(c, 10));

        buildTile = PUi.tile(c, "?", 46);
        top.addView(buildTile);

        LinearLayout info = column(c);
        info.setPadding(PUi.dp(c, 14), 0, 0, 0);
        buildName = pal.text(c, "", 18f, pal.ink, true);
        buildName.setMaxLines(2);
        buildName.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(buildName);
        buildStatus = pal.text(c, "", 13f, pal.cyan, true);
        PUi.add(info, buildStatus, 3);
        top.addView(info, PUi.weight());

        headerWrap.addView(top, PUi.fill());
        headerWrap.addView(pal.rule(c, true));
        outer.addView(headerWrap, PUi.fill());

        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout body = column(c);
        body.setPadding(edgePx + PUi.dp(c, 8), PUi.dp(c, 18), edgePx + PUi.dp(c, 8), PUi.dp(c, 68));

        buildBody = pal.text(c, "", 15f, pal.ink, false);
        buildBody.setLineSpacing(0f, 1.35f);
        body.addView(buildBody, PUi.fill());

        buildBar = Strip.card(c);
        buildBar.setMax(100);
        PUi.add(body, buildBar, 14);

        buildPct = pal.text(c, "", 13.5f, pal.ink2, true);
        buildPct.setFontFeatureSettings("tnum");
        PUi.add(body, buildPct, 6);

        buildStop = keyButton(c, "Y", "Stop build", v -> act(v, shownBuild == null ? null : shownBuild.stop, false));
        buildOff = keyButton(c, null, "Screens off", v -> act(v, shownBuild == null ? null : shownBuild.screensOff, false));
        PUi.add(body, PUi.pair(c, buildStop, buildOff), 18);

        buildOpen = keyButton(c, "A", "Open Builds", v -> act(v, shownBuild == null ? null : shownBuild.open, false));
        PUi.add(body, buildOpen, 12);

        FrameLayout centerWrap = new FrameLayout(c);
        centerWrap.addView(new MaxWidth(c, PUi.dp(c, wide ? 860 : 560), body),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        scroll.addView(centerWrap, fill());
        outer.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return outer;
    }

    /** Switch-styled bordered button with strictly monochrome black/white keycaps (zero blue icons). */
    private PUi.Action keyButton(Context c, String key, String label, View.OnClickListener l) {
        PUi.Action b = PUi.action(c, 0, label, PUi.Kind.TONAL, l);
        b.setMinimumHeight(PUi.dp(c, 48));
        b.setBackground(PUi.ripple(c, pal.panelSurface(c, 6)));
        b.label.setTextSize(15);
        b.label.setTypeface(pal.fontBold);
        b.label.setTextColor(pal.ink);
        setKey(b, key);
        return b;
    }

    private void setKey(PUi.Action b, String key) { setKey(b, key, 0); }

    private void setKey(PUi.Action b, String key, int iconRes) {
        Context c = b.getContext();
        boolean primary = b.kind == PUi.Kind.PRIMARY;
        Drawable d = null;
        if (key != null) {
            int discCol = primary ? pal.onCyan : pal.iconInk;
            int cutCol = primary ? pal.cyan : pal.surface;
            d = new KeyGlyph(c, key, discCol, cutCol);
        } else if (iconRes != 0) {
            Drawable raw = c.getDrawable(iconRes);
            if (raw != null) {
                d = raw.mutate();
                d.setTint(primary ? pal.onCyan : pal.iconInk);
                d.setTintMode(PorterDuff.Mode.SRC_IN);
            }
        }
        b.icon.setImageDrawable(d);
        b.icon.setVisibility(d == null ? View.GONE : View.VISIBLE);
    }

    void setPad(boolean on) {
        if (on == pad) return;
        pad = on;
        if (page == EXPLAIN) bindKeys(shownExplain);
        if (stage == null) return;
        View[] v = {cardPrimary.icon, cardSecond.icon, buildStop.icon, buildOpen.icon, hintPromptWrap};
        if (!Motion.on() || !stage.isShown()) { applyKeys(); return; }
        for (View x : v) if (x != null) { x.animate().cancel(); x.animate().alpha(0f).setDuration(Motion.SNAP); }
        stage.postDelayed(() -> {
            applyKeys();
            for (View x : v) if (x != null) x.animate().alpha(1f).setDuration(Motion.FOCUS);
        }, Motion.SNAP);
    }

    private void applyKeys() {
        if (cardPrimary == null || hintPromptWrap == null) return;
        setKey(cardPrimary, pad ? "A" : null, shownCard != null ? shownCard.primaryIcon : 0);
        setKey(cardSecond, pad ? "Y" : null);
        setKey(buildStop, pad ? "Y" : null);
        setKey(buildOpen, pad ? "A" : null);

        Context c = getContext();
        hintPromptWrap.removeAllViews();
        if (pad) {
            hintPromptWrap.addView(pal.keyPrompt(c, "X", "Settings", pal.ink, pal.bg, BottomScreen::settings), PUi.wrap());
        } else {
            LinearLayout touchBtn = PUi.row(c);
            touchBtn.setGravity(Gravity.CENTER_VERTICAL);
            touchBtn.setPadding(PUi.dp(c, 8), PUi.dp(c, 4), PUi.dp(c, 8), PUi.dp(c, 4));
            touchBtn.setClickable(true);
            touchBtn.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.TICK); BottomScreen.settings(); });

            ImageView gear = new ImageView(c);
            gear.setImageDrawable(pal.monoDrawable(c, R.drawable.ic_settings));
            gear.setScaleType(ImageView.ScaleType.FIT_CENTER);
            gear.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            touchBtn.addView(gear, new LinearLayout.LayoutParams(PUi.dp(c, 20), PUi.dp(c, 20)));

            TextView lbl = pal.text(c, "Settings", 14.5f, pal.ink, false);
            LinearLayout.LayoutParams lp = PUi.wrap();
            lp.setMarginStart(PUi.dp(c, 7));
            touchBtn.addView(lbl, lp);
            hintPromptWrap.addView(touchBtn, PUi.wrap());
        }
    }

    // ---- Pages ----

    /** Home game hover showcase (full-bleed cropped hero/banner + marquee logo + smooth crossfade). */
    void showShowcase(BottomScreen.Hover h) {
        if (showcase == null || h == null) return;
        setHint(false);
        boolean alreadyShowcase = page == SHOWCASE;
        showcase.bind(h, alreadyShowcase);
        if (!alreadyShowcase) switchTo(SHOWCASE);
    }

    /** Live build progress update for a showcased game tile. */
    void updateHoverProgress(String titleId, int percent) {
        if (showcase != null) showcase.updateBuildProgress(titleId, percent);
    }

    /** Switch standby / non-game Home focus context (All Software button, dock icons, user avatars). */
    void showLogo(boolean onHome, BottomScreen.HoverContext ctx) {
        setHint(onHome);
        bindLogoContext(ctx);
        switchTo(LOGO);
    }

    private void bindLogoContext(BottomScreen.HoverContext ctx) {
        if (logoBrandBox == null || logoContextBox == null) return;
        boolean hasCtx = ctx != null && ctx.title != null && !ctx.title.isEmpty();
        boolean changed = (hasCtx != (shownCtx != null && shownCtx.title != null && !shownCtx.title.isEmpty()))
                || (hasCtx && shownCtx != null && !ctx.title.equals(shownCtx.title));
        shownCtx = hasCtx ? ctx : null;

        View show = hasCtx ? logoContextBox : logoBrandBox;
        View hide = hasCtx ? logoBrandBox : logoContextBox;

        if (hasCtx) {
            logoCtxTitle.setText(ctx.title);
            logoCtxSubtitle.setText(ctx.subtitle == null ? "" : ctx.subtitle);
            logoCtxSubtitle.setVisibility(ctx.subtitle == null || ctx.subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        }

        boolean animate = changed && page == LOGO && Motion.on() && stage != null && stage.isShown();
        show.animate().cancel();
        hide.animate().cancel();
        if (!animate) {
            hide.setVisibility(View.GONE);
            hide.setAlpha(1f);
            show.setVisibility(View.VISIBLE);
            show.setAlpha(1f);
            show.setTranslationY(0f);
            return;
        }
        hide.setVisibility(View.GONE);
        hide.setAlpha(1f);
        show.setVisibility(View.VISIBLE);
        show.setAlpha(0f);
        show.setTranslationY(PUi.dp(getContext(), 6));
        show.animate().alpha(1f).translationY(0f).setDuration(Motion.FOCUS).setInterpolator(Motion.OUT).start();
    }

    void showCard(BottomScreen.Card k) {
        setHint(cardFits());
        boolean other = shownCard != null && !shownCard.titleId.equals(k.titleId);
        if (page == CARD && (other || slidingTo != null) && Motion.on() && stage.isShown()) { slide(k); return; }
        bindCard(k);
        switchTo(CARD);
    }

    private void slide(BottomScreen.Card k) {
        boolean underWay = slidingTo != null;
        slidingTo = k;
        if (underWay) return;
        BottomScreen.Card from = shownCard;
        int dx = 0, dy = 1;
        if (from != null && from.pos >= 0 && k.pos >= 0 && from.pos != k.pos) {
            int cols = Math.max(1, k.cols);
            if (from.pos / cols != k.pos / cols) dy = k.pos > from.pos ? 1 : -1;
            else { dy = 0; dx = k.pos > from.pos ? 1 : -1; }
        }
        float d = PUi.dp(getContext(), 18);
        float ox = dx * d, oy = dy * d;
        cardBox.animate().cancel();
        cardBox.animate().alpha(0f).translationX(-ox).translationY(-oy).setDuration(Motion.SNAP).setInterpolator(Motion.IN).withLayer().withEndAction(() -> {
            BottomScreen.Card n = slidingTo;
            slidingTo = null;
            if (n == null) return;
            bindCard(n);
            cardBox.setTranslationX(ox);
            cardBox.setTranslationY(oy);
            cardBox.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(Motion.ENTER).setInterpolator(Motion.OUT).withLayer();
        });
    }

    private void bindCard(BottomScreen.Card k) {
        Context c = getContext();
        boolean same = shownCard != null && shownCard.titleId.equals(k.titleId);
        shownCard = k;
        cardName.setText(k.name);
        if (!same) setTile(cardTile, k.name, k.icon); else if (k.icon != null && cardTile.getCurrentTextColor() != Color.TRANSPARENT) Motion.cover(cardTile, k.icon);
        stateMark(c, k);
        boolean ready = k.kind == BottomScreen.Card.K_READY, toBuild = k.kind == BottomScreen.Card.K_BUILD;
        boolean hasComp = ready && k.companion != null;
        cardBadge.setVisibility(hasComp ? View.VISIBLE : View.GONE);
        ((LinearLayout.LayoutParams) cardLine1.getLayoutParams()).leftMargin = hasComp ? PUi.dp(c, 8) : 0;
        String l1 = ready ? (hasComp ? "Companion " + k.companion : "") : toBuild ? k.found : "This app version does not include this game.";
        long last = Math.max(k.played, k.play == null ? 0 : k.play.last);
        boolean stats = ready && last > 0;
        cardStats.setVisibility(stats ? View.VISIBLE : View.GONE);
        if (stats) {
            String none = "\u2014";
            statValue[0].setText(k.play == null ? none : dev.peanuts.launch.PlayLedger.compact(k.play.ms));
            statValue[1].setText(k.play == null || k.play.lastRun <= 0 ? none : dev.peanuts.launch.PlayLedger.compact(k.play.lastRun));
            statValue[2].setText(playedShort(last));
        }
        String l2 = ready ? (k.update != null ? k.update : stats ? "" : played(k.played)) : toBuild ? k.space : "";
        setLine(cardLine1, cardLine1Row, l1);
        setLine(cardLine2, cardLine2, l2);
        cardPrimary.setVisibility(k.primary != null ? View.VISIBLE : View.GONE);
        if (k.primary != null) { cardPrimary.setText(k.primaryLabel); setKey(cardPrimary, pad ? "A" : null, k.primaryIcon); }
        cardSecond.setVisibility(k.second != null ? View.VISIBLE : View.GONE);
        if (k.second != null) cardSecond.setText(k.secondLabel);
        boolean together = k.together != null;
        cardTogether.setVisibility(together ? View.VISIBLE : View.GONE);
        ViewGroup.LayoutParams tile = cardTile.getLayoutParams();
        int side = PUi.dp(c, together && small ? 72 : coverDp);
        if (tile.width != side) { tile.width = side; tile.height = side; cardTile.setLayoutParams(tile); }
        setLine(cardTogetherLine, cardTogetherLine, together ? PlayTogetherCard.line(dev.peanuts.local.LdnGames.tested(k.titleId)) : null);
        setLine(cardNearby, cardNearby, together ? CardRooms.line(k.titleId) : null);
        cardBox.setAlpha(1f);
        cardBox.setTranslationX(0f);
        cardBox.setTranslationY(0f);
    }

    void icon(String titleId, Bitmap b) {
        if (shownCard != null && shownCard.titleId.equals(titleId)) { shownCard.icon = b; Motion.cover(cardTile, b); }
        if (shownBuild != null && shownBuild.titleId.equals(titleId)) { shownBuild.icon = b; Motion.cover(buildTile, b); }
        if (titleId.equals(launchId)) start.icon(b);
    }

    void showBuild(BottomScreen.BuildInfo b) {
        setHint(true);
        boolean same = shownBuild != null && shownBuild.titleId.equals(b.titleId);
        shownBuild = b;
        buildName.setText(b.name);
        if (!same) setTile(buildTile, b.name, b.icon);
        updateBuild(b);
        switchTo(BUILD);
    }

    void updateBuild(BottomScreen.BuildInfo b) {
        boolean fresh = shownBuild == null || page != BUILD;
        shownBuild = b;
        swap(buildStatus, b.step);
        buildStatus.setTextColor(b.failed ? pal.danger : pal.cyan);
        buildBody.setText(b.body);
        buildBar.setVisibility(b.failed ? View.GONE : View.VISIBLE);
        buildBar.setIndeterminate(b.indeterminate);
        if (!b.indeterminate) Motion.progress(buildBar, b.percent, fresh);
        buildPct.setVisibility(b.failed || b.indeterminate ? View.GONE : View.VISIBLE);
        buildPct.setText(b.percent + " %");
        ((View) buildStop.getParent()).setVisibility(b.failed ? View.GONE : View.VISIBLE);
        buildStop.setVisibility(b.stop != null ? View.VISIBLE : View.GONE);
        buildOpen.setVisibility(b.open != null ? View.VISIBLE : View.GONE);
    }

    void showExplain(BottomScreen.Explain e) {
        setHint(false);
        if (e.view != null) {
            boolean same = page == VIEW && shownExplain != null && e.key != null && e.key.equals(shownExplain.key);
            shownExplain = e;
            View v = null;
            try { v = e.view.apply(getContext()); } catch (RuntimeException x) { android.util.Log.w(BottomScreen.TAG, "bottom screen: a page's view failed: " + x); }
            viewBox.removeAllViews();
            if (v != null) viewBox.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (!same) switchTo(VIEW);
            return;
        }
        if (e.cracked >= 0) {
            shownExplain = e;
            bindCracked();
            Cracked.listen(getContext(), crUpdate);
            switchTo(CRACKED);
            return;
        }
        Cracked.unlisten(crUpdate);
        boolean same = shownExplain != null && e.key != null && e.key.equals(shownExplain.key);
        boolean fade = page == EXPLAIN && !same && Motion.on() && stage.isShown();
        bindExplain(e);
        if (page != EXPLAIN) {
            switchTo(EXPLAIN);
            return;
        }
        if (fade) {
            exBody.animate().cancel();
            exBody.setAlpha(0.22f);
            exBody.animate().alpha(1f).setDuration(115).setInterpolator(Motion.OUT).withLayer();
        }
    }

    private void bindExplain(BottomScreen.Explain e) {
        Context c = getContext();
        shownExplain = e;
        exBody.animate().cancel();
        exBody.setAlpha(1f);

        Drawable iconDr = pal.monoPeanutsIcon(c, e.icon);
        exIcon.setImageDrawable(iconDr);
        exIcon.setVisibility(iconDr != null ? View.VISIBLE : View.GONE);

        exTitle.setText(e.title);
        boolean hasPlace = e.place != null && !e.place.isEmpty();
        exPlace.setText(hasPlace ? e.place : "");
        exPlace.setVisibility(hasPlace ? View.VISIBLE : View.GONE);
        exFooterPlace.setText(hasPlace ? e.place : OnyxTheme.APP_NAME);

        exText.setText(e.text);
        exText.setVisibility(e.text == null || e.text.isEmpty() ? View.GONE : View.VISIBLE);

        boolean row = e.rows == null;
        exSwitchWrap.setVisibility(row && e.on != null ? View.VISIBLE : View.GONE);
        if (e.on != null) updateSwitchSeg(e.on);

        boolean now = row && e.on == null && e.value != null && e.value.length() > 0;
        exNowBox.setVisibility(now ? View.VISIBLE : View.GONE);
        if (now) exNow.setText(e.value);

        exChips.setVisibility(row && e.deflt != null ? View.VISIBLE : View.GONE);
        if (e.deflt != null) exDefault.setText("Default: " + e.deflt);

        bindKeys(e);

        exList.removeAllViews();
        exList.setVisibility(row ? View.GONE : View.VISIBLE);
        if (!row) {
            for (int i = 0; i < e.rows.size(); i++) {
                CharSequence[] r = e.rows.get(i);
                if (i == 0) exList.addView(pal.rule(c, false));
                LinearLayout line = PUi.row(c);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(PUi.dp(c, 4), PUi.dp(c, 10), PUi.dp(c, 4), PUi.dp(c, 10));

                TextView t = pal.text(c, r[0], 14.5f, pal.ink, false);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                line.addView(t, PUi.weight());

                if (r.length > 1 && r[1] != null && r[1].length() > 0) {
                    TextView v = pal.text(c, r[1], 13.5f, pal.ink2, false);
                    v.setSingleLine(true);
                    v.setEllipsize(TextUtils.TruncateAt.END);
                    v.setMaxWidth(PUi.dp(c, wide ? 320 : 180));
                    LinearLayout.LayoutParams vp = PUi.wrap();
                    vp.setMarginStart(PUi.dp(c, 14));
                    line.addView(v, vp);
                }
                exList.addView(line, PUi.fill());
                exList.addView(pal.rule(c, false));
            }
        }
    }

    void showLaunch(String titleId, String name, Bitmap icon, CharSequence step) {
        if (page == LAUNCH && titleId.equals(launchId)) return;
        launchId = titleId;
        start.bind(name, icon);
        start.status(step);
        start.quiet(false);
        setHint(false);
        TextView tile = start.tile();
        View info = start.info();
        boolean grow = page == CARD && shownCard != null && shownCard.titleId.equals(titleId) && Motion.on() && stage.isShown() && cardTile.isShown();
        if (!grow) {
            tile.setScaleX(1f); tile.setScaleY(1f); tile.setTranslationX(0f); tile.setTranslationY(0f); tile.setAlpha(1f);
            info.setAlpha(1f); info.setTranslationY(0f);
            switchTo(LAUNCH);
            start.setAnimating(active);
            return;
        }
        int[] from = new int[2];
        cardTile.getLocationInWindow(from);
        float fromW = cardTile.getWidth();
        long wait = LaunchLift.armed(titleId) ? Motion.FOCUS : 0;
        View out = pages[page];
        page = LAUNCH;
        out.animate().cancel();
        out.animate().alpha(0f).setStartDelay(wait).setDuration(Motion.EXIT).withLayer().withEndAction(() -> { if (page != CARD) { out.setVisibility(View.GONE); out.setAlpha(1f); } });
        start.animate().cancel();
        start.setAlpha(1f);
        start.setTranslationY(0f);
        start.setVisibility(View.VISIBLE);
        info.setAlpha(0f);
        tile.setAlpha(0f);
        tile.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                tile.getViewTreeObserver().removeOnPreDrawListener(this);
                int[] to = new int[2];
                tile.getLocationInWindow(to);
                float sc = tile.getWidth() > 0 ? fromW / tile.getWidth() : 1f;
                tile.setPivotX(0f); tile.setPivotY(0f);
                tile.setScaleX(sc); tile.setScaleY(sc);
                tile.setTranslationX(from[0] - to[0]); tile.setTranslationY(from[1] - to[1]);
                tile.setAlpha(1f);
                tile.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).setStartDelay(wait).setDuration(Motion.EMPHASIS).setInterpolator(Motion.OUT).withLayer();
                info.setTranslationY(PUi.dp(getContext(), 10));
                info.animate().alpha(1f).translationY(0f).setStartDelay(Motion.EXIT + wait).setDuration(Motion.ENTER).setInterpolator(Motion.OUT);
                start.setAnimating(active);
                return true;
            }
        });
    }

    private void switchTo(int next) {
        if (pages == null || next == page) return;
        if (next != CRACKED) Cracked.unlisten(crUpdate);
        if (page == SHOWCASE && next != SHOWCASE && showcase != null) showcase.stopAnimations();
        View in = pages[next];
        View out = page >= 0 ? pages[page] : null;
        if (page == LAUNCH && next != LAUNCH) start.setAnimating(false);
        page = next;
        final int gen = ++pageGen;
        boolean fade = (Motion.on() || next == LAUNCH && Motion.fades()) && stage.isShown();
        in.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (out != null) {
            out.animate().cancel();
            if (fade) out.animate().alpha(0f).setDuration(Motion.EXIT).withLayer().withEndAction(() -> {
                if (gen == pageGen && pages != null && pages[page] != out) { out.setVisibility(View.GONE); out.setAlpha(1f); }
            });
            else { out.setAlpha(1f); out.setVisibility(View.GONE); }
        }
        if (fade) {
            in.setAlpha(0f);
            float rise = next == SHOWCASE ? 0f : PUi.dp(getContext(), 6);
            in.setTranslationY(rise);
            in.animate().alpha(1f).translationY(0f).setDuration(Motion.ENTER).setInterpolator(Motion.OUT).withLayer();
        } else {
            in.setAlpha(1f);
            in.setTranslationY(0f);
        }
    }

    private void setHint(boolean on) {
        boolean show = on && tall;
        if (hint == null || hintOn == show) return;
        hintOn = show;
        hint.animate().cancel();
        if (show) {
            hint.setVisibility(View.VISIBLE);
            if (Motion.on() && stage.isShown()) { hint.setAlpha(0f); hint.animate().alpha(1f).setDuration(Motion.ENTER); } else hint.setAlpha(1f);
        } else if (Motion.on() && stage.isShown()) {
            hint.animate().alpha(0f).setDuration(Motion.EXIT).withEndAction(() -> hint.setVisibility(View.GONE));
        } else hint.setVisibility(View.GONE);
    }

    // ---- Pieces ----

    private static void swap(TextView t, CharSequence s) {
        if (TextUtils.equals(t.getText().toString(), s.toString())) return;
        t.animate().cancel();
        if (!Motion.on() || !t.isShown() || t.getText().length() == 0) { t.setText(s); t.setAlpha(1f); return; }
        t.animate().alpha(0f).setDuration(Motion.SNAP).withEndAction(() -> { t.setText(s); t.animate().alpha(1f).setDuration(Motion.FOCUS); });
    }

    private static void act(View v, Runnable r, boolean weighty) {
        if (r == null) return;
        Haptics.play(v, weighty ? Haptics.Word.HEAVY : Haptics.Word.CLICK);
        r.run();
    }

    private void stateMark(Context c, BottomScreen.Card k) {
        cardMark.removeAllViews();
        if (cardState.getParent() != null) ((ViewGroup) cardState.getParent()).removeView(cardState);
        if (k.kind == BottomScreen.Card.K_READY) {
            TextView ok = pal.text(c, "\u2713", 12, PUi.col(c, R.color.bn_on_leaf), true);
            ok.setGravity(Gravity.CENTER);
            ok.setBackground(PUi.round(pal.leaf, PUi.dp(c, 999), 0, 0));
            ok.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cardMark.addView(ok, new LinearLayout.LayoutParams(PUi.dp(c, 20), PUi.dp(c, 20)));
            cardState.setText(k.state);
            LinearLayout.LayoutParams lp = PUi.wrap();
            lp.leftMargin = PUi.dp(c, 8);
            cardMark.addView(cardState, lp);
        } else if (k.queued) {
            TextView pill = pal.text(c, k.state, 12, pal.ink2, true);
            pill.setSingleLine(true);
            pill.setBackground(pal.panelSurface(c, 4));
            pill.setPadding(PUi.dp(c, 10), PUi.dp(c, 4), PUi.dp(c, 10), PUi.dp(c, 4));
            cardMark.addView(pill, PUi.wrap());
        } else {
            boolean danger = k.kind == BottomScreen.Card.K_NO_PROFILE || !"Build needed".equals(k.state);
            TextView pill = pal.text(c, k.state, 12, danger ? pal.danger : pal.onCyan, true);
            pill.setSingleLine(true);
            pill.setBackground(PUi.round(danger ? pal.dangerTint : pal.cyan, PUi.dp(c, 4), 0, 0));
            pill.setPadding(PUi.dp(c, 10), PUi.dp(c, 4), PUi.dp(c, 10), PUi.dp(c, 4));
            cardMark.addView(pill, PUi.wrap());
        }
        cardMark.setContentDescription(k.state);
    }

    private static void setLine(TextView t, View row, CharSequence s) {
        boolean has = s != null && s.length() > 0;
        t.setText(has ? s : "");
        row.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    private static void setTile(TextView tile, String name, Bitmap icon) {
        String n = name == null ? "" : name.trim();
        tile.setText(n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT));
        PUi.tileIcon(tile, null);
        if (icon != null) PUi.tileIcon(tile, icon);
    }

    private LinearLayout stats(Context c) {
        LinearLayout row = PUi.row(c);
        String[] labels = {"TOTAL", "LAST RUN", "LAST PLAYED"};
        for (int i = 0; i < 3; i++) {
            LinearLayout t = column(c);
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setPadding(PUi.dp(c, 6), PUi.dp(c, 9), PUi.dp(c, 6), PUi.dp(c, 8));
            t.setBackground(PUi.round(pal.bg, PUi.dp(c, 4), pal.hairline, Math.max(1, PUi.dp(c, 1))));
            TextView v = pal.text(c, "", 16.5f, i == 0 ? pal.cyan : pal.ink, true);
            v.setFontFeatureSettings("tnum");
            v.setSingleLine(true);
            v.setGravity(Gravity.CENTER);
            statValue[i] = v;
            t.addView(v);
            TextView l = pal.text(c, labels[i], 10.5f, pal.ink2, false);
            l.setLetterSpacing(0.08f);
            l.setSingleLine(true);
            l.setGravity(Gravity.CENTER);
            PUi.add(t, l, 3);
            LinearLayout.LayoutParams lp = PUi.weight();
            if (i > 0) lp.leftMargin = PUi.dp(c, 8);
            row.addView(t, lp);
        }
        return row;
    }

    private static String playedShort(long at) {
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(at);
        int days = daysBetween(then, now);
        if (days <= 0) return "TODAY";
        if (days == 1) return "YESTERDAY";
        if (days < 7) return days + "D AGO";
        return new java.text.SimpleDateFormat("MMM d", Locale.US).format(new java.util.Date(at)).toUpperCase(Locale.US);
    }

    private static String played(long at) {
        if (at <= 0) return "";
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(at);
        int days = daysBetween(then, now);
        if (days <= 0) return "Last played today";
        if (days == 1) return "Last played yesterday";
        if (days < 7) return "Last played " + days + " days ago";
        return "Last played on " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date(at));
    }

    private static int daysBetween(Calendar a, Calendar b) {
        Calendar x = (Calendar) a.clone(), y = (Calendar) b.clone();
        for (Calendar k : new Calendar[] {x, y}) { k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); }
        return (int) Math.round((y.getTimeInMillis() - x.getTimeInMillis()) / 86_400_000d);
    }

    /** Crisp monochrome Dual-Screen companion badge (black in Light mode, white in Dark mode). */
    private View companionBadge(Context c) {
        DualScreenBadge.GlyphView g = new DualScreenBadge.GlyphView(c, pal.iconInk);
        g.setLayoutParams(new LinearLayout.LayoutParams(PUi.dp(c, 18), PUi.dp(c, 18)));
        return g;
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Face button: a letter cut out of a disc, or with a PlayStation pad its shape. */
    public static final class KeyGlyph extends Drawable {
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG), letter = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String key;
        private final int size;
        private final Rect bounds = new Rect();
        private final android.graphics.Path path = new android.graphics.Path();

        public KeyGlyph(Context c, String key, int ink, int cut) {
            this(c, key, ink, cut, 22);
        }

        public KeyGlyph(Context c, String key, int ink, int cut, int diameterDp) {
            this.key = PadGlyphs.shape(Pads.style(c), key);
            size = PUi.dp(c, diameterDp);
            disc.setColor(ink);
            letter.setColor(cut);
            letter.setTypeface(Typeface.create(OnyxTheme.switchFont(c), Typeface.BOLD));
            letter.setTextSize(PUi.dp(c, 12f * diameterDp / 22 * (this.key.length() > 1 && !isShape() ? 0.8f : 1f)));
            letter.setTextAlign(Paint.Align.CENTER);
            line.setColor(cut);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(PUi.dp(c, 1.8f * diameterDp / 22));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        private boolean isShape() { return key.equals("cross") || key.equals("circle") || key.equals("square") || key.equals("triangle"); }

        @Override public void draw(Canvas canvas) {
            Rect r = getBounds();
            float cx = r.exactCenterX(), cy = r.exactCenterY(), rad = Math.min(r.width(), r.height()) / 2f, s = rad * 0.42f;
            canvas.drawCircle(cx, cy, rad, disc);
            switch (key) {
                case "cross":
                    canvas.drawLine(cx - s, cy - s, cx + s, cy + s, line);
                    canvas.drawLine(cx - s, cy + s, cx + s, cy - s, line);
                    return;
                case "circle":
                    canvas.drawCircle(cx, cy, s * 1.05f, line);
                    return;
                case "square":
                    canvas.drawRect(cx - s * 0.9f, cy - s * 0.9f, cx + s * 0.9f, cy + s * 0.9f, line);
                    return;
                case "triangle":
                    path.rewind();
                    path.moveTo(cx, cy - s * 1.05f);
                    path.lineTo(cx + s * 1.1f, cy + s * 0.8f);
                    path.lineTo(cx - s * 1.1f, cy + s * 0.8f);
                    path.close();
                    canvas.drawPath(path, line);
                    return;
                default:
                    letter.getTextBounds(key, 0, key.length(), bounds);
                    canvas.drawText(key, cx, cy - bounds.exactCenterY(), letter);
            }
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { disc.setAlpha(alpha); letter.setAlpha(alpha); line.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { disc.setColorFilter(cf); letter.setColorFilter(cf); line.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Caps its child's width */
    private static final class MaxWidth extends FrameLayout {
        private final int max;
        MaxWidth(Context c, int max, View child) {
            super(c);
            this.max = max;
            addView(child, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        @Override protected void onMeasure(int w, int h) {
            int size = MeasureSpec.getSize(w);
            if (size > max) w = MeasureSpec.makeMeasureSpec(max, MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? MeasureSpec.AT_MOST : MeasureSpec.getMode(w));
            super.onMeasure(w, h);
        }
    }
}

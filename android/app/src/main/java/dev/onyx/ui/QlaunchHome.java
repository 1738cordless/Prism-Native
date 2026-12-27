package dev.onyx.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.nxnative.android.R;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;
import dev.peanuts.users.UserFace;
import dev.peanuts.users.UserPictures;
import dev.peanuts.users.UsersPort;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Pixel-accurate Nintendo Switch qlaunch Home Menu for Onyx Native.
 * Authentic Horizon OS Basic Black (#2D2D2D) & Basic White (#EBEBEB), true immersive fullscreen
 * with RoundedCorner-safe margins, crisp Wi-Fi/clock/battery status cluster, horizontal-gliding
 * marquee game title, pixel-aligned square game covers with smooth breathing Switch aqua-cyan
 * cursor, subtle Switch cloud-download badge for build-needed titles, far-right All Software
 * circular button, exact 6-icon Switch applet dock, and bottom hairline + controller prompts.
 */
public final class QlaunchHome {
    private QlaunchHome() {}

    /** Tag placed on qlaunch focusables so PadFocus does not overlay a mismatched second ring. */
    public static final String OWN_FOCUS_TAG = "qlaunch_own_focus";

    /** Smooth Horizon OS cubic-out motion curve. */
    private static final PathInterpolator SWITCH_EASE = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f);

    /** Active Y / Start Options action, B Back action, and L1 / R1 shoulder actions for the currently mounted Qlaunch screen. */
    private static Runnable activeOptionsAction;
    private static Runnable activeBackAction;
    private static Runnable activeL1Action;
    private static Runnable activeR1Action;
    private static java.util.function.BiConsumer<String, Integer> activeBuildProgressUpdater;
    private static java.util.function.BiConsumer<String, Bitmap> activeCoverUpdater;
    private static Runnable activeProfileRefresher;
    private static boolean pendingEntranceFade = false;
    private static String pendingReturnTarget = null;
    private static int savedCarouselScrollX = -1;
    private static View activeHomeSelection;

    public static void requestEntranceFade() { pendingEntranceFade = true; }
    public static void requestEntranceFade(String returnTarget) {
        pendingEntranceFade = true;
        pendingReturnTarget = returnTarget;
    }
    public static View activeSelectedTile() { return activeHomeSelection; }

    /** Refreshes the top-left profile avatar circles in place (no focus or scroll reset) after editing a user icon. */
    public static void refreshProfileAvatars() {
        UserFace.clearCache();
        Runnable r = activeProfileRefresher;
        if (r != null) r.run();
    }

    /** True fullscreen physical display bounds (includes areas hidden under immersive system bars). */
    public static Rect fullDisplayBounds(Activity a) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            return a.getWindowManager().getMaximumWindowMetrics().getBounds();
        }
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        a.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        return new Rect(0, 0, dm.widthPixels, dm.heightPixels);
    }

    public static void updateBuildProgress(String titleId, int percent) {
        java.util.function.BiConsumer<String, Integer> u = activeBuildProgressUpdater;
        if (u != null && titleId != null) u.accept(titleId, percent);
    }

    /** Updates a live Home cover tile in place immediately after Cover Art is changed in Game Options. */
    public static void updateCover(String titleId, Bitmap b) {
        java.util.function.BiConsumer<String, Bitmap> u = activeCoverUpdater;
        if (u != null && titleId != null) u.accept(titleId, b);
    }

    public static void setActiveOptionsAction(Runnable r) { activeOptionsAction = r; }
    public static void setActiveBackAction(Runnable r) { activeBackAction = r; }

    public static void setActiveShoulderActions(Runnable l1, Runnable r1) {
        activeL1Action = l1;
        activeR1Action = r1;
    }

    public static boolean handleOptionsKey() {
        if (activeOptionsAction == null) return false;
        activeOptionsAction.run();
        return true;
    }

    public static boolean handleBackKey() {
        Runnable back = activeBackAction;
        if (back == null) return false;
        back.run();
        return true;
    }

    public static boolean handleShoulderKey(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_L1 && activeL1Action != null) {
            activeL1Action.run();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_R1 && activeR1Action != null) {
            activeR1Action.run();
            return true;
        }
        return false;
    }

    /** Immutable descriptor for one software tile in Switch Home or All Software. */
    public static final class Item {
        public final String titleId, name, statusTag, actionLabel;
        public final int statusColor, buildPercent;
        public final boolean ready, building, supported;
        public Bitmap icon;
        public final Runnable onStart, onOptions;

        public Item(String titleId, String name, String statusTag, int statusColor, String actionLabel,
                    boolean ready, boolean building, int buildPercent, boolean supported, Bitmap icon,
                    Runnable onStart, Runnable onOptions) {
            this.titleId = titleId;
            this.name = name;
            this.statusTag = statusTag;
            this.statusColor = statusColor;
            this.actionLabel = actionLabel;
            this.ready = ready;
            this.building = building;
            this.buildPercent = buildPercent;
            this.supported = supported;
            this.icon = icon;
            this.onStart = onStart;
            this.onOptions = onOptions;
        }
    }

    /** Actions wired from Library / MainActivity into the Switch Home screen. */
    public static final class Callbacks {
        public final Runnable onAllSoftware;
        public final Runnable onSupported;
        public final Runnable onBuildQueue;
        public final Runnable onControllers;
        public final Runnable onSettings;
        public final Runnable onFind;
        public final Runnable onSleepOrFaq;
        public final Runnable onUser;
        public final boolean hasBuilding;
        public final int totalAllCount, supportedCount;

        public Callbacks(Runnable onAllSoftware, Runnable onSupported, Runnable onBuildQueue,
                         Runnable onControllers, Runnable onSettings, Runnable onFind,
                         Runnable onSleepOrFaq, Runnable onUser,
                         boolean hasBuilding, int totalAllCount, int supportedCount) {
            this.onAllSoftware = onAllSoftware;
            this.onSupported = onSupported;
            this.onBuildQueue = onBuildQueue;
            this.onControllers = onControllers;
            this.onSettings = onSettings;
            this.onFind = onFind;
            this.onSleepOrFaq = onSleepOrFaq;
            this.onUser = onUser;
            this.hasBuilding = hasBuilding;
            this.totalAllCount = totalAllCount;
            this.supportedCount = supportedCount;
        }
    }

    private static String lastSelectedId = "";

    /** Computes safe horizontal clearance for physical rounded screen corners (API 31+) so top-right Wi-Fi/battery never clip. */
    static int safeCornerInsetPx(WindowInsets in, int extraPx) {
        if (in == null) return 0;
        int maxR = 0;
        try {
            int[] pos = {
                    RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
                    RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT
            };
            for (int p : pos) {
                RoundedCorner rc = in.getRoundedCorner(p);
                if (rc != null && rc.getRadius() > maxR) maxR = rc.getRadius();
            }
        } catch (Throwable ignored) {}
        return maxR > 0 ? Math.round(maxR * 0.65f) + extraPx : 0;
    }

    /** Shared exact Switch palette (Basic Black / Basic White, or OLED Pure) with guaranteed Light & Dark contrast. */
    static final class Palette {
        final boolean dark;
        final int bg, fg, fg2, cyan, cyanBright, onCyan, hairline, footerRule, emptySlot, emptyRim, circleFill, circleRim;

        Palette(Context c) {
            dark = OnyxTheme.dark(c);
            boolean oled = OnyxTheme.style(c) == OnyxTheme.Style.OLED;
            bg = oled ? (dark ? 0xFF000000 : 0xFFFFFFFF) : (dark ? 0xFF2D2D2D : 0xFFEBEBEB);
            fg = dark ? 0xFFFFFFFF : 0xFF222428;
            fg2 = dark ? 0xFFB8BCC4 : 0xFF5A5E66;
            OnyxTheme.Accent acEnum = OnyxTheme.accent(c);
            int ac = OnyxTheme.accentColor(c);
            // Exact Nintendo Switch Horizon OS selection cyan:
            // Basic Black (#2D2D2D) pulses #15C8D4 -> #7BFFF4; Basic White (#EBEBEB) pulses #009DD9 -> #42E6FF
            cyan = (acEnum == OnyxTheme.Accent.CYAN) ? (dark ? 0xFF15C8D4 : 0xFF009DD9) : ac;
            if (acEnum == OnyxTheme.Accent.MONOCHROME) {
                cyanBright = dark ? 0xFFB8C4D4 : 0xFF475569;
            } else if (acEnum == OnyxTheme.Accent.CYAN) {
                cyanBright = dark ? 0xFF8CFFF6 : 0xFF68FFF2;
            } else {
                cyanBright = dark ? blend(ac, 0xFFFFFFFF, 0.45f) : blend(ac, 0xFF000000, 0.25f);
            }
            onCyan = OnyxTheme.onAccent(c);
            hairline = dark ? 0xFF555555 : 0xFFBCBEC4;
            // Crisp architectural Switch OS footer rule under the dock icons (matched to reference screen-20261129-002724)
            footerRule = dark ? 0xFFAEAEAE : 0xFF3E3E3E;
            emptySlot = oled ? (dark ? 0xFF14161C : 0xFFE6E8EC) : (dark ? 0xFF363636 : 0xFFE5E5E5);
            emptyRim = dark ? 0xFF474A52 : 0xFFFFFFFF;
            circleFill = oled ? (dark ? 0xFF1C2028 : 0xFFFFFFFF) : (dark ? 0xFF454545 : 0xFFFFFFFF);
            circleRim = dark ? 0xFF54575F : 0x18000000;
        }

        private static int blend(int c1, int c2, float f) {
            int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f);
            int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f);
            int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f);
            return Color.rgb(Math.max(0, Math.min(255, r)), Math.max(0, Math.min(255, g)), Math.max(0, Math.min(255, b)));
        }
    }

    /** Builds the complete pixel-accurate Nintendo Switch qlaunch Home screen. */
    public static View build(Activity a, List<Item> homeItems, Callbacks cb, Map<String, ImageView> iconViewsOut) {
        Palette pal = new Palette(a);
        Rect fullBounds = fullDisplayBounds(a);
        int fullW = Math.max(1, fullBounds.width());
        int fullH = Math.max(1, fullBounds.height());
        float density = Math.max(1f, a.getResources().getDisplayMetrics().density);
        boolean landscape = fullW > fullH;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Content above the bottom Switch footer fades cleanly on screen transitions while the footer stays rock-solid (1:1 Switch OS).
        LinearLayout bodyContent = new LinearLayout(a);
        bodyContent.setOrientation(LinearLayout.VERTICAL);
        bodyContent.setClipChildren(false);
        bodyContent.setClipToPadding(false);
        root.addView(bodyContent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final java.util.List<PulsingFrameDrawable> allFrames = new java.util.ArrayList<>();
        final TextView[] footerStartText = new TextView[1];
        final View[] footerOptWrap = new View[1];
        final Runnable[] currentPrimaryAction = { cb.onSettings };
        final Runnable[] currentOptionsAction = { null };
        final TextView[] dockHoverLabel = new TextView[1];
        final SwitchMotion.FocusOverlay focusOverlay = new SwitchMotion.FocusOverlay(a, pal.cyan, pal.cyanBright);
        final float tileCornerPx = PUi.dp(a, 2.5f);
        final float circleInsetPx = PUi.dp(a, 2.0f);

        // ---- 1. TOP BAR: Real Switch User Profile Avatars (left) + Clock, Wi-Fi, Battery (right) ----
        LinearLayout topArea = new LinearLayout(a);
        topArea.setOrientation(LinearLayout.VERTICAL);
        topArea.setClipChildren(false);
        topArea.setClipToPadding(false);

        LinearLayout topBar = PUi.row(a);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setClipChildren(false);
        topBar.setClipToPadding(false);

        LinearLayout profilesRow = PUi.row(a);
        profilesRow.setGravity(Gravity.CENTER_VERTICAL);
        profilesRow.setClipChildren(false);
        profilesRow.setClipToPadding(false);
        // Prevent Android's initial focus sweep from briefly landing on the top-left profile avatar on mount/refresh
        profilesRow.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        topBar.addView(profilesRow, PUi.wrap());

        TextView profilePageLabel = new TextView(a);
        profilePageLabel.setTextSize(landscape ? 14 : 13);
        profilePageLabel.setTextColor(pal.cyan);
        profilePageLabel.setTypeface(OnyxTheme.switchFont(a));
        profilePageLabel.setSingleLine(true);
        profilePageLabel.setPadding(PUi.dp(a, 4), PUi.dp(a, 2), 0, 0);
        profilePageLabel.setVisibility(View.INVISIBLE);

        View topSpacer = new View(a);
        topBar.addView(topSpacer, new LinearLayout.LayoutParams(0, 1, 1));

        topBar.addView(buildSystemStatus(a, pal), PUi.wrap());
        topArea.addView(topBar, PUi.fill());
        topArea.addView(profilePageLabel, PUi.wrap());
        bodyContent.addView(topArea, PUi.fill());

        // ---- 2. CENTER STAGE: Horizontal-Gliding Marquee Title + Full-Bleed Square Software Carousel ----
        LinearLayout center = new LinearLayout(a);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_VERTICAL);
        center.setClipChildren(false);
        center.setClipToPadding(false);

        // Floating title track: smoothly glides horizontally over the selected game tile AND marquees long titles!
        FrameLayout titleTrack = new FrameLayout(a);
        titleTrack.setClipChildren(true);
        titleTrack.setPadding(PUi.dp(a, 16), 0, PUi.dp(a, 16), PUi.dp(a, 6));

        LinearLayout titleCluster = PUi.row(a);
        titleCluster.setGravity(Gravity.CENTER_VERTICAL);

        CloudDownloadGlyph titleCloud = new CloudDownloadGlyph(a, pal.cyan);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(PUi.dp(a, 20), PUi.dp(a, 18));
        tclp.setMarginEnd(PUi.dp(a, 8));
        titleCloud.setVisibility(View.GONE);
        titleCluster.addView(titleCloud, tclp);

        SwitchMarqueeTitleView titleTv = new SwitchMarqueeTitleView(a, pal.cyan, OnyxTheme.switchFont(a), landscape ? 21 : 19);
        titleCluster.addView(titleTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView titleSub = new TextView(a);
        titleSub.setTextSize(12);
        titleSub.setTextColor(pal.fg2);
        titleSub.setTypeface(Typeface.create(Typeface.SANS_SERIF, 400, false));
        titleSub.setSingleLine(true);
        titleSub.setVisibility(View.GONE);
        LinearLayout.LayoutParams tslp = PUi.wrap();
        tslp.setMarginStart(PUi.dp(a, 10));
        titleCluster.addView(titleSub, tslp);

        // Outgoing ghost title (cross-fades out right over the previously focused tile, 1:1 Switch Home end_06.jpg!)
        TextView ghostTitle = new TextView(a);
        ghostTitle.setTextSize(landscape ? 21 : 19);
        ghostTitle.setTextColor(pal.cyan);
        ghostTitle.setTypeface(OnyxTheme.switchFont(a));
        ghostTitle.setSingleLine(true);
        ghostTitle.setEllipsize(TextUtils.TruncateAt.END);
        ghostTitle.setAlpha(0f);
        titleTrack.addView(ghostTitle, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        titleTrack.addView(titleCluster, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titleCluster.setAlpha(0f);   // stays hidden until first layout places it cleanly over tile 0 (zero first-launch teleport!)
        center.addView(titleTrack, PUi.fill());

        // Horizontal Software Row (full-bleed edge-to-edge like real Switch Home; smooth 150ms Switch animator drives scrollX)
        HorizontalScrollView hsv = new HorizontalScrollView(a) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) { return 0; }
        };
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFocusable(false);
        hsv.setFocusableInTouchMode(false);
        hsv.setSmoothScrollingEnabled(true);
        hsv.setClipChildren(true);
        hsv.setClipToPadding(true);
        final SwitchMotion.SmoothScroller homeScroller = new SwitchMotion.SmoothScroller(hsv);

        // Exact 1:1 Switch Home cover geometry from full physical display height (384 px art, 21 px inter-cover gap on 1080p)
        int tilePx = landscape
                ? QlaunchHomeGeometry.landscapeCoverEdge(fullH)
                : Math.round(Math.min(PUi.dp(a, 168), Math.max(PUi.dp(a, 134), fullW * 0.41f)));
        int slotPad = landscape ? Math.max(4, Math.round(fullH * 0.0097f)) : PUi.dp(a, 5.2f);
        float focusFrameTotalPx = Math.max(2.5f, 2.9f * density) + Math.max(2.0f, 2.3f * density);
        final float tileFocusInsetPx = landscape ? (slotPad - focusFrameTotalPx) : 0f;
        int tileGapPx = landscape ? 0 : PUi.dp(a, 8);

        LinearLayout strip = new LinearLayout(a);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        int stripSidePad = landscape
                ? Math.max(PUi.dp(a, 32), Math.round(fullW * 0.080f) - slotPad)
                : PUi.dp(a, 20);
        strip.setPadding(stripSidePad, PUi.dp(a, 12), stripSidePad, PUi.dp(a, 14));

        final int[] selIdx = {0};
        final boolean[] focusFeedbackReady = {false};
        if (!lastSelectedId.isEmpty()) {
            for (int i = 0; i < homeItems.size(); i++) {
                if (lastSelectedId.equals(homeItems.get(i).titleId)) { selIdx[0] = i; break; }
            }
        }

        final PulsingFrameDrawable[] tileFrames = new PulsingFrameDrawable[homeItems.size()];
        final View[] tileSlots = new View[homeItems.size()];
        final View[] carouselSelection = {null};
        final boolean[] suppressNextNavSound = {false};
        final FrameLayout[] allSlotRef = {null};

        final View[] captionAnchor = {null};
        final View[] ghostAnchor = {null};
        final String[] captionText = {""};
        java.util.function.IntSupplier estClusterWidth = () -> {
            int trackW = titleTrack.getWidth();
            int inset = titleTrack.getPaddingLeft();
            int maxTitleW = trackW > 0
                    ? Math.max(1, Math.min(trackW - 2 * inset, Math.max((int) (tilePx * 1.65f), PUi.dp(a, 240))))
                    : Math.max((int) (tilePx * 1.65f), PUi.dp(a, 240));
            int w = titleTv.desiredWidth();
            if (titleCloud.getVisibility() == View.VISIBLE) w += PUi.dp(a, 28);
            if (titleSub.getVisibility() == View.VISIBLE && titleSub.getText() != null) {
                w += PUi.dp(a, 10) + (int) Math.ceil(titleSub.getPaint().measureText(titleSub.getText().toString()));
            }
            return Math.min(maxTitleW, w);
        };
        final boolean[] captionPlacedOnce = {false};
        Runnable placeCaptions = () -> {
            int width = titleTrack.getWidth();
            int scroll = hsv.getScrollX();
            int inset = titleTrack.getPaddingLeft();
            if (width <= 0) return;
            View anchor = captionAnchor[0];
            if (anchor != null) {
                int cw = titleCluster.isLayoutRequested() ? estClusterWidth.getAsInt() : titleCluster.getMeasuredWidth();
                if (cw <= 0) cw = estClusterWidth.getAsInt();
                float x = QlaunchHomeGeometry.captionX(anchor.getLeft(), anchor.getWidth(), scroll,
                        width, inset, cw);
                titleCluster.setTranslationX(x - titleCluster.getLeft());
                if (!captionPlacedOnce[0]) {
                    captionPlacedOnce[0] = true;
                    titleCluster.setAlpha(1f);
                }
            }
        };
        hsv.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            savedCarouselScrollX = x;
            focusOverlay.syncPosition();
            placeCaptions.run();
        });
        titleCluster.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeCaptions.run());
        ghostTitle.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeCaptions.run());

        Runnable hideCarouselCaption = () -> {
            captionAnchor[0] = null;
            ghostAnchor[0] = null;
            captionText[0] = "";
            titleCluster.animate().cancel();
            ghostTitle.animate().cancel();
            titleCluster.setAlpha(0f);
            ghostTitle.setAlpha(0f);
            titleTv.setText(""); // stop the marquee while the title is hidden
        };

        final boolean[] lastGlideScrolled = {false};
        final int[] captionAnimGen = {0};
        java.util.function.BiConsumer<View, Boolean> glideTitleAndScroll = (targetView, animate) -> {
            lastGlideScrolled[0] = false;
            if (targetView == null) return;
            carouselSelection[0] = targetView;
            activeHomeSelection = targetView;
            int vw = hsv.getWidth();
            if (vw <= 0) return;
            // A new selection owns the scroller, including when it is already in view.
            int maxScroll = Math.max(0, strip.getWidth() - vw);
            int curScroll = hsv.getScrollX();
            // 1:1 Nintendo Switch Home deadzone scrolling (measured 60fps from Switch video):
            // Keep all 4 visible tiles completely stationary while stepping left/right across them,
            // and glide cleanly by 1 tile only when stepping onto a clipped neighbor at the edge!
            int edgePad = landscape ? Math.round(fullW * 0.068f) : PUi.dp(a, 14);
            int rightPeek = landscape ? Math.round(fullW * 0.065f) : PUi.dp(a, 14);
            int desiredScroll = curScroll;
            if (targetView.getLeft() < curScroll + edgePad) {
                desiredScroll = Math.max(0, targetView.getLeft() - edgePad);
            } else if (targetView.getRight() > curScroll + vw - rightPeek) {
                desiredScroll = Math.min(maxScroll, targetView.getRight() - vw + rightPeek);
            }
            if (!animate || desiredScroll == curScroll) {
                homeScroller.cancel();
            }
            lastGlideScrolled[0] = Math.abs(desiredScroll - curScroll) > 4;
            // Cross-fade above the covers' live positions with synchronous X placement (zero 1-frame jump or ghost race).
            int trackW = titleTrack.getWidth();
            if (trackW > 0) {
                int inset = titleTrack.getPaddingLeft();
                int maxTitleW = Math.max(1, Math.min(trackW - 2 * inset,
                        Math.max((int) (tilePx * 1.65f), PUi.dp(a, 240))));
                titleTv.setMaxWindowWidth(maxTitleW);
                // Compute caption width purely from paint metrics (never call view.measure() on an attached view mid-frame!)
                int estClusterW = titleTv.desiredWidth();
                if (titleCloud.getVisibility() == View.VISIBLE) estClusterW += PUi.dp(a, 28);
                if (titleSub.getVisibility() == View.VISIBLE && titleSub.getText() != null) {
                    estClusterW += PUi.dp(a, 10) + (int) Math.ceil(titleSub.getPaint().measureText(titleSub.getText().toString()));
                }
                estClusterW = Math.min(maxTitleW, estClusterW);
                String curText = titleTv.getText();
                boolean changed = captionAnchor[0] != targetView || !captionText[0].equals(curText);
                final int gen = ++captionAnimGen[0];
                // Never overlap an outgoing ghost title over the incoming title: adjacent titles are wider than 1 tile
                // and cross-fading both at once causes letters to collide and look scrambled.
                ghostTitle.animate().cancel();
                ghostAnchor[0] = null;
                ghostTitle.setAlpha(0f);
                ghostTitle.setVisibility(View.GONE);
                captionAnchor[0] = targetView;
                captionText[0] = curText;
                // Position synchronously BEFORE fade-in so the new title never flashes at the old X position!
                float nx = QlaunchHomeGeometry.captionX(targetView.getLeft(), targetView.getWidth(), curScroll,
                        trackW, inset, estClusterW);
                titleCluster.setTranslationX(nx - titleCluster.getLeft());
                if (animate && changed) {
                    titleCluster.animate().cancel();
                    titleCluster.setAlpha(0f);
                    titleCluster.animate().alpha(1f).setDuration(85).setInterpolator(SWITCH_EASE).start();
                } else if (!animate) {
                    titleCluster.animate().cancel();
                    titleCluster.setAlpha(1f);
                }
            }
            if (animate && desiredScroll != curScroll) {
                int dist = Math.abs(desiredScroll - curScroll);
                homeScroller.glideTo(desiredScroll, dist > tilePx * 2 ? 15.5f : 22f);
            } else if (desiredScroll != curScroll) {
                homeScroller.snapTo(desiredScroll);
            }
            placeCaptions.run();
        };

        Runnable clearAllHighlights = () -> {
            for (PulsingFrameDrawable f : allFrames) f.setActive(false);
            profilePageLabel.setVisibility(View.INVISIBLE);
            if (dockHoverLabel[0] != null) dockHoverLabel[0].setText("");
        };

        final Map<String, Integer> liveBuildPct = new java.util.HashMap<>();
        for (Item it : homeItems) if (it.building) liveBuildPct.put(it.titleId, it.buildPercent);

        Runnable selectGame = () -> {
            clearAllHighlights.run();
            if (homeItems.isEmpty()) {
                titleCloud.setVisibility(View.GONE);
                titleTv.setText("All Software");
                titleSub.setText("Add games in Settings › Library");
                titleSub.setVisibility(View.VISIBLE);
                titleCluster.setTranslationX(0f);
                if (footerStartText[0] != null) footerStartText[0].setText("Open");
                if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                currentPrimaryAction[0] = cb.onAllSoftware;
                currentOptionsAction[0] = null;
                dev.peanuts.ui.BottomScreen.clearHover(a);
                return;
            }
            int idx = Math.max(0, Math.min(homeItems.size() - 1, selIdx[0]));
            selIdx[0] = idx;
            tileFrames[idx].setActive(true);
            focusOverlay.focusTo(tileSlots[idx], false, tileCornerPx, tileFocusInsetPx, focusFeedbackReady[0]);
            Item cur = homeItems.get(idx);
            lastSelectedId = cur.titleId;

            boolean needsBuild = !cur.ready && !cur.building && cur.supported;
            titleCloud.setVisibility(needsBuild ? View.VISIBLE : View.GONE);
            titleTv.setText(cur.name);

            int livePct = cur.buildPercent;
            if (cur.building) {
                Integer p = liveBuildPct.get(cur.titleId);
                livePct = p != null ? p : cur.buildPercent;
                titleSub.setText(livePct > 0 ? "Building · " + livePct + "%" : "Building…");
                titleSub.setVisibility(View.VISIBLE);
            } else if (needsBuild) {
                titleSub.setText("Build needed");
                titleSub.setVisibility(View.VISIBLE);
            } else {
                titleSub.setVisibility(View.GONE);
            }
            if (footerStartText[0] != null) footerStartText[0].setText(cur.actionLabel);
            if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.VISIBLE);
            currentPrimaryAction[0] = cur.onStart;
            currentOptionsAction[0] = cur.onOptions;
            activeOptionsAction = cur.onOptions;
            dev.peanuts.ui.BottomScreen.hoverGame(a, cur.titleId, cur.name, cur.icon,
                    cur.actionLabel, cur.statusTag, cur.ready, cur.building, livePct, cur.supported,
                    cur.onStart, cur.onOptions);
        };

        final java.util.function.BiConsumer<String, Integer> buildProgressHook = (tid, pct) -> {
            liveBuildPct.put(tid, pct);
            dev.peanuts.ui.BottomScreen.hoverBuildProgress(tid, pct);
            if (!root.isAttachedToWindow() || homeItems.isEmpty()) return;
            int idx = Math.max(0, Math.min(homeItems.size() - 1, selIdx[0]));
            Item cur = homeItems.get(idx);
            if (cur.building && cur.titleId.equalsIgnoreCase(tid) && tileFrames[idx].isActive()) {
                titleSub.setText(pct > 0 ? "Building · " + pct + "%" : "Building…");
            }
        };

        // Populate top-left real Switch User Profile circles (compact, tight white rim & exact Horizon OS spacing)
        List<UsersPort.User> users = UsersPort.list(a);
        String activeUid = UsersPort.defaultUid(a);
        int avSizeDp = landscape ? Math.max(28, Math.min(40, Math.round((fullH * 0.080f) / density))) : 34;
        int avSizePx = PUi.dp(a, avSizeDp);
        int avShadowPad = PUi.dp(a, 3);
        int avRingPad = PUi.dp(a, 3);
        int maxShownUsers = Math.min(users.size(), 6);
        final List<FrameLayout> profileDiscs = new java.util.ArrayList<>();
        final List<String> profileUids = new java.util.ArrayList<>();
        final List<String> profileNames = new java.util.ArrayList<>();
        for (int ui = 0; ui < maxShownUsers; ui++) {
            final UsersPort.User u = users.get(ui);
            final boolean isActive = u.uid.equals(activeUid) || (ui == 0 && activeUid == null);
            FrameLayout uSlot = new FrameLayout(a);
            uSlot.setPadding(avRingPad, avRingPad, avRingPad, avRingPad);
            uSlot.setClipChildren(false);
            uSlot.setClipToPadding(false);
            uSlot.setTag(OWN_FOCUS_TAG);
            uSlot.setFocusable(true);
            uSlot.setClickable(true);
            uSlot.setDefaultFocusHighlightEnabled(false);
            uSlot.setContentDescription(u.name + "'s Page" + (isActive ? " (active)" : ""));
            PulsingFrameDrawable uBorder = new PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, true);
            allFrames.add(uBorder);
            uSlot.setForeground(uBorder);

            FrameLayout uDisc = new FrameLayout(a);
            uDisc.setBackground(new SoftCircleDrawable(a, 0xFFFFFFFF, pal.dark ? 0x44FFFFFF : 0x20000000, pal.dark, avShadowPad, 1f));
            int rimInset = avShadowPad + PUi.dp(a, 2);
            uDisc.setPadding(rimInset, rimInset, rimInset, rimInset);
            FrameLayout face = UserFace.box(a, u.name, UserPictures.of(a.getFilesDir(), u.uid, ui), avSizeDp, avSizeDp / 2, false);
            uDisc.addView(face, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            profileDiscs.add(uDisc);
            profileUids.add(u.uid);
            profileNames.add(u.name);
            uSlot.addView(uDisc, new FrameLayout.LayoutParams(avSizePx + rimInset * 2, avSizePx + rimInset * 2));
            addPressBounce(uSlot);

            uSlot.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    clearAllHighlights.run();
                    uBorder.setActive(true);
                    focusOverlay.focusTo(v, true, 0f, circleInsetPx, focusFeedbackReady[0]);
                    hideCarouselCaption.run();
                    profilePageLabel.setText(u.name + "'s Page");
                    profilePageLabel.setVisibility(View.VISIBLE);
                    if (footerStartText[0] != null) footerStartText[0].setText("OK");
                    if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                    currentPrimaryAction[0] = () -> {
                        if (!isActive && users.size() > 1) {
                            UsersPort.setDefault(a, u.uid);
                            android.widget.Toast.makeText(a, "Switched to " + u.name, android.widget.Toast.LENGTH_SHORT).show();
                            a.recreate();
                        } else if (cb.onUser != null) {
                            cb.onUser.run();
                        }
                    };
                    currentOptionsAction[0] = null;
                    activeOptionsAction = null;
                    dev.peanuts.ui.BottomScreen.hoverContext(a, u.name + "'s Page",
                            isActive ? "Active user profile. View play activity, avatar, and saved data."
                                    : "Switch active user profile to " + u.name + ".", "user");
                    if (focusFeedbackReady[0]) {
                        OnyxSounds.playDock(a);
                        Haptics.play(v, Haptics.Word.TICK);
                    }
                }
            });
            uSlot.setOnClickListener(v -> {
                Haptics.play(v, Haptics.Word.CLICK);
                if (!isActive && users.size() > 1) {
                    UsersPort.setDefault(a, u.uid);
                    android.widget.Toast.makeText(a, "Switched to " + u.name, android.widget.Toast.LENGTH_SHORT).show();
                    a.recreate();
                } else if (cb.onUser != null) {
                    cb.onUser.run();
                }
            });
            LinearLayout.LayoutParams ulp = PUi.wrap();
            if (ui > 0) ulp.setMarginStart(PUi.dp(a, 4));
            profilesRow.addView(uSlot, ulp);
        }
        final java.lang.ref.WeakReference<Activity> profActRef = new java.lang.ref.WeakReference<>(a);
        activeProfileRefresher = () -> {
            Activity act = profActRef.get();
            if (act == null || act.isFinishing() || !profilesRow.isAttachedToWindow()) return;
            List<UsersPort.User> latest = UsersPort.list(act);
            for (int i = 0; i < profileDiscs.size(); i++) {
                FrameLayout disc = profileDiscs.get(i);
                String uid = profileUids.get(i);
                String nm = profileNames.get(i);
                for (UsersPort.User lu : latest) if (lu.uid.equals(uid)) { nm = lu.name; break; }
                disc.removeAllViews();
                FrameLayout freshFace = UserFace.box(act, nm, UserPictures.of(act.getFilesDir(), uid, i), avSizeDp, avSizeDp / 2, false);
                disc.addView(freshFace, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        };

        for (int i = 0; i < homeItems.size(); i++) {
            final int idx = i;
            final Item item = homeItems.get(i);
            TileHolder th = buildSoftwareTile(a, item, tilePx, slotPad, pal, iconViewsOut);
            th.slot.setId(View.generateViewId());
            tileFrames[i] = th.border;
            tileSlots[i] = th.slot;
            allFrames.add(th.border);
            addPressBounce(th.slot);

            th.slot.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    boolean changed = selIdx[0] != idx || !th.border.isActive();
                    selIdx[0] = idx;
                    selectGame.run();
                    glideTitleAndScroll.accept(v, true);
                    if (focusFeedbackReady[0] && changed) {
                        if (suppressNextNavSound[0]) {
                            suppressNextNavSound[0] = false;
                        } else if (lastGlideScrolled[0]) {
                            OnyxSounds.playNavScroll(a);
                        } else {
                            OnyxSounds.playNav(a);
                        }
                        Haptics.play(v, Haptics.Word.TICK);
                    }
                }
            });
            th.slot.setOnClickListener(v -> {
                if (selIdx[0] != idx || !th.border.isActive()) {
                    selIdx[0] = idx;
                    selectGame.run();
                    glideTitleAndScroll.accept(v, true);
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
                selectGame.run();
                glideTitleAndScroll.accept(v, true);
                Haptics.play(v, Haptics.Word.HEAVY);
                if (item.onOptions != null) item.onOptions.run();
                return true;
            });
            th.slot.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT && idx == 0 && allSlotRef[0] != null) {
                        // 1:1 Nintendo Switch Home edge behavior:
                        // Holding Left stops cleanly at Game #0; releasing and tapping Left wraps to All Software!
                        if (ev.getRepeatCount() == 0) {
                            suppressNextNavSound[0] = true;
                            OnyxSounds.playWrap(a);
                            allSlotRef[0].requestFocus();
                        }
                        return true;
                    }
                    if (ev.getRepeatCount() == 0 && (code == KeyEvent.KEYCODE_BUTTON_Y || code == KeyEvent.KEYCODE_BUTTON_START)) {
                        Haptics.play(v, Haptics.Word.HEAVY);
                        if (item.onOptions != null) item.onOptions.run();
                        return true;
                    }
                }
                return false;
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(tileGapPx);
            strip.addView(th.slot, lp);
        }

        // Authentic Switch empty matte slots if fewer than 6 supported games
        int emptySlots = Math.max(0, 6 - homeItems.size());
        for (int e = 0; e < emptySlots; e++) {
            FrameLayout emptyWrap = new FrameLayout(a);
            emptyWrap.setPadding(slotPad, slotPad, slotPad, slotPad);
            View empty = new View(a);
            empty.setBackground(PUi.round(pal.emptySlot, PUi.dp(a, 1.5f), pal.emptyRim, PUi.dp(a, 1)));
            emptyWrap.addView(empty, new FrameLayout.LayoutParams(tilePx, tilePx));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (strip.getChildCount() > 0) elp.setMarginStart(tileGapPx);
            strip.addView(emptyWrap, elp);
        }

        // Far-right iconic Switch "All Software" circular button (1:1 proportions from video enter_06.jpg: ~72% of game tile height, 2x2 hollow squares)
        int allCirclePx = Math.round(tilePx * 0.72f);
        int allShadowPad = PUi.dp(a, 4);
        int allRingPad = PUi.dp(a, 4);
        FrameLayout allSlot = new FrameLayout(a);
        allSlot.setId(View.generateViewId());
        allSlotRef[0] = allSlot;
        if (homeItems.isEmpty()) carouselSelection[0] = allSlot;
        allSlot.setPadding(allRingPad, allRingPad, allRingPad, allRingPad);
        allSlot.setClipChildren(false);
        allSlot.setClipToPadding(false);
        allSlot.setTag(OWN_FOCUS_TAG);
        allSlot.setFocusable(true);
        allSlot.setClickable(true);
        allSlot.setDefaultFocusHighlightEnabled(false);
        allSlot.setContentDescription("All Software");
        PulsingFrameDrawable allBorder = new PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, true);
        allFrames.add(allBorder);
        allSlot.setForeground(allBorder);

        // Expanding pale aqua-cyan outer ripple ring (1:1 Switch press halo from reference video)
        View allHalo = new View(a);
        GradientDrawable haloBg = new GradientDrawable();
        haloBg.setShape(GradientDrawable.OVAL);
        haloBg.setColor(Color.TRANSPARENT);
        haloBg.setStroke(PUi.dp(a, 2.5f), pal.dark ? 0xBB2CE2EC : 0xAA00CFE0);
        allHalo.setBackground(haloBg);
        allHalo.setAlpha(0f);
        allSlot.addView(allHalo, new FrameLayout.LayoutParams(allCirclePx + allShadowPad * 2, allCirclePx + allShadowPad * 2, Gravity.CENTER));

        FrameLayout allCircle = new FrameLayout(a);
        allCircle.setBackground(new SoftCircleDrawable(a, pal.circleFill, pal.circleRim, pal.dark, allShadowPad, 0.8f));
        allCircle.setPadding(allShadowPad, allShadowPad, allShadowPad, allShadowPad);

        // Subtle pale aqua inner wash inside the white circle during the Switch press dip
        View allWash = new View(a);
        GradientDrawable washBg = new GradientDrawable();
        washBg.setShape(GradientDrawable.OVAL);
        washBg.setColor(pal.dark ? 0x3A00D4E0 : 0x2E00C8D6);
        allWash.setBackground(washBg);
        allWash.setAlpha(0f);
        allCircle.addView(allWash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        GridGlyphView gridGlyph = new GridGlyphView(a, pal.dark ? 0xFFE2E4E8 : 0xFF66666B, pal.dark ? 0xFF8FA0A8 : 0xFF9EAAB0);
        int ggSz = Math.round(allCirclePx * 0.42f);
        allCircle.addView(gridGlyph, new FrameLayout.LayoutParams(ggSz, ggSz, Gravity.CENTER));
        allSlot.addView(allCircle, new FrameLayout.LayoutParams(allCirclePx + allShadowPad * 2, allCirclePx + allShadowPad * 2));

        final boolean[] openingAll = {false};
        final ValueAnimator[] allPressAnim = {null};
        allSlot.setOnTouchListener((view, ev) -> {
            if (openingAll[0]) return false;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75).setInterpolator(SWITCH_EASE).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(SWITCH_EASE).start();
            }
            return false;
        });

        Runnable triggerAllSoftware = () -> {
            if (openingAll[0]) return;
            openingAll[0] = true;
            OnyxSounds.playEnter(a);
            Haptics.play(allSlot, Haptics.Word.CLICK);
            allSlot.animate().cancel();
            if (allPressAnim[0] != null) allPressAnim[0].cancel();
            allPressAnim[0] = gridGlyph.playPressAnimation(allSlot, allWash, allHalo, () -> {
                if (!root.isAttachedToWindow()) { openingAll[0] = false; return; }
                focusOverlay.hide();
                bodyContent.animate().alpha(0f).setDuration(110).setInterpolator(SWITCH_EASE).withEndAction(() -> {
                    if (cb.onAllSoftware != null) cb.onAllSoftware.run();
                    bodyContent.setAlpha(1f);
                    openingAll[0] = false;
                }).start();
            });
        };

        allSlot.setOnFocusChangeListener((v, f) -> {
            if (f) {
                clearAllHighlights.run();
                allBorder.setActive(true);
                focusOverlay.focusTo(v, true, 0f, circleInsetPx, focusFeedbackReady[0]);
                titleCloud.setVisibility(View.GONE);
                titleTv.setText("All Software");
                titleSub.setVisibility(View.GONE);
                if (footerStartText[0] != null) footerStartText[0].setText("OK");
                if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                currentPrimaryAction[0] = triggerAllSoftware;
                currentOptionsAction[0] = null;
                activeOptionsAction = null;
                glideTitleAndScroll.accept(v, true);
                dev.peanuts.ui.BottomScreen.hoverContext(a, "All Software",
                        "Browse every title in your library, filter by build state, or organize groups.", "all");
                if (focusFeedbackReady[0]) {
                    if (suppressNextNavSound[0]) {
                        suppressNextNavSound[0] = false;
                    } else {
                        OnyxSounds.playDock(a);
                    }
                    Haptics.play(v, Haptics.Word.TICK);
                }
            }
        });
        allSlot.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT && tileSlots.length > 0) {
                // 1:1 Nintendo Switch Home edge behavior:
                // Holding Right stops cleanly at All Software; releasing and tapping Right wraps back to Game #0!
                if (ev.getRepeatCount() == 0) {
                    suppressNextNavSound[0] = true;
                    OnyxSounds.playWrap(a);
                    tileSlots[0].requestFocus();
                }
                return true;
            }
            return false;
        });
        allSlot.setOnClickListener(v -> triggerAllSoftware.run());
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        allLp.setMarginStart(PUi.dp(a, 18));
        allLp.setMarginEnd(PUi.dp(a, 8));
        strip.addView(allSlot, allLp);

        // Deterministic left/right focus chain (edges self-clamp so holding D-pad NEVER wraps until release + re-tap!)
        for (int i = 0; i < tileSlots.length; i++) {
            tileSlots[i].setNextFocusLeftId(i == 0 ? tileSlots[0].getId() : tileSlots[i - 1].getId());
            tileSlots[i].setNextFocusRightId(i == tileSlots.length - 1 ? allSlot.getId() : tileSlots[i + 1].getId());
        }
        if (tileSlots.length > 0) {
            allSlot.setNextFocusLeftId(tileSlots[tileSlots.length - 1].getId());
            allSlot.setNextFocusRightId(allSlot.getId());
        }

        hsv.addView(strip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        center.addView(hsv, PUi.fill());
        bodyContent.addView(center, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 3. LOWER-CENTER: Exact Nintendo Switch 6-Circle Applet Bar (News/Find, eShop/Supported, Album/Queue, Controllers, Settings, Sleep) ----
        LinearLayout dockArea = new LinearLayout(a);
        dockArea.setOrientation(LinearLayout.VERTICAL);
        dockArea.setGravity(Gravity.CENTER_HORIZONTAL);
        dockArea.setClipChildren(false);
        dockArea.setClipToPadding(false);

        HorizontalScrollView dockScroll = new HorizontalScrollView(a);
        dockScroll.setHorizontalScrollBarEnabled(false);
        dockScroll.setFocusable(false);
        dockScroll.setFocusableInTouchMode(false);
        dockScroll.setFillViewport(true);
        dockScroll.setClipChildren(false);
        dockScroll.setClipToPadding(false);

        LinearLayout dock = PUi.row(a);
        dock.setGravity(Gravity.CENTER);
        dock.setClipChildren(false);
        dock.setClipToPadding(false);
        dock.setPadding(PUi.dp(a, 6), PUi.dp(a, 4), PUi.dp(a, 6), PUi.dp(a, 4));

        // Exact Nintendo Switch Home Menu 7-circle applet row (matches reference video: Red Switch Online + News + eShop + Album + Controllers + Settings + Sleep)
        int dGap = PUi.dp(a, landscape ? 8 : 4);
        int circleDp = landscape ? Math.max(38, Math.min(54, Math.round((fullH * 0.114f) / density))) : 42;
        int neutralIcon = pal.dark ? 0xFFEAECEF : 0xFF52565C;

        DockAction[] actions = {
                new DockAction("Prism Online", DockGlyph.ONLINE, 0xFFFFFFFF, cb.onAllSoftware),
                new DockAction("Find Software", DockGlyph.NEWS, 0xFFE44A52, cb.onFind),
                new DockAction("Supported Software (" + cb.supportedCount + ")", DockGlyph.ESHOP, 0xFFE89614, cb.onSupported),
                new DockAction(cb.hasBuilding ? "Building…" : "Build Queue", DockGlyph.ALBUM, 0xFF2680D8, cb.onBuildQueue),
                new DockAction("Controllers", DockGlyph.JOYCONS, neutralIcon, cb.onControllers),
                new DockAction("System Settings", DockGlyph.SETTINGS, neutralIcon, cb.onSettings),
                new DockAction("Sleep Mode", DockGlyph.POWER, neutralIcon, cb.onSleepOrFaq)
        };

        FrameLayout dockLabelTrack = new FrameLayout(a);
        dockLabelTrack.setClipChildren(false);
        TextView dLabel = new TextView(a);
        dLabel.setTextSize(14);
        dLabel.setTextColor(pal.cyan);
        dLabel.setTypeface(OnyxTheme.switchFont(a));
        dLabel.setSingleLine(true);
        dLabel.setMinHeight(PUi.dp(a, 22));
        dockHoverLabel[0] = dLabel;
        dockLabelTrack.addView(dLabel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int discShadowPad = PUi.dp(a, 4);
        final ValueAnimator[] buildDotPulse = {null};
        final FrameLayout[] dockSlots = new FrameLayout[actions.length];
        for (int i = 0; i < actions.length; i++) {
            DockAction da = actions[i];
            boolean isRedOnline = da.kind == DockGlyph.ONLINE;
            int ringPad = PUi.dp(a, 3);
            FrameLayout slot = new FrameLayout(a);
            slot.setId(View.generateViewId());
            dockSlots[i] = slot;
            slot.setPadding(ringPad, ringPad, ringPad, ringPad);
            slot.setClipChildren(false);
            slot.setClipToPadding(false);
            slot.setTag(OWN_FOCUS_TAG);
            slot.setFocusable(true);
            slot.setClickable(true);
            slot.setDefaultFocusHighlightEnabled(false);
            slot.setContentDescription(da.label);
            PulsingFrameDrawable ring = new PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, true);
            allFrames.add(ring);
            slot.setForeground(ring);
            addPressBounce(slot);

            FrameLayout disc = new FrameLayout(a);
            disc.setClipChildren(false);
            disc.setClipToPadding(false);
            int discFillCol = isRedOnline ? 0xFFE60012 : pal.circleFill;
            int discRimCol = isRedOnline ? 0x33000000 : pal.circleRim;
            disc.setBackground(new SoftCircleDrawable(a, discFillCol, discRimCol, pal.dark, discShadowPad, 0.8f));
            disc.setPadding(discShadowPad, discShadowPad, discShadowPad, discShadowPad);

            int cPx = PUi.dp(a, circleDp);
            ImageView iconView = new ImageView(a);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ImageView onlineEchoView = null;
            View albumTwinView = null;
            View buildDotView = null;
            if (isRedOnline) {
                iconView.setImageResource(R.drawable.ic_sw_online);
                disc.addView(iconView, new FrameLayout.LayoutParams(cPx, cPx, Gravity.CENTER));
                // 1:1 Switch Online press echo (matched to reference 30fps frames): pure white Joy-Con + ONLINE
                // glyph clipped cleanly inside the circular red disc — ZERO red hue bleeding outside!
                FrameLayout echoClip = new FrameLayout(a);
                echoClip.setClipToOutline(true);
                echoClip.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    }
                });
                onlineEchoView = new ImageView(a);
                onlineEchoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                onlineEchoView.setImageResource(R.drawable.ic_sw_online_glyph);
                onlineEchoView.setAlpha(0f);
                echoClip.addView(onlineEchoView, new FrameLayout.LayoutParams(cPx, cPx, Gravity.CENTER));
                disc.addView(echoClip, new FrameLayout.LayoutParams(cPx, cPx, Gravity.CENTER));
            } else {
                int icRes = da.kind == DockGlyph.NEWS ? R.drawable.ic_sw_news
                        : da.kind == DockGlyph.ESHOP ? R.drawable.ic_sw_eshop
                        : da.kind == DockGlyph.ALBUM ? R.drawable.ic_sw_album
                        : da.kind == DockGlyph.JOYCONS ? R.drawable.ic_sw_controllers
                        : da.kind == DockGlyph.SETTINGS ? R.drawable.ic_sw_settings
                        : R.drawable.ic_sw_sleep;
                int icPx = Math.round(cPx * 0.72f);
                if (da.kind == DockGlyph.ALBUM) {
                    // 1:1 Switch Album rear card: crisp blue-outlined photo frame peeking behind-right when pressed
                    albumTwinView = new View(a);
                    int strokePx = Math.max(2, Math.round(icPx * 0.085f));
                    albumTwinView.setBackground(PUi.round(pal.circleFill, 0, 0xFF1474F4, strokePx));
                    albumTwinView.setAlpha(0f);
                    int rw = Math.round(icPx * 0.80f);
                    int rh = Math.round(icPx * 0.56f);
                    disc.addView(albumTwinView, new FrameLayout.LayoutParams(rw, rh, Gravity.CENTER));
                }
                iconView.setImageResource(icRes);
                if (da.kind == DockGlyph.JOYCONS || da.kind == DockGlyph.SETTINGS || da.kind == DockGlyph.POWER) {
                    iconView.setColorFilter(neutralIcon, android.graphics.PorterDuff.Mode.SRC_IN);
                }
                disc.addView(iconView, new FrameLayout.LayoutParams(icPx, icPx, Gravity.CENTER));
                if (cb.hasBuilding && da.kind == DockGlyph.ALBUM) {
                    View dot = new View(a);
                    dot.setBackground(PUi.round(0xFF00C3E3, PUi.dp(a, 99), pal.circleFill, PUi.dp(a, 1.5f)));
                    int dotSz = PUi.dp(a, 9);
                    int inset = Math.max(PUi.dp(a, 5), Math.round(cPx * 0.13f));
                    FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.TOP | Gravity.END);
                    dlp.setMargins(0, inset, inset, 0);
                    disc.addView(dot, dlp);
                    buildDotView = dot;

                    ValueAnimator pulse = ValueAnimator.ofFloat(0f, 1f);
                    pulse.setDuration(1200);
                    pulse.setRepeatCount(ValueAnimator.INFINITE);
                    pulse.setRepeatMode(ValueAnimator.REVERSE);
                    pulse.setInterpolator(new AccelerateDecelerateInterpolator());
                    pulse.addUpdateListener(anim -> {
                        if (slot.isFocused()) return;
                        float p = (float) anim.getAnimatedValue();
                        dot.setAlpha(0.62f + 0.38f * p);
                        float sc = 0.90f + 0.10f * p;
                        dot.setScaleX(sc);
                        dot.setScaleY(sc);
                    });
                    pulse.start();
                    buildDotPulse[0] = pulse;
                }
            }
            // Per-icon inner wash + expanding outer ripple halo (1:1 Nintendo Switch press bloom)
            int washColor = da.kind == DockGlyph.ONLINE ? 0x00000000
                    : da.kind == DockGlyph.NEWS ? 0x52FF525E
                    : da.kind == DockGlyph.ESHOP ? 0x54F5A623
                    : da.kind == DockGlyph.ALBUM ? 0x4E2680D8
                    : da.kind == DockGlyph.POWER ? 0x3C13B9CC
                    : (pal.dark ? 0x38FFFFFF : 0x34707680);
            int haloColor = da.kind == DockGlyph.ONLINE ? 0x00000000
                    : da.kind == DockGlyph.NEWS ? 0xA8FF525E
                    : da.kind == DockGlyph.ESHOP ? 0xAAF5A623
                    : da.kind == DockGlyph.ALBUM ? 0xB02680D8
                    : da.kind == DockGlyph.POWER ? 0x9913B9CC
                    : (pal.dark ? 0x8848EFD5 : 0x66787E86);

            final View dockWash = new View(a);
            dockWash.setBackground(PUi.round(washColor, PUi.dp(a, 99), 0, 0));
            dockWash.setAlpha(0f);
            disc.addView(dockWash, new FrameLayout.LayoutParams(cPx, cPx, Gravity.CENTER));

            final View dockHalo = new View(a);
            if (isRedOnline) {
                // 1:1 Switch Online: NO red outer hue — only the clipped pure-white logo echo expands cleanly inside the disc
                dockHalo.setVisibility(View.GONE);
            } else {
                dockHalo.setBackground(PUi.round(0x00000000, PUi.dp(a, 99), haloColor, PUi.dp(a, 3.0f)));
            }
            dockHalo.setAlpha(0f);
            slot.addView(dockHalo, new FrameLayout.LayoutParams(cPx + discShadowPad * 2, cPx + discShadowPad * 2, Gravity.CENTER));
            slot.addView(disc, new FrameLayout.LayoutParams(cPx + discShadowPad * 2, cPx + discShadowPad * 2));
            final View albumTwin = albumTwinView;
            final ImageView onlineEcho = onlineEchoView;

            final View badgeDot = buildDotView;
            final ValueAnimator badgePulse = (da.kind == DockGlyph.ALBUM) ? buildDotPulse[0] : null;
            slot.setOnFocusChangeListener((v, f) -> {
                if (badgeDot != null) {
                    badgeDot.animate().cancel();
                    if (f) {
                        if (badgePulse != null) badgePulse.pause();
                        badgeDot.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f)
                                .setDuration(140).setInterpolator(SWITCH_EASE).start();
                    } else {
                        badgeDot.animate().alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(180).setInterpolator(SWITCH_EASE)
                                .withEndAction(() -> {
                                    if (badgePulse != null && !v.isFocused() && v.isAttachedToWindow()) badgePulse.resume();
                                }).start();
                    }
                }
                if (f) {
                    clearAllHighlights.run();
                    hideCarouselCaption.run();
                    ring.setActive(true);
                    focusOverlay.focusTo(v, true, 0f, circleInsetPx, focusFeedbackReady[0]);
                    if (focusFeedbackReady[0]) {
                        v.animate().cancel();
                        v.setTranslationY(-PUi.dp(a, 2.5f));
                        v.animate().translationY(0f).setDuration(115).setInterpolator(SWITCH_EASE).start();
                    }
                    if (dockHoverLabel[0] != null) {
                        dLabel.animate().cancel();
                        dLabel.setText(da.label);
                        // Position dock label synchronously under the focused dock icon (zero 1-frame flash during rapid D-pad sweeps!)
                        Runnable placeDockLabel = () -> {
                            int trackW = dockLabelTrack.getWidth();
                            if (trackW <= 0 || !v.isFocused()) return;
                            dLabel.measure(View.MeasureSpec.makeMeasureSpec(trackW, View.MeasureSpec.AT_MOST),
                                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                            int lw = dLabel.getMeasuredWidth();
                            int[] slotLoc = new int[2], trackLoc = new int[2];
                            v.getLocationInWindow(slotLoc);
                            dockLabelTrack.getLocationInWindow(trackLoc);
                            float centerX = (slotLoc[0] - trackLoc[0]) + v.getWidth() * 0.5f;
                            float tx = Math.max(0f, Math.min(Math.max(0f, trackW - lw), centerX - lw * 0.5f));
                            dLabel.setTranslationX(tx);
                            dLabel.setAlpha(0f);
                            dLabel.animate().alpha(1f).setDuration(95).setInterpolator(SWITCH_EASE).start();
                        };
                        if (dockLabelTrack.getWidth() > 0 && v.getWidth() > 0) {
                            placeDockLabel.run();
                        } else {
                            dLabel.setAlpha(0f);
                            dockLabelTrack.post(placeDockLabel);
                        }
                    }
                    if (footerStartText[0] != null) footerStartText[0].setText("OK");
                    if (footerOptWrap[0] != null) footerOptWrap[0].setVisibility(View.GONE);
                    currentPrimaryAction[0] = da.run;
                    currentOptionsAction[0] = null;
                    activeOptionsAction = null;
                    dev.peanuts.ui.BottomScreen.hoverContext(a, da.label, dockDescription(da.kind), "dock");
                    if (focusFeedbackReady[0]) {
                        OnyxSounds.playDock(a);
                        Haptics.play(v, Haptics.Word.TICK);
                    }
                }
            });
            final boolean[] dockLaunching = {false};
            final float hopDpPx = PUi.dp(a, 3.0f);
            slot.setOnClickListener(v -> {
                if (da.run == null || dockLaunching[0]) return;
                dockLaunching[0] = true;
                if (da.kind == DockGlyph.ONLINE || da.kind == DockGlyph.ESHOP || da.kind == DockGlyph.ALBUM) {
                    OnyxSounds.playEnter(a);
                } else {
                    OnyxSounds.playClick(a);
                }
                Haptics.play(v, Haptics.Word.CLICK);

                final boolean fullScreenFade = da.kind == DockGlyph.SETTINGS || da.kind == DockGlyph.ONLINE
                        || da.kind == DockGlyph.ESHOP || da.kind == DockGlyph.ALBUM || da.kind == DockGlyph.JOYCONS;

                // Snappy Switch-inspired bottom dock press choreography (170 ms press + 105 ms cross-fade: zero blank-white pause)
                ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
                va.setDuration(170);
                va.setInterpolator(new LinearInterpolator());
                va.addUpdateListener(anim -> {
                    float t = (float) anim.getAnimatedValue();
                    // Universal Switch circle press dip (1.0 -> 0.94 -> 1.015 -> 1.0)
                    float sc = t < 0.22f ? (1f - 0.06f * (t / 0.22f))
                            : t < 0.65f ? (0.94f + 0.075f * ((t - 0.22f) / 0.43f))
                            : (1.015f - 0.015f * ((t - 0.65f) / 0.35f));
                    disc.setScaleX(sc);
                    disc.setScaleY(sc);
                    float ease = SWITCH_EASE.getInterpolation(t);

                    // Tinted inner wash + expanding outer ripple halo
                    float wa = t < 0.20f ? (t / 0.20f) : Math.max(0f, 1f - (t - 0.20f) / 0.58f);
                    dockWash.setAlpha(da.kind == DockGlyph.ONLINE ? 0f : wa);
                    if (da.kind != DockGlyph.ONLINE) {
                        float hs = 1.0f + 0.20f * ease;
                        dockHalo.setScaleX(hs);
                        dockHalo.setScaleY(hs);
                        dockHalo.setAlpha(0.78f * (1f - ease));
                    }

                    // Per-icon signature Switch glyph animation (1:1 matched frame-by-frame to Switch reference video)
                    if (da.kind == DockGlyph.SETTINGS) {
                        iconView.setRotation(45f * ease);
                    } else if (da.kind == DockGlyph.ALBUM) {
                        // 1:1 Switch Album: front photo tilts COUNTER-CLOCKWISE (-9.5 deg, slight up-left),
                        // rear outlined photo frame fans out BEHIND-RIGHT CLOCKWISE (+13 deg) and holds into transition!
                        float open = Math.min(1f, t / 0.48f);
                        float fan = SWITCH_EASE.getInterpolation(open);
                        iconView.setRotation(-9.5f * fan);
                        iconView.setTranslationX(-hopDpPx * 0.45f * fan);
                        iconView.setTranslationY(-hopDpPx * 0.40f * fan);
                        if (albumTwin != null) {
                            albumTwin.setAlpha(0.95f * fan);
                            albumTwin.setRotation(13.0f * fan);
                            albumTwin.setTranslationX(hopDpPx * 1.10f * fan);
                            albumTwin.setTranslationY(hopDpPx * 0.85f * fan);
                        }
                    } else if (da.kind == DockGlyph.JOYCONS) {
                        // 1:1 Switch Controllers: crisp, upright press-in scale dip (1.0 -> 0.86 -> 1.0) inside soft grey bloom
                        float dip = t < 0.30f ? (1f - 0.14f * (t / 0.30f))
                                : t < 0.72f ? (0.86f + 0.16f * ((t - 0.30f) / 0.42f))
                                : (1.02f - 0.02f * ((t - 0.72f) / 0.28f));
                        iconView.setScaleX(dip);
                        iconView.setScaleY(dip);
                    } else if (da.kind == DockGlyph.ESHOP) {
                        // 1:1 Switch eShop: stays 100% upright (0 deg), hops straight up (-4.5 dp) with subtle squash-stretch
                        float hop = (float) Math.sin(t * Math.PI);
                        float sx = t < 0.25f ? (1f - 0.05f * (t / 0.25f)) : (0.95f + 0.05f * ((t - 0.25f) / 0.75f));
                        float sy = t < 0.25f ? (1f + 0.06f * (t / 0.25f)) : (1.06f - 0.06f * ((t - 0.25f) / 0.75f));
                        iconView.setRotation(0f);
                        iconView.setScaleX(sx);
                        iconView.setScaleY(sy);
                        iconView.setTranslationY(-hopDpPx * 1.50f * hop);
                    } else if (da.kind == DockGlyph.NEWS) {
                        // 1:1 Switch News: sharp press shrink (0.76x) in bright coral fill -> bold spring pop (1.15x) -> settle
                        float pop = t < 0.22f ? (1f - 0.24f * (t / 0.22f))
                                : t < 0.56f ? (0.76f + 0.39f * ((t - 0.22f) / 0.34f))
                                : (1.15f - 0.15f * ((t - 0.56f) / 0.44f));
                        iconView.setScaleX(pop);
                        iconView.setScaleY(pop);
                        iconView.setTranslationY(-hopDpPx * 0.5f * (float) Math.sin(t * Math.PI));
                    } else if (da.kind == DockGlyph.ONLINE) {
                        // 1:1 Switch Online (matched to 30fps reference frames): crisp press dip + pure white
                        // Joy-Con/ONLINE translucent echo expanding cleanly inside the circle (zero red hue!)
                        float dip = t < 0.24f ? (1f - 0.08f * (t / 0.24f))
                                : t < 0.62f ? (0.92f + 0.10f * ((t - 0.24f) / 0.38f))
                                : (1.02f - 0.02f * ((t - 0.62f) / 0.38f));
                        iconView.setScaleX(dip);
                        iconView.setScaleY(dip);
                        if (onlineEcho != null) {
                            float et = Math.min(1f, t / 0.58f);
                            float eEase = SWITCH_EASE.getInterpolation(et);
                            float esc = 1.0f + 0.54f * eEase;
                            onlineEcho.setScaleX(esc);
                            onlineEcho.setScaleY(esc);
                            float ea = et < 0.18f ? (et / 0.18f) * 0.56f
                                    : Math.max(0f, 0.56f * (1f - (et - 0.18f) / 0.82f));
                            onlineEcho.setAlpha(ea);
                        }
                    } else if (da.kind == DockGlyph.POWER) {
                        // Power glyph soft dip + glow pulse
                        float dip = (float) Math.sin(t * Math.PI);
                        float ps = 1f - 0.16f * dip;
                        iconView.setScaleX(ps);
                        iconView.setScaleY(ps);
                        iconView.setAlpha(1f - 0.35f * dip);
                    }
                });
                va.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        // Reset glyph transforms cleanly in case Home stays visible (e.g. News dialog / Sleep overlay)
                        disc.setScaleX(1f); disc.setScaleY(1f);
                        iconView.setRotation(0f); iconView.setScaleX(1f); iconView.setScaleY(1f);
                        iconView.setTranslationX(0f); iconView.setTranslationY(0f); iconView.setAlpha(1f);
                        if (albumTwin != null) { albumTwin.setAlpha(0f); albumTwin.setRotation(0f); }
                        if (onlineEcho != null) { onlineEcho.setAlpha(0f); onlineEcho.setScaleX(1f); onlineEcho.setScaleY(1f); }
                        dockWash.setAlpha(0f); dockHalo.setAlpha(0f); dockHalo.setScaleX(1f); dockHalo.setScaleY(1f);
                        if (!root.isAttachedToWindow()) { dockLaunching[0] = false; return; }
                        if (fullScreenFade) {
                            focusOverlay.hide();
                            bodyContent.animate().alpha(0f).setDuration(105).setInterpolator(SWITCH_EASE)
                                    .withEndAction(() -> {
                                        dockLaunching[0] = false;
                                        da.run.run();
                                        bodyContent.setAlpha(1f);
                                    }).start();
                        } else {
                            dockLaunching[0] = false;
                            da.run.run();
                        }
                    }
                });
                va.start();
            });
            slot.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_UP) {
                    View target = carouselSelection[0];
                    return target != null && target.requestFocus();
                }
                return false;
            });

            LinearLayout.LayoutParams lp = PUi.wrap();
            if (i > 0) lp.setMarginStart(dGap);
            dock.addView(slot, lp);
        }

        // Deterministic left/right chain on the dock so D-pad never wanders off the dock row
        for (int i = 0; i < dockSlots.length; i++) {
            dockSlots[i].setNextFocusLeftId(i == 0 ? dockSlots[0].getId() : dockSlots[i - 1].getId());
            dockSlots[i].setNextFocusRightId(i == dockSlots.length - 1 ? dockSlots[dockSlots.length - 1].getId() : dockSlots[i + 1].getId());
        }

        dockScroll.addView(dock, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dockArea.addView(dockScroll, PUi.fill());
        dockLabelTrack.setPadding(0, PUi.dp(a, 1), 0, PUi.dp(a, 4));
        dockArea.addView(dockLabelTrack, PUi.fill());
        bodyContent.addView(dockArea, PUi.fill());

        // ---- 4. BOTTOM FOOTER: Crisp Wide Switch-Style Hairline + Controller Status + (+) Options & (A) Start ----
        LinearLayout footerWrap = buildFooter(a, pal, footerStartText, footerOptWrap,
                () -> { if (currentOptionsAction[0] != null) currentOptionsAction[0].run(); },
                () -> { if (currentPrimaryAction[0] != null) currentPrimaryAction[0].run(); },
                null, null);
        PUi.add(root, footerWrap, 2);

        // True fullscreen: top/bottom padding on root, crisp wider 2.35% edge inset for the bottom hairline
        // (matching reference screen-20261129-002724 where the footer rule spans cleanly past the controller & prompt icons),
        // while the software carousel runs full-bleed edge-to-edge.
        OnyxTheme.applyWindow(a);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int cornerPad = safeCornerInsetPx(in, PUi.dp(a, 10));
            int hEdge = Math.max(PUi.dp(a, landscape ? 34 : 18), cornerPad);
            int ruleEdge = landscape
                    ? Math.max(Math.round(fullW * 0.0235f), Math.round(cornerPad * 0.55f))
                    : Math.max(PUi.dp(a, 12), Math.round(cornerPad * 0.65f));
            int topEdge = PUi.dp(a, landscape ? 14 : 18);
            int botEdge = PUi.dp(a, landscape ? 8 : 12);
            v.setPadding(0, Math.max(cut.top + PUi.dp(a, 6), topEdge),
                    0, Math.max(cut.bottom + PUi.dp(a, 4), botEdge));
            int leftInset = cut.left + hEdge;
            int rightInset = cut.right + hEdge;
            int footerLeft = cut.left + ruleEdge;
            int footerRight = cut.right + ruleEdge;
            topArea.setPadding(leftInset, 0, rightInset, 0);
            dockArea.setPadding(leftInset, 0, rightInset, 0);
            footerWrap.setPadding(footerLeft, 0, footerRight, 0);
            titleTrack.setPadding(leftInset, 0, rightInset, PUi.dp(a, 6));
            int sLeft = Math.max(leftInset, stripSidePad);
            int sRight = Math.max(rightInset, stripSidePad);
            strip.setPadding(sLeft, PUi.dp(a, 8), sRight, PUi.dp(a, 10));
            return in;
        });
        root.requestApplyInsets();

        // Determine initial focus target (remembers All Software / Settings / Building / Supported on Back, 1:1 Switch OS!)
        final String returnTarget = pendingReturnTarget;
        pendingReturnTarget = null;
        final View initialFocusTarget;
        if ("all".equals(returnTarget)) {
            initialFocusTarget = allSlot;
        } else if ("settings".equals(returnTarget) && dockSlots.length > 5) {
            initialFocusTarget = dockSlots[5];
        } else if ("building".equals(returnTarget) && dockSlots.length > 3) {
            initialFocusTarget = dockSlots[3];
        } else if ("supported".equals(returnTarget) && dockSlots.length > 2) {
            initialFocusTarget = dockSlots[2];
        } else if (tileSlots.length > 0) {
            initialFocusTarget = tileSlots[selIdx[0]];
        } else {
            initialFocusTarget = allSlot;
        }

        // Activate initial selection & smoothly align title once measured (no opacity flash on background scan refreshes)
        if (initialFocusTarget == allSlot || initialFocusTarget == (tileSlots.length > 0 ? tileSlots[selIdx[0]] : null)) {
            if (initialFocusTarget != allSlot) selectGame.run();
        }
        if (tileSlots.length > 0) {
            final int startIdx = selIdx[0];
            carouselSelection[0] = tileSlots[startIdx];
        }
        if (initialFocusTarget != null) {
            initialFocusTarget.setFocusedByDefault(true);
            // Position scroll, caption, and focus ring synchronously BEFORE Frame 1 draws (eliminates first-launch jump!)
            final boolean[] preDrawDone = {false};
            root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    if (preDrawDone[0] || !root.isAttachedToWindow()) {
                        root.getViewTreeObserver().removeOnPreDrawListener(this);
                        return true;
                    }
                    if (hsv.getWidth() <= 0) return true;
                    preDrawDone[0] = true;
                    root.getViewTreeObserver().removeOnPreDrawListener(this);

                    int maxScroll = Math.max(0, strip.getWidth() - hsv.getWidth());
                    if (initialFocusTarget == allSlot) {
                        homeScroller.snapTo(maxScroll);
                        savedCarouselScrollX = maxScroll;
                        carouselSelection[0] = allSlot;
                        focusOverlay.focusTo(allSlot, true, 0f, circleInsetPx, false);
                        glideTitleAndScroll.accept(allSlot, false);
                    } else if (tileSlots.length > 0) {
                        if (savedCarouselScrollX >= 0) {
                            homeScroller.snapTo(Math.max(0, Math.min(maxScroll, savedCarouselScrollX)));
                        } else if (selIdx[0] > 0) {
                            glideTitleAndScroll.accept(tileSlots[selIdx[0]], false);
                        }
                        if (initialFocusTarget == tileSlots[selIdx[0]]) {
                            glideTitleAndScroll.accept(carouselSelection[0], false);
                            focusOverlay.focusTo(tileSlots[selIdx[0]], false, tileCornerPx, tileFocusInsetPx, false);
                        } else {
                            focusOverlay.focusTo(initialFocusTarget, true, 0f, circleInsetPx, false);
                        }
                    } else {
                        focusOverlay.focusTo(initialFocusTarget, true, 0f, circleInsetPx, false);
                    }
                    placeCaptions.run();
                    focusOverlay.syncPosition();
                    if (root.findFocus() == null) {
                        SwitchFocus.focusNow(initialFocusTarget);
                    }
                    return false; // re-draw immediately with final positions so Frame 1 never jumps!
                }
            });
        }

        // Restore controller focus cleanly whenever this screen attaches or regains window focus (e.g., after closing Y Options or Settings)
        final android.view.ViewTreeObserver.OnWindowFocusChangeListener winFocusListener = hasFocus -> {
            if (hasFocus && root.isAttachedToWindow() && root.findFocus() == null) {
                View target = initialFocusTarget != null ? initialFocusTarget
                        : (tileSlots.length > 0 ? tileSlots[Math.max(0, Math.min(tileSlots.length - 1, selIdx[0]))] : allSlot);
                if (target != null) {
                    target.post(() -> {
                        if (root.isAttachedToWindow() && root.findFocus() == null) {
                            SwitchFocus.focusNow(target);
                        }
                    });
                }
            }
        };

        final java.util.function.BiConsumer<String, Bitmap> coverHook = (tid, bm) -> {
            if (!root.isAttachedToWindow() || tid == null || bm == null) return;
            for (Item it : homeItems) {
                if (tid.equalsIgnoreCase(it.titleId)) it.icon = bm;
            }
            if (iconViewsOut != null) {
                for (Map.Entry<String, ImageView> e : iconViewsOut.entrySet()) {
                    if (tid.equalsIgnoreCase(e.getKey())) {
                        ImageView iv = e.getValue();
                        if (iv != null) {
                            iv.setImageBitmap(bm);
                            if (iv.getParent() instanceof ViewGroup) {
                                ViewGroup vg = (ViewGroup) iv.getParent();
                                if (vg.getChildCount() > 0 && vg.getChildAt(0) instanceof TextView) {
                                    vg.getChildAt(0).setVisibility(View.GONE);
                                }
                            }
                        }
                    }
                }
            }
        };

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnWindowFocusChangeListener(winFocusListener);
                activeBuildProgressUpdater = buildProgressHook;
                activeCoverUpdater = coverHook;
                activeBackAction = null;
                activeL1Action = null;
                activeR1Action = null;
                if (tileFrames.length > 0 && initialFocusTarget == tileSlots[selIdx[0]]) {
                    int idx = Math.max(0, Math.min(tileSlots.length - 1, selIdx[0]));
                    carouselSelection[0] = tileSlots[idx];
                    activeHomeSelection = tileSlots[idx];
                    tileFrames[idx].setActive(true);
                    activeOptionsAction = currentOptionsAction[0];
                } else if (initialFocusTarget != null) {
                    activeHomeSelection = initialFocusTarget;
                }
                if (initialFocusTarget != null) {
                    initialFocusTarget.post(() -> {
                        if (root.isAttachedToWindow() && root.findFocus() == null) {
                            SwitchFocus.focusNow(initialFocusTarget);
                        }
                        if (initialFocusTarget == allSlot) {
                            int maxScroll = Math.max(0, strip.getWidth() - hsv.getWidth());
                            homeScroller.snapTo(maxScroll);
                            focusOverlay.focusTo(allSlot, true, 0f, circleInsetPx, false);
                            glideTitleAndScroll.accept(allSlot, false);
                        } else if (initialFocusTarget != (tileSlots.length > 0 ? tileSlots[selIdx[0]] : null)) {
                            focusOverlay.focusTo(initialFocusTarget, true, 0f, circleInsetPx, false);
                        }
                        profilesRow.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
                        root.postDelayed(() -> focusFeedbackReady[0] = true, 220);
                    });
                } else {
                    profilesRow.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
                    root.postDelayed(() -> focusFeedbackReady[0] = true, 220);
                }
            }
            @Override public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnWindowFocusChangeListener(winFocusListener);
                if (activeBuildProgressUpdater == buildProgressHook) activeBuildProgressUpdater = null;
                if (activeCoverUpdater == coverHook) activeCoverUpdater = null;
                activeOptionsAction = null;
                activeL1Action = null;
                activeR1Action = null;
                if (activeHomeSelection == carouselSelection[0] || activeHomeSelection == initialFocusTarget) activeHomeSelection = null;
                homeScroller.cancel();
                focusOverlay.stop();
                if (allPressAnim[0] != null) allPressAnim[0].cancel();
                if (buildDotPulse[0] != null) buildDotPulse[0].cancel();
                bodyContent.animate().cancel();
                root.animate().cancel();
                for (PulsingFrameDrawable f : allFrames) f.stop();
            }
        });
        // Silence per-tile static borders so the single gliding SwitchMotion.FocusOverlay draws 1:1 Switch motion.
        for (PulsingFrameDrawable f : allFrames) f.setSilent(true);

        FrameLayout homeHost = new FrameLayout(a);
        homeHost.setBackgroundColor(pal.bg);
        homeHost.setClipChildren(false);
        homeHost.setClipToPadding(false);
        homeHost.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        homeHost.addView(focusOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Only play smooth Switch entrance fade (bodyContent + focusOverlay, keeping bottom footer rock-solid!) when returning from sub-screens
        if (pendingEntranceFade) {
            pendingEntranceFade = false;
            bodyContent.setAlpha(0f);
            focusOverlay.setAlpha(0f);
            bodyContent.animate().alpha(1f).setDuration(120).setInterpolator(SWITCH_EASE).start();
            focusOverlay.animate().alpha(1f).setDuration(120).setInterpolator(SWITCH_EASE).start();
        }
        return homeHost;
    }

    /** Tactile Nintendo Switch press-dip micro-animation on touch down / release. */
    private static void addPressBounce(View v) {
        v.setOnTouchListener((view, ev) -> {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75).setInterpolator(SWITCH_EASE).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(SWITCH_EASE).start();
            }
            return false;
        });
    }

    // ---- Shared Pixel-Exact Switch Building Blocks (used by QlaunchHome, QlaunchAllSoftware, QlaunchSupported) ----

    static final class TileHolder {
        final FrameLayout slot;
        final PulsingFrameDrawable border;
        final ImageView artImage;
        TileHolder(FrameLayout slot, PulsingFrameDrawable border, ImageView artImage) {
            this.slot = slot; this.border = border; this.artImage = artImage;
        }
    }

    static TileHolder buildSoftwareTile(Activity a, Item item, int tilePx, Palette pal, Map<String, ImageView> iconViewsOut) {
        return buildSoftwareTile(a, item, tilePx, PUi.dp(a, 5.2f), pal, iconViewsOut);
    }

    static TileHolder buildSoftwareTile(Activity a, Item item, int tilePx, int pad, Palette pal, Map<String, ImageView> iconViewsOut) {
        FrameLayout slot = new FrameLayout(a);
        slot.setPadding(pad, pad, pad, pad);
        slot.setTag(OWN_FOCUS_TAG);
        slot.setFocusable(true);
        slot.setClickable(true);
        slot.setDefaultFocusHighlightEnabled(false);
        slot.setContentDescription(item.name);

        PulsingFrameDrawable border = new PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        slot.setForeground(border);

        FrameLayout artBox = new FrameLayout(a);
        artBox.setBackgroundColor(pal.dark ? 0xFF3E424C : 0xFFCBD2DC);
        artBox.setElevation(PUi.dp(a, pal.dark ? 2.5f : 3.5f));
        final float artRadius = PUi.dp(a, 0.5f);
        artBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), artRadius);
            }
        });
        artBox.setClipToOutline(true);

        TextView fallback = new TextView(a);
        String letter = item.name == null || item.name.isEmpty() ? "?" : item.name.substring(0, 1).toUpperCase();
        fallback.setText(letter);
        fallback.setTextSize(Math.max(20, tilePx / (a.getResources().getDisplayMetrics().density * 3.1f)));
        fallback.setTextColor(0xFFFFFFFF);
        fallback.setTypeface(Typeface.create(Typeface.SANS_SERIF, 800, false));
        fallback.setGravity(Gravity.CENTER);
        fallback.setIncludeFontPadding(false);
        artBox.addView(fallback, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap cover = item.icon != null ? item.icon : CatalogArt.loadCoverSync(a, item.titleId);
        if (cover != null) {
            img.setImageBitmap(cover);
            fallback.setVisibility(View.GONE);
        } else if (item.titleId != null && !item.titleId.isEmpty()) {
            final String tid = item.titleId;
            img.setTag(tid);
            CatalogArt.loadCoverAsync(a, tid, bm -> {
                if (bm != null && tid.equals(img.getTag()) && img.isAttachedToWindow()) {
                    img.setImageBitmap(bm);
                    fallback.setVisibility(View.GONE);
                }
            });
        }
        if (!item.supported && !item.building) {
            img.setAlpha(0.45f);
            fallback.setAlpha(0.45f);
        }
        if (iconViewsOut != null) iconViewsOut.put(item.titleId, img);
        artBox.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (!item.ready && !item.building && item.supported) {
            FrameLayout badge = new FrameLayout(a);
            badge.setBackground(PUi.round(0xCC1E2026, PUi.dp(a, 5), 0x44FFFFFF, PUi.dp(a, 0.8f)));
            int bPad = PUi.dp(a, 4);
            badge.setPadding(bPad, bPad, bPad, bPad);
            CloudDownloadGlyph cloud = new CloudDownloadGlyph(a, 0xFFFFFFFF);
            badge.addView(cloud, new FrameLayout.LayoutParams(PUi.dp(a, 15), PUi.dp(a, 13), Gravity.CENTER));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            int m = PUi.dp(a, 6);
            blp.setMargins(m, m, m, m);
            artBox.addView(badge, blp);
        } else if (!item.supported && !item.building) {
            TextView ns = new TextView(a);
            ns.setText("—");
            ns.setTextSize(10);
            ns.setTextColor(0xEEFFFFFF);
            ns.setTypeface(Typeface.create(Typeface.SANS_SERIF, 800, false));
            ns.setGravity(Gravity.CENTER);
            ns.setBackground(PUi.round(0xCC1E2026, PUi.dp(a, 5), 0, 0));
            int sz = PUi.dp(a, 20);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(sz, sz, Gravity.TOP | Gravity.END);
            int m = PUi.dp(a, 6);
            blp.setMargins(m, m, m, m);
            artBox.addView(ns, blp);
        } else if (item.building) {
            View track = new View(a);
            track.setBackgroundColor(0xCC181A20);
            int barH = PUi.dp(a, 5);
            artBox.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barH, Gravity.BOTTOM));
            View fill = new View(a);
            fill.setBackgroundColor(pal.cyan);
            int fillW = Math.max(PUi.dp(a, 10), Math.round(tilePx * Math.max(0.05f, Math.min(1f, item.buildPercent / 100f))));
            artBox.addView(fill, new FrameLayout.LayoutParams(fillW, barH, Gravity.BOTTOM | Gravity.START));
        }

        if (DualScreenBadge.isSwitch2(item.titleId)) {
            TextView s2Tag = DualScreenBadge.s2TileTag(a);
            FrameLayout.LayoutParams s2lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            int m = PUi.dp(a, 5);
            s2lp.setMargins(m, m, m, item.building ? PUi.dp(a, 9) : m);
            artBox.addView(s2Tag, s2lp);
        }

        slot.addView(artBox, new FrameLayout.LayoutParams(tilePx, tilePx));
        return new TileHolder(slot, border, img);
    }

    /** Exact Nintendo Switch top-right status cluster (1:1 match to Switch Home): Clock (12h/24h), Wi-Fi, Battery % + Gauge. */
    static LinearLayout buildSystemStatus(Context c, Palette pal) {
        LinearLayout row = PUi.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView clock = new TextView(c);
        clock.setTextSize(18.5f);
        clock.setTextColor(pal.fg);
        clock.setTypeface(OnyxTheme.switchFont(c));
        clock.setFontFeatureSettings("tnum");
        clock.setLetterSpacing(0.03f);
        clock.setSingleLine(true);
        clock.setIncludeFontPadding(false);
        row.addView(clock, PUi.wrap());

        TextView ampm = new TextView(c);
        ampm.setTextSize(11.5f);
        ampm.setTextColor(pal.fg);
        ampm.setTypeface(OnyxTheme.switchFont(c));
        ampm.setLetterSpacing(0.04f);
        ampm.setSingleLine(true);
        ampm.setIncludeFontPadding(false);
        LinearLayout.LayoutParams ampLp = PUi.wrap();
        ampLp.setMarginStart(PUi.dp(c, 3));
        ampLp.topMargin = PUi.dp(c, 4.5f);
        row.addView(ampm, ampLp);

        WifiGlyphView wifi = new WifiGlyphView(c, pal.fg);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(PUi.dp(c, 20), PUi.dp(c, 16));
        wp.setMarginStart(PUi.dp(c, 15));
        row.addView(wifi, wp);

        TextView pct = new TextView(c);
        pct.setTextSize(18.5f);
        pct.setTextColor(pal.fg);
        pct.setTypeface(OnyxTheme.switchFont(c));
        pct.setFontFeatureSettings("tnum");
        pct.setSingleLine(true);
        pct.setIncludeFontPadding(false);
        LinearLayout.LayoutParams pp = PUi.wrap();
        pp.setMarginStart(PUi.dp(c, 14));
        row.addView(pct, pp);

        BatteryGaugeView batt = new BatteryGaugeView(c, pal.fg);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(PUi.dp(c, 32), PUi.dp(c, 16.5f));
        bp.setMarginStart(PUi.dp(c, 7));
        row.addView(batt, bp);

        final Runnable tick = new Runnable() {
            @Override public void run() {
                try {
                    Date now = new Date();
                    if (OnyxTheme.clock24Hour(c)) {
                        clock.setText(new java.text.SimpleDateFormat("HH\u2009:\u2009mm", java.util.Locale.getDefault()).format(now));
                        ampm.setVisibility(View.GONE);
                    } else {
                        clock.setText(new java.text.SimpleDateFormat("h\u2009:\u2009mm", java.util.Locale.getDefault()).format(now));
                        ampm.setText(new java.text.SimpleDateFormat("a", java.util.Locale.getDefault()).format(now).toUpperCase(java.util.Locale.ROOT));
                        ampm.setVisibility(View.VISIBLE);
                    }
                    Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    if (i != null) {
                        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                        int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                        boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                        int p = sc > 0 && lv >= 0 ? Math.max(0, Math.min(100, (lv * 100) / sc)) : -1;
                        if (p >= 0) {
                            boolean showPct = OnyxTheme.showBatteryPct(c);
                            String num = String.valueOf(p);
                            android.text.SpannableString spPct = new android.text.SpannableString(num + "\u200A%");
                            spPct.setSpan(new android.text.style.RelativeSizeSpan(0.70f), num.length(), spPct.length(), 0);
                            pct.setText(spPct);
                            pct.setVisibility(showPct ? View.VISIBLE : View.GONE);
                            batt.setVisibility(View.VISIBLE);
                            LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) batt.getLayoutParams();
                            int wantW = PUi.dp(c, chg ? 41 : 32);
                            int wantStart = PUi.dp(c, showPct ? 7 : 14);
                            if (blp.width != wantW || blp.getMarginStart() != wantStart) {
                                blp.width = wantW;
                                blp.setMarginStart(wantStart);
                                batt.setLayoutParams(blp);
                            }
                            batt.set(p, chg);
                        }
                    }
                } catch (Throwable ignored) {}
                if (row.isAttachedToWindow()) row.postDelayed(this, 15_000L);
            }
        };
        row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.removeCallbacks(tick); tick.run(); }
            @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(tick); }
        });
        tick.run();
        return row;
    }

    /** Exact Nintendo Switch bottom hairline + handheld silhouette (or custom left text) + circular keycap prompts. */
    static LinearLayout buildFooter(Context c, Palette pal, TextView[] startTextOut, View[] optWrapOut,
                                    Runnable onOptions, Runnable onStart, String leftText, Runnable onBack) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(pal.bg);
        wrap.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        View hairline = new View(c);
        hairline.setBackgroundColor(pal.footerRule);
        int rulePx = Math.max(2, Math.round(c.getResources().getDisplayMetrics().density * 0.85f));
        wrap.addView(hairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rulePx));

        boolean land = c.getResources().getConfiguration().screenWidthDp > c.getResources().getConfiguration().screenHeightDp;
        int innerX = PUi.dp(c, land ? 24 : 10);
        LinearLayout row = PUi.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        row.setPadding(innerX, PUi.dp(c, 9), innerX, PUi.dp(c, 3));

        if (leftText != null) {
            TextView lt = new TextView(c);
            lt.setText(leftText);
            lt.setTextSize(14);
            lt.setTextColor(pal.fg2);
            lt.setTypeface(OnyxTheme.switchFont(c));
            lt.setSingleLine(true);
            row.addView(lt, PUi.wrap());
        } else {
            ImageView cg = new ImageView(c);
            cg.setImageResource(pal.dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
            cg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(cg, new LinearLayout.LayoutParams(PUi.dp(c, 28), PUi.dp(c, 28)));
        }

        View sp = new View(c);
        row.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));

        if (onOptions != null) {
            LinearLayout opt = keyPrompt(c, "+", "Options", pal.fg, pal.bg, null);
            opt.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.CLICK); onOptions.run(); });
            opt.setFocusable(false);
            opt.setFocusableInTouchMode(false);
            if (optWrapOut != null && optWrapOut.length > 0) optWrapOut[0] = opt;
            row.addView(opt, PUi.wrap());
        }

        if (onBack != null) {
            LinearLayout back = keyPrompt(c, "B", "Back", pal.fg, pal.bg, null);
            back.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.CLICK); onBack.run(); });
            back.setFocusable(false);
            back.setFocusableInTouchMode(false);
            LinearLayout.LayoutParams blp = PUi.wrap();
            blp.setMarginStart(PUi.dp(c, 16));
            row.addView(back, blp);
        }

        if (onStart != null) {
            LinearLayout start = keyPrompt(c, "A", "Start", pal.fg, pal.bg, startTextOut);
            start.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.HEAVY); onStart.run(); });
            start.setFocusable(false);
            start.setFocusableInTouchMode(false);
            LinearLayout.LayoutParams slp = PUi.wrap();
            slp.setMarginStart(PUi.dp(c, 16));
            row.addView(start, slp);
        }

        wrap.addView(row, PUi.fill());
        return wrap;
    }

    private static LinearLayout keyPrompt(Context c, String key, String label, int fg, int bg, TextView[] labelOut) {
        LinearLayout g = PUi.row(c);
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.setPadding(PUi.dp(c, 4), PUi.dp(c, 2), PUi.dp(c, 4), PUi.dp(c, 2));
        g.setClickable(true);
        g.setFocusable(false);
        g.setFocusableInTouchMode(false);

        SwitchButtonGlyphView cap = new SwitchButtonGlyphView(c, key, fg, bg);
        boolean isShoulder = "L".equals(key) || "R".equals(key);
        int w = PUi.dp(c, isShoulder ? 27f : 22f);
        int h = PUi.dp(c, isShoulder ? 21.5f : 22f);
        g.addView(cap, new LinearLayout.LayoutParams(w, h));

        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(15.5f);
        t.setTextColor(fg);
        t.setTypeface(OnyxTheme.switchFont(c));
        t.setSingleLine(true);
        LinearLayout.LayoutParams tp = PUi.wrap();
        tp.setMarginStart(PUi.dp(c, 7.5f));
        g.addView(t, tp);
        if (labelOut != null && labelOut.length > 0) labelOut[0] = t;
        return g;
    }

    /**
     * Pixel-exact 1:1 Nintendo Switch button glyph view (matched to icons_home_footer.png, icons_all_footer.png, icons_lr_clean.png):
     * - Circular buttons (A, B, X, Y, +, -): solid 22dp circle with vector + / - or optically centered medium-weight letter
     * - Shoulder buttons (L, R): asymmetric Switch bumper shape (large curved outer-top corner, crisp 2dp inner corners)
     */
    public static final class SwitchButtonGlyphView extends View {
        private final String glyph;
        private final int fg, bg;
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect textBounds = new Rect();
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private final float bigR, smallR;

        public SwitchButtonGlyphView(Context c, String glyph, int fg, int bg) {
            super(c);
            this.glyph = glyph == null ? "" : glyph;
            this.fg = fg;
            this.bg = bg;
            this.bigR = PUi.dp(c, 9.5f);
            this.smallR = PUi.dp(c, 2.0f);
            fillP.setStyle(Paint.Style.FILL);
            fillP.setColor(fg);
            glyphP.setColor(bg);
            glyphP.setTypeface(Typeface.create(OnyxTheme.switchFont(c), Typeface.NORMAL));
            glyphP.setTextAlign(Paint.Align.LEFT);
            glyphP.setFakeBoldText(false);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f, cy = h * 0.5f;
            boolean isL = "L".equals(glyph);
            boolean isR = "R".equals(glyph);
            if (isL || isR) {
                rf.set(0f, 0f, w, h);
                path.reset();
                float[] radii = isL
                        ? new float[]{bigR, bigR, smallR, smallR, smallR, smallR, smallR, smallR}
                        : new float[]{smallR, smallR, bigR, bigR, smallR, smallR, smallR, smallR};
                path.addRoundRect(rf, radii, Path.Direction.CW);
                canvas.drawPath(path, fillP);
            } else {
                float r = Math.min(w, h) * 0.5f;
                canvas.drawCircle(cx, cy, r, fillP);
            }

            if ("+".equals(glyph) || "-".equals(glyph)) {
                float d = Math.min(w, h);
                float arm = d * 0.275f;
                float stroke = Math.max(1.8f, d * 0.125f);
                glyphP.setStyle(Paint.Style.STROKE);
                glyphP.setStrokeWidth(stroke);
                glyphP.setStrokeCap(Paint.Cap.BUTT);
                canvas.drawLine(cx - arm, cy, cx + arm, cy, glyphP);
                if ("+".equals(glyph)) {
                    canvas.drawLine(cx, cy - arm, cx, cy + arm, glyphP);
                }
            } else if (!glyph.isEmpty()) {
                glyphP.setStyle(Paint.Style.FILL);
                float d = Math.min(w, h);
                glyphP.setTextSize(d * (isL || isR ? 0.62f : 0.58f));
                glyphP.getTextBounds(glyph, 0, glyph.length(), textBounds);
                float tx = cx - textBounds.exactCenterX() + (isL ? w * 0.03f : isR ? -w * 0.03f : 0f);
                float ty = cy - textBounds.exactCenterY();
                canvas.drawText(glyph, tx, ty, glyphP);
            }
        }
    }

    private static String dockDescription(int kind) {
        switch (kind) {
            case DockGlyph.ONLINE: return "Open All Software to browse, sort, and manage your library.";
            case DockGlyph.NEWS: return "Search for titles across your installed and discovered software.";
            case DockGlyph.ESHOP: return "Browse all Switch 1 and Switch 2 titles supported by Prism Native.";
            case DockGlyph.ALBUM: return "Monitor active shader builds, queued titles, and build history.";
            case DockGlyph.JOYCONS: return "Configure connected controllers, button layouts, and touch controls.";
            case DockGlyph.SETTINGS: return "Adjust display, graphics, dual-screen, library, and system preferences.";
            default: return "Turn off displays during long shader builds to protect OLED panels.";
        }
    }

    private static final class DockAction {
        final String label;
        final int kind, tint;
        final Runnable run;
        DockAction(String label, int kind, int tint, Runnable run) {
            this.label = label; this.kind = kind; this.tint = tint; this.run = run;
        }
    }

    /**
     * Unclipped soft circular Switch button disc with layered drop shadow, crisp fill, and hairline rim.
     * Drawn entirely inside its own padded bounds so HorizontalScrollView NEVER clips or slices the shadow.
     */
    private static final class SoftCircleDrawable extends Drawable {
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float shadowPad, rimW, dy;
        private final boolean dark;

        SoftCircleDrawable(Context c, int fillColor, int rimColor, boolean dark, float shadowPadPx, float rimDp) {
            this.shadowPad = shadowPadPx;
            this.dark = dark;
            float den = c.getResources().getDisplayMetrics().density;
            this.rimW = Math.max(1f, rimDp * den);
            this.dy = 1.6f * den;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(fillColor);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(rimW);
            rim.setColor(rimColor);
            shadow.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.min(b.width(), b.height()) * 0.5f - shadowPad;
            if (r <= 1f) return;

            // Ultra-subtle Switch soft circular shadow (zero hardware elevation clipping!)
            int baseAlpha = dark ? 22 : 12;
            for (int step = 3; step >= 1; step--) {
                float spread = (shadowPad * 0.55f) * (step / 3f);
                shadow.setColor(Color.argb(baseAlpha / step, 0, 0, 0));
                canvas.drawCircle(cx, cy + dy * (step / 2.4f), r + spread, shadow);
            }
            canvas.drawCircle(cx, cy, r, fill);
            canvas.drawCircle(cx, cy, r - rimW * 0.5f, rim);
        }

        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); rim.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); rim.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Mathematically exact 1:1 Nintendo Switch breathing focus ring (measured 60fps: 1000 ms cycle, #06BEC0 <-> #58FBE0, soft outer cyan glow, crisp white inner moat). */
    static final class PulsingFrameDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerWhite = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final RectF glowRf = new RectF();
        private final RectF innerRf = new RectF();
        private final int c1, c2;
        private final boolean oval, darkAccent;
        private final float strokePx, whiteGapPx, glowPadPx, radiusPx, ovalInsetPx;
        private boolean active;
        private boolean silent;
        private float phase = (float) (Math.PI * 0.67);
        private float fadeAlpha = 0f;
        private ValueAnimator anim;
        private ValueAnimator fadeOutAnim;

        PulsingFrameDrawable(Context c, int baseColor, int brightColor, boolean oval) {
            // Exact 60fps-measured Horizon OS RGB swing (#13B9CC <-> #5AFEDC) and pixel proportions (2.9dp stroke, 2.3dp white inner moat).
            boolean isDefaultCyan = Color.blue(baseColor) > 150 && Color.green(baseColor) > 130 && Color.red(baseColor) < 70;
            this.c1 = isDefaultCyan ? SwitchMotion.SWITCH_CYAN_BASE : baseColor;
            this.c2 = isDefaultCyan ? SwitchMotion.SWITCH_CYAN_BRIGHT : brightColor;
            this.oval = oval;
            this.strokePx = Math.max(2.5f, PUi.dp(c, 2.9f));
            this.whiteGapPx = Math.max(2.0f, PUi.dp(c, 2.3f));
            this.glowPadPx = Math.max(1.2f, PUi.dp(c, 1.8f));
            this.radiusPx = PUi.dp(c, 2.2f);
            this.ovalInsetPx = PUi.dp(c, 2.0f);
            double lum = (0.299 * Color.red(this.c1) + 0.587 * Color.green(this.c1) + 0.114 * Color.blue(this.c1)) / 255.0;
            this.darkAccent = lum < 0.35;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(strokePx);
            outerGlow.setStyle(Paint.Style.STROKE);
            outerGlow.setStrokeWidth(strokePx + glowPadPx * 1.4f);
            innerWhite.setStyle(Paint.Style.STROKE);
            innerWhite.setStrokeWidth(whiteGapPx);
            innerWhite.setColor(0xFFFFFFFF);
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(strokePx + PUi.dp(c, 2.0f));
            halo.setColor(0xDDFFFFFF);
        }

        boolean isActive() { return active; }

        void setSilent(boolean s) {
            silent = s;
            if (s) {
                if (anim != null) anim.cancel();
                if (fadeOutAnim != null) fadeOutAnim.cancel();
                fadeAlpha = 0f;
            }
            invalidateSelf();
        }

        void setActive(boolean on) {
            if (active == on) return;
            active = on;
            if (silent) {
                invalidateSelf();
                return;
            }
            if (on) {
                if (fadeOutAnim != null) fadeOutAnim.cancel();
                fadeAlpha = 1f;
                if (ValueAnimator.areAnimatorsEnabled()) {
                    phase = (float) (Math.PI * 0.67);   // starts mid-teal rising smoothly to #5AFEDC peak in ~140ms
                    if (anim == null) {
                        anim = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
                        anim.setDuration(1000);
                        anim.setInterpolator(new android.view.animation.LinearInterpolator());
                        anim.setRepeatCount(ValueAnimator.INFINITE);
                        anim.addUpdateListener(a -> { phase = (float) a.getAnimatedValue(); invalidateSelf(); });
                    }
                    anim.cancel();
                    anim.start();
                }
            } else {
                if (anim != null) anim.cancel();
                if (fadeOutAnim != null) fadeOutAnim.cancel();
                fadeAlpha = 0f;
            }
            invalidateSelf();
        }

        void stop() {
            if (anim != null) anim.cancel();
            if (fadeOutAnim != null) fadeOutAnim.cancel();
            fadeAlpha = 0f;
            phase = (float) (Math.PI * 0.67);
        }

        private static int lerpColor(int a, int b, float t) {
            int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
            int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
            int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
            return Color.rgb(r, g, bl);
        }

        @Override public void draw(Canvas canvas) {
            if (silent || (!active && fadeAlpha <= 0.01f)) return;
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float alpha = active ? 1f : fadeAlpha;
            int a255 = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
            float breath = 0.5f - 0.5f * (float) Math.cos(phase);
            int col = lerpColor(c1, c2, breath);
            int colTop = lerpColor(c1, c2, Math.max(0f, breath * 0.90f));
            int colBot = lerpColor(c1, c2, Math.min(1f, breath * 0.90f + 0.14f));
            p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.left, b.bottom,
                    (a255 << 24) | (colTop & 0x00FFFFFF), (a255 << 24) | (colBot & 0x00FFFFFF), android.graphics.Shader.TileMode.CLAMP));
            int glowAlpha = Math.round((22 + 28 * breath) * alpha);
            outerGlow.setColor((glowAlpha << 24) | (col & 0x00FFFFFF));
            innerWhite.setAlpha(a255);

            if (oval) {
                float inset = strokePx * 0.5f + ovalInsetPx;
                rf.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                if (darkAccent) canvas.drawOval(rf, halo);
                canvas.drawOval(rf, outerGlow);
                canvas.drawOval(rf, p);
            } else {
                float inset = strokePx * 0.5f;
                rf.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                glowRf.set(rf);
                float innerIn = strokePx + whiteGapPx * 0.5f - 0.5f;
                innerRf.set(b.left + innerIn, b.top + innerIn, b.right - innerIn, b.bottom - innerIn);
                if (darkAccent) canvas.drawRoundRect(rf, radiusPx, radiusPx, halo);
                canvas.drawRoundRect(glowRf, radiusPx, radiusPx, outerGlow);
                canvas.drawRoundRect(innerRf, Math.max(0.5f, radiusPx * 0.45f), Math.max(0.5f, radiusPx * 0.45f), innerWhite);
                canvas.drawRoundRect(rf, radiusPx, radiusPx, p);
            }
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 1:1 Nintendo Switch Home seamless infinite-loop marquee title view:
     * - Short titles stay centered and still directly above the focused tile.
     * - Long titles hold briefly (600 ms) so the start is readable, then scroll continuously left
     *   in a seamless infinite loop ("Title     Title     ") matching Horizon OS Home Menu.
     */
    private static final class SwitchMarqueeTitleView extends View implements android.view.Choreographer.FrameCallback {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float gapPx, speedPxPerSec;
        private String text = "";
        private float textWidth = 0f;
        private int maxWindowW = 0;
        private float offset = 0f;
        private long startNs = 0L, lastNs = 0L;
        private boolean running = false;

        SwitchMarqueeTitleView(Context c, int color, Typeface tf, float sp) {
            super(c);
            paint.setColor(color);
            paint.setTypeface(tf);
            paint.setTextSize(android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP, sp, c.getResources().getDisplayMetrics()));
            gapPx = PUi.dp(c, 52);
            speedPxPerSec = PUi.dp(c, 44);
            maxWindowW = PUi.dp(c, 260);
        }

        void setMaxWindowWidth(int px) {
            if (maxWindowW != px && px > 0) {
                maxWindowW = px;
                requestLayout();
                restartMarquee();
            }
        }

        String getText() { return text; }

        void setText(String s) {
            String next = s == null ? "" : s;
            if (next.equals(text)) return;
            text = next;
            textWidth = paint.measureText(text);
            requestLayout();
            restartMarquee();
        }

        private void restartMarquee() {
            offset = 0f;
            startNs = System.nanoTime();
            lastNs = startNs;
            boolean needScroll = isAttachedToWindow() && !text.isEmpty() && textWidth > maxWindowW;
            if (needScroll && !running) {
                running = true;
                android.view.Choreographer.getInstance().postFrameCallback(this);
            } else if (!needScroll && running) {
                running = false;
                android.view.Choreographer.getInstance().removeFrameCallback(this);
            }
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            restartMarquee();
        }

        @Override protected void onDetachedFromWindow() {
            if (running) {
                running = false;
                android.view.Choreographer.getInstance().removeFrameCallback(this);
            }
            super.onDetachedFromWindow();
        }

        @Override public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (textWidth <= getWidth() || getWidth() <= 0) {
                running = false;
                return;
            }
            long elapsedSinceStartMs = (frameTimeNanos - startNs) / 1_000_000L;
            if (elapsedSinceStartMs >= 600L) {
                float dt = Math.min(0.05f, Math.max(0f, (frameTimeNanos - lastNs) / 1_000_000_000f));
                float period = textWidth + gapPx;
                offset = (offset + speedPxPerSec * dt) % period;
                invalidate();
            }
            lastNs = frameTimeNanos;
            android.view.Choreographer.getInstance().postFrameCallback(this);
        }

        int desiredWidth() {
            return text.isEmpty() ? 0 : Math.min(maxWindowW, (int) Math.ceil(textWidth) + PUi.dp(getContext(), 4));
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            Paint.FontMetrics fm = paint.getFontMetrics();
            int h = (int) Math.ceil(fm.descent - fm.ascent) + PUi.dp(getContext(), 4);
            int w = desiredWidth();
            setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw) restartMarquee();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (text.isEmpty() || w <= 0 || h <= 0) return;
            canvas.save();
            canvas.clipRect(0, 0, w, h);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = (h - (fm.descent - fm.ascent)) * 0.5f - fm.ascent;
            if (textWidth <= maxWindowW || textWidth <= w) {
                float x = textWidth <= w ? (w - textWidth) * 0.5f : 0f;
                canvas.drawText(text, x, baseline, paint);
            } else {
                float period = textWidth + gapPx;
                float x1 = -offset;
                canvas.drawText(text, x1, baseline, paint);
                canvas.drawText(text, x1 + period, baseline, paint);
            }
            canvas.restore();
        }
    }

    /** Authentic Nintendo Switch cloud-with-down-arrow icon (used on build-needed titles). */
    static final class CloudDownloadGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        CloudDownloadGlyph(Context c, int color) {
            super(c);
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, h * 0.13f));
            path.reset();
            path.moveTo(w * 0.28f, h * 0.72f);
            path.lineTo(w * 0.22f, h * 0.72f);
            path.cubicTo(w * 0.08f, h * 0.72f, w * 0.08f, h * 0.42f, w * 0.24f, h * 0.40f);
            path.cubicTo(w * 0.28f, h * 0.14f, w * 0.66f, h * 0.14f, w * 0.72f, h * 0.38f);
            path.cubicTo(w * 0.92f, h * 0.38f, w * 0.92f, h * 0.72f, w * 0.76f, h * 0.72f);
            path.lineTo(w * 0.70f, h * 0.72f);
            canvas.drawPath(path, p);
            float cx = w * 0.5f;
            canvas.drawLine(cx, h * 0.42f, cx, h * 0.88f, p);
            canvas.drawLine(cx - w * 0.14f, h * 0.72f, cx, h * 0.88f, p);
            canvas.drawLine(cx + w * 0.14f, h * 0.72f, cx, h * 0.88f, p);
        }
    }

    /** Exact Nintendo Switch Home Menu circular applet icons (Online, News, eShop, Album, Joy-Cons, Settings, Power). */
    static final class DockGlyph extends View {
        static final int NEWS = 0, ESHOP = 1, ALBUM = 2, JOYCONS = 3, SETTINGS = 4, POWER = 5, ONLINE = 6;
        private final int kind, tint, cutColor;
        private final boolean badgeDot;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Typeface font;

        DockGlyph(Context c, int kind, int tint, int cutColor, boolean badgeDot) {
            super(c);
            this.kind = kind; this.tint = tint; this.cutColor = cutColor; this.badgeDot = badgeDot;
            this.font = OnyxTheme.switchFont(c);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setColor(tint);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);

            float sw = Math.max(1.5f, w * 0.088f);
            p.setStrokeWidth(sw);
            if (kind == ONLINE) {
                // Upright two-half white Split Dual Prism emblem (matches ic_launcher_foreground.xml)
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF);
                float sx = w / 108f, sy = h / 108f;
                Path left = new Path();
                left.moveTo(50.80f * sx, 27.80f * sy);
                left.quadTo(50.80f * sx, 25.00f * sy, 49.52f * sx, 27.49f * sy);
                left.lineTo(27.89f * sx, 69.78f * sy);
                left.quadTo(26.50f * sx, 72.50f * sy, 28.30f * sx, 74.98f * sy);
                left.lineTo(28.70f * sx, 75.53f * sy);
                left.quadTo(30.50f * sx, 78.00f * sy, 33.56f * sx, 78.00f * sy);
                left.lineTo(48.00f * sx, 78.00f * sy);
                left.quadTo(50.80f * sx, 78.00f * sy, 50.80f * sx, 75.20f * sy);
                left.close();
                canvas.drawPath(left, p);

                Path right = new Path();
                right.moveTo(58.48f * sx, 27.49f * sy);
                right.quadTo(57.20f * sx, 25.00f * sy, 57.20f * sx, 27.80f * sy);
                right.lineTo(57.20f * sx, 75.20f * sy);
                right.quadTo(57.20f * sx, 78.00f * sy, 60.00f * sx, 78.00f * sy);
                right.lineTo(74.44f * sx, 78.00f * sy);
                right.quadTo(77.50f * sx, 78.00f * sy, 79.30f * sx, 75.53f * sy);
                right.lineTo(79.70f * sx, 74.98f * sy);
                right.quadTo(81.50f * sx, 72.50f * sy, 80.11f * sx, 69.78f * sy);
                right.close();
                canvas.drawPath(right, p);
            } else if (kind == NEWS) {
                // 1:1 Switch News outline icon: coral-red outlined speech bubble with crisp bottom-left tail,
                // horizontal header bar divider, and subtle inner lines (exact match to Horizon OS screenshot)
                p.setStyle(Paint.Style.STROKE);
                Path bubble = new Path();
                float l = w * 0.10f, t = h * 0.14f, r = w * 0.90f, b = h * 0.74f, cr = w * 0.10f;
                bubble.moveTo(l + cr, t);
                bubble.lineTo(r - cr, t);
                bubble.quadTo(r, t, r, t + cr);
                bubble.lineTo(r, b - cr);
                bubble.quadTo(r, b, r - cr, b);
                bubble.lineTo(w * 0.42f, b);
                bubble.lineTo(w * 0.28f, h * 0.88f);
                bubble.lineTo(w * 0.28f, b);
                bubble.lineTo(l + cr, b);
                bubble.quadTo(l, b, l, b - cr);
                bubble.lineTo(l, t + cr);
                bubble.quadTo(l, t, l + cr, t);
                bubble.close();
                canvas.drawPath(bubble, p);
                // Crisp horizontal header divider line + subtle bottom detail ticks
                canvas.drawLine(l + sw * 0.4f, h * 0.42f, r - sw * 0.4f, h * 0.42f, p);
                p.setStrokeWidth(sw * 0.8f);
                canvas.drawLine(w * 0.24f, h * 0.58f, w * 0.46f, h * 0.58f, p);
                canvas.drawLine(w * 0.58f, h * 0.58f, w * 0.76f, h * 0.58f, p);
            } else if (kind == ESHOP) {
                // 1:1 Switch eShop outline icon: warm orange-amber outlined trapezoid tote with arched handle + eyelets
                p.setStyle(Paint.Style.STROKE);
                rf.set(w * 0.34f, h * 0.09f, w * 0.66f, h * 0.42f);
                canvas.drawArc(rf, 180f, 180f, false, p);
                Path bag = new Path();
                bag.moveTo(w * 0.20f, h * 0.27f);
                bag.lineTo(w * 0.80f, h * 0.27f);
                bag.lineTo(w * 0.87f, h * 0.83f);
                bag.quadTo(w * 0.87f, h * 0.89f, w * 0.80f, h * 0.89f);
                bag.lineTo(w * 0.20f, h * 0.89f);
                bag.quadTo(w * 0.13f, h * 0.89f, w * 0.13f, h * 0.83f);
                bag.close();
                canvas.drawPath(bag, p);
                // Two small eyelet rings inside top of bag where handle connects
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(w * 0.35f, h * 0.39f, w * 0.042f, p);
                canvas.drawCircle(w * 0.65f, h * 0.39f, w * 0.042f, p);
            } else if (kind == ALBUM) {
                // 1:1 Switch Album outline icon: sky-blue outlined landscape photo frame with twin mountain peaks + sun dot
                p.setStyle(Paint.Style.STROKE);
                rf.set(w * 0.09f, h * 0.17f, w * 0.91f, h * 0.83f);
                canvas.drawRoundRect(rf, w * 0.08f, w * 0.08f, p);
                // Outlined twin mountains meeting bottom frame
                Path mtn = new Path();
                mtn.moveTo(w * 0.12f, h * 0.78f);
                mtn.lineTo(w * 0.38f, h * 0.46f);
                mtn.lineTo(w * 0.56f, h * 0.66f);
                mtn.lineTo(w * 0.70f, h * 0.52f);
                mtn.lineTo(w * 0.88f, h * 0.78f);
                canvas.drawPath(mtn, p);
                // Crisp sun circle in upper right
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(w * 0.66f, h * 0.34f, w * 0.058f, p);
                if (badgeDot) {
                    p.setColor(0xFF00C8D6);
                    canvas.drawCircle(w * 0.90f, h * 0.16f, w * 0.11f, p);
                }
            } else if (kind == JOYCONS) {
                // Clean monochrome controller outline (classic gamepad silhouette)
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw * 0.95f);
                rf.set(w * 0.14f, h * 0.28f, w * 0.86f, h * 0.76f);
                canvas.drawRoundRect(rf, h * 0.24f, h * 0.24f, p);
                // Left D-pad cross
                canvas.drawLine(w * 0.26f, h * 0.52f, w * 0.40f, h * 0.52f, p);
                canvas.drawLine(w * 0.33f, h * 0.45f, w * 0.33f, h * 0.59f, p);
                // Right face button dots
                p.setStyle(Paint.Style.FILL);
                float dotR = w * 0.042f;
                canvas.drawCircle(w * 0.67f, h * 0.45f, dotR, p);
                canvas.drawCircle(w * 0.67f, h * 0.59f, dotR, p);
                canvas.drawCircle(w * 0.60f, h * 0.52f, dotR, p);
                canvas.drawCircle(w * 0.74f, h * 0.52f, dotR, p);
            } else if (kind == SETTINGS) {
                // 1:1 Switch System Settings outline Sunburst: thin hollow center ring + 8 crisp short radial rays
                float cx = w * 0.5f, cy = h * 0.5f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                canvas.drawCircle(cx, cy, w * 0.22f, p);
                p.setStrokeWidth(sw * 0.90f);
                for (int k = 0; k < 8; k++) {
                    double ang = k * Math.PI / 4.0;
                    canvas.drawLine(
                            cx + (float) Math.cos(ang) * (w * 0.28f), cy + (float) Math.sin(ang) * (h * 0.28f),
                            cx + (float) Math.cos(ang) * (w * 0.43f), cy + (float) Math.sin(ang) * (h * 0.43f), p);
                }
            } else {
                // 1:1 Switch Sleep Mode outline Power symbol
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sw);
                rf.set(w * 0.17f, h * 0.21f, w * 0.83f, h * 0.87f);
                canvas.drawArc(rf, -56f, 292f, false, p);
                canvas.drawLine(w * 0.5f, h * 0.09f, w * 0.5f, h * 0.47f, p);
            }
        }
    }

    /** Crisp 3-arc Switch Wi-Fi icon with strict internal bounds padding so top arcs NEVER clip. */
    private static final class WifiGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        WifiGlyphView(Context c, int col) { super(c); p.setColor(col); p.setStrokeCap(Paint.Cap.ROUND); }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float sw = Math.max(1.6f, Math.min(w, h) * 0.11f);
            float cx = w * 0.5f;
            float cy = h - sw * 1.4f;
            float maxR = Math.min(w * 0.46f, cy - sw * 1.1f);
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, Math.max(1.5f, sw * 0.85f), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            for (float frac : new float[]{0.36f, 0.68f, 1.0f}) {
                float rad = maxR * frac;
                rf.set(cx - rad, cy - rad, cx + rad, cy + rad);
                canvas.drawArc(rf, -135f, 90f, false, p);
            }
        }
    }

    private static final class BatteryGaugeView extends View {
        private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final int fg;
        private int level = 100;
        private boolean charging;

        BatteryGaugeView(Context c, int fg) {
            super(c);
            this.fg = fg;
            frame.setStyle(Paint.Style.STROKE);
            frame.setStrokeJoin(Paint.Join.MITER);
            frame.setStrokeWidth(Math.max(2.0f, PUi.dp(c, 2.15f)));
            frame.setColor(fg);
            fill.setStyle(Paint.Style.FILL);
        }

        void set(int pct, boolean chg) { level = pct; charging = chg; invalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            // Exact 1:1 Switch Battery (matched to status_crop.png): crisp 90-degree charcoal frame + generous inner gap + solid sharp nub
            float boltSpace = charging ? (w * 0.25f) : 0f;
            float battAreaW = w - boltSpace;
            float nubW = Math.max(2.5f, Math.round(battAreaW * 0.105f));
            float bodyW = Math.round(battAreaW - nubW);
            float sw = frame.getStrokeWidth();
            float topY = Math.round(h * 0.06f), botY = Math.round(h * 0.94f);
            rf.set(sw * 0.5f, topY + sw * 0.5f, bodyW - sw * 0.5f, botY - sw * 0.5f);
            canvas.drawRect(rf, frame);

            fill.setColor(fg);
            float nubTop = Math.round(h * 0.29f);
            float nubBot = Math.round(h * 0.71f);
            rf.set(bodyW, nubTop, battAreaW, nubBot);
            canvas.drawRect(rf, fill);

            // Switch Lime Green (#78C832) when charging, Red when low, else crisp fg
            fill.setColor(charging ? 0xFF78C832 : level <= 15 ? 0xFFE60012 : fg);
            float wellGap = Math.max(1.8f, sw * 0.95f);
            float pad = sw + wellGap;
            float maxW = Math.max(0f, bodyW - pad * 2f);
            float fw = maxW * (level / 100f);
            if (fw > 0.5f) {
                rf.set(pad, topY + pad, pad + fw, botY - pad);
                canvas.drawRect(rf, fill);
            }

            // Crisp lightning bolt immediately to the right of the battery nub when charging (1:1 match!)
            if (charging) {
                fill.setColor(fg);
                float bx = battAreaW + boltSpace * 0.18f;
                float bw = boltSpace * 0.72f;
                Path bolt = new Path();
                bolt.moveTo(bx + bw * 0.64f, h * 0.04f);
                bolt.lineTo(bx + bw * 0.14f, h * 0.54f);
                bolt.lineTo(bx + bw * 0.48f, h * 0.54f);
                bolt.lineTo(bx + bw * 0.32f, h * 0.96f);
                bolt.lineTo(bx + bw * 0.88f, h * 0.44f);
                bolt.lineTo(bx + bw * 0.52f, h * 0.44f);
                bolt.close();
                canvas.drawPath(bolt, fill);
            }
        }
    }

    /** Exact 1:1 Nintendo Switch 2x2 sharp-cornered hollow squares icon (Switch Home circle & All Software header) with authentic diagonal square-fill press wave. */
    static final class GridGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] cellFill = {0f, 0f, 0f, 0f};       // 0=TL, 1=TR, 2=BL, 3=BR
        private final float[] cellScale = {1f, 1f, 1f, 1f};
        private final int fillRgb;

        GridGlyphView(Context c, int col) {
            this(c, col, 0xFF9EAAB0);
        }

        GridGlyphView(Context c, int col, int fillCol) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.MITER);
            p.setColor(col);
            fillP.setStyle(Paint.Style.FILL);
            this.fillRgb = fillCol & 0x00FFFFFF;
        }

        private static float pulse(float t, float start, float end) {
            if (t <= start || t >= end) return 0f;
            float u = (t - start) / (end - start);
            double s = Math.sin(u * Math.PI);
            return (float) Math.pow(Math.max(0.0, s), 0.72);
        }

        /**
         * Exact 1:1 Nintendo Switch All Software button press sequence (~340 ms):
         * - Circle dips inward (1.0 -> 0.945 -> 1.015 -> 1.0) with pale aqua inner wash & subtle expanding cyan halo
         * - 2x2 squares fill & subtly pop in Switch's exact diagonal wave:
         *     1) Bottom-Right (0.00-0.34)
         *     2) Top-Left     (0.16-0.54)
         *     3) Top-Right + Bottom-Left together (0.38-0.86)
         */
        ValueAnimator playPressAnimation(View circleHost, View washOverlay, View haloOverlay, Runnable onComplete) {
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(340);
            va.setInterpolator(new LinearInterpolator());
            va.addUpdateListener(anim -> {
                float t = (float) anim.getAnimatedValue();
                // 1. Diagonal square fill & subtle pop wave (BR -> TL -> TR+BL)
                float fBR = pulse(t, 0.00f, 0.34f);
                float fTL = pulse(t, 0.16f, 0.54f);
                float fDiag = pulse(t, 0.38f, 0.86f);
                cellFill[0] = fTL;
                cellFill[1] = fDiag;
                cellFill[2] = fDiag;
                cellFill[3] = fBR;
                cellScale[0] = 1f + 0.10f * fTL;
                cellScale[1] = 1f + 0.10f * fDiag;
                cellScale[2] = 1f + 0.10f * fDiag;
                cellScale[3] = 1f + 0.10f * fBR;
                invalidate();

                // 2. Circle press dip & crisp spring back
                float sc;
                if (t < 0.18f) {
                    float u = t / 0.18f;
                    sc = 1f - 0.055f * (float) Math.sin(u * Math.PI * 0.5);
                } else if (t < 0.58f) {
                    float u = (t - 0.18f) / 0.40f;
                    float ease = 1f - (1f - u) * (1f - u);
                    sc = 0.945f + 0.070f * ease;
                } else {
                    float u = Math.min(1f, (t - 0.58f) / 0.28f);
                    sc = 1.015f - 0.015f * u;
                }
                if (circleHost != null) {
                    circleHost.setScaleX(sc);
                    circleHost.setScaleY(sc);
                }

                // 3. Pale aqua wash inside the white circle
                if (washOverlay != null) {
                    float wa = t < 0.12f ? (t / 0.12f) : Math.max(0f, 1f - (t - 0.12f) / 0.45f);
                    washOverlay.setAlpha(wa);
                }

                // 4. Subtle expanding outer cyan ring halo
                if (haloOverlay != null) {
                    if (t < 0.50f) {
                        float u = t / 0.50f;
                        float easeOut = 1f - (1f - u) * (1f - u);
                        haloOverlay.setAlpha(0.85f * (1f - easeOut));
                        float hs = 1.00f + 0.15f * easeOut;
                        haloOverlay.setScaleX(hs);
                        haloOverlay.setScaleY(hs);
                    } else {
                        haloOverlay.setAlpha(0f);
                    }
                }
            });
            va.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;
                @Override public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                    resetVisuals(circleHost, washOverlay, haloOverlay);
                }
                @Override public void onAnimationEnd(Animator animation) {
                    resetVisuals(circleHost, washOverlay, haloOverlay);
                    if (!cancelled && onComplete != null) onComplete.run();
                }
            });
            va.start();
            return va;
        }

        private void resetVisuals(View circleHost, View washOverlay, View haloOverlay) {
            for (int i = 0; i < 4; i++) { cellFill[i] = 0f; cellScale[i] = 1f; }
            invalidate();
            if (circleHost != null) { circleHost.setScaleX(1f); circleHost.setScaleY(1f); }
            if (washOverlay != null) washOverlay.setAlpha(0f);
            if (haloOverlay != null) { haloOverlay.setAlpha(0f); haloOverlay.setScaleX(1f); haloOverlay.setScaleY(1f); }
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float sz = Math.min(w, h) * 0.92f;
            float ox = (w - sz) * 0.5f;
            float oy = (h - sz) * 0.5f;
            float sw = Math.max(1.8f, sz * 0.092f);
            p.setStrokeWidth(sw);
            float gap = sz * 0.115f;
            float cell = (sz - gap - sw * 2f) * 0.5f;
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 2; col++) {
                    int idx = row * 2 + col;
                    float x = ox + sw * 0.5f + col * (cell + gap + sw);
                    float y = oy + sw * 0.5f + row * (cell + gap + sw);
                    float sc = cellScale[idx];
                    float fill = cellFill[idx];
                    if (sc != 1f) {
                        canvas.save();
                        canvas.scale(sc, sc, x + cell * 0.5f, y + cell * 0.5f);
                    }
                    if (fill > 0.01f) {
                        fillP.setColor((Math.min(255, Math.round(255f * fill)) << 24) | fillRgb);
                        canvas.drawRect(x, y, x + cell, y + cell, fillP);
                    }
                    canvas.drawRect(x, y, x + cell, y + cell, p);
                    if (sc != 1f) canvas.restore();
                }
            }
        }
    }

    /** Exact 1:1 Nintendo Switch Pro Controller + 4 Player LEDs icon (bottom-left of reference video). */
    static final class ConsoleGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private final int fg, bg;
        ConsoleGlyphView(Context c, int fg, int bg) { super(c); this.fg = fg; this.bg = bg; }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setStyle(Paint.Style.FILL);

            // Top-left 4 tiny square player LEDs (1st = Switch Lime Green #76C720, 2..4 = muted gray)
            float ledSz = Math.max(2f, h * 0.13f);
            float ledGap = ledSz * 0.55f;
            float ledX = w * 0.08f;
            float ledY = h * 0.04f;
            for (int i = 0; i < 4; i++) {
                p.setColor(i == 0 ? 0xFF76C720 : 0xFFAFAFB6);
                float x = ledX + i * (ledSz + ledGap);
                canvas.drawRect(x, ledY, x + ledSz, ledY + ledSz, p);
            }

            // Switch Pro Controller body silhouette (below LEDs)
            float top = h * 0.28f;
            float bh = h - top;
            p.setColor(fg);
            path.reset();
            path.moveTo(w * 0.24f, top);
            path.lineTo(w * 0.76f, top);
            // Right shoulder + angled grip
            path.cubicTo(w * 0.90f, top, w * 0.98f, top + bh * 0.28f, w * 0.96f, top + bh * 0.78f);
            path.cubicTo(w * 0.95f, top + bh * 0.98f, w * 0.79f, top + bh * 1.02f, w * 0.72f, top + bh * 0.80f);
            path.lineTo(w * 0.66f, top + bh * 0.68f);
            path.lineTo(w * 0.34f, top + bh * 0.68f);
            path.lineTo(w * 0.28f, top + bh * 0.80f);
            // Left angled grip + shoulder
            path.cubicTo(w * 0.21f, top + bh * 1.02f, w * 0.05f, top + bh * 0.98f, w * 0.04f, top + bh * 0.78f);
            path.cubicTo(w * 0.02f, top + bh * 0.28f, w * 0.10f, top, w * 0.24f, top);
            path.close();
            canvas.drawPath(path, p);

            // Crisp light stick / button cutouts matching Switch Pro Controller silhouette
            p.setColor(bg);
            // Left stick
            canvas.drawCircle(w * 0.26f, top + bh * 0.30f, bh * 0.11f, p);
            // Right ABXY cluster dots
            float dr = bh * 0.052f;
            canvas.drawCircle(w * 0.74f, top + bh * 0.20f, dr, p);
            canvas.drawCircle(w * 0.74f, top + bh * 0.40f, dr, p);
            canvas.drawCircle(w * 0.67f, top + bh * 0.30f, dr, p);
            canvas.drawCircle(w * 0.81f, top + bh * 0.30f, dr, p);
            // Tiny D-pad & right stick lower hints
            canvas.drawCircle(w * 0.39f, top + bh * 0.50f, bh * 0.075f, p);
            canvas.drawCircle(w * 0.61f, top + bh * 0.50f, bh * 0.085f, p);
        }
    }
}

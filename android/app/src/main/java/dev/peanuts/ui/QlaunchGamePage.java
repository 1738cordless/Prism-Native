package dev.peanuts.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;
import dev.onyx.ui.SwitchMotion;

/**
 * 1:1 Nintendo Switch Horizon OS Software Options screen for {@link GamePage} (opened by pressing Y on a game):
 * - Exact Nintendo Switch Basic White (#EBEBEB) / Basic Black (#2D2D2D) / OLED (#000000) theme surface
 * - Fixed top header with small square game icon, game title, version/publisher meta, and 1 px rule
 * - Fixed left sidebar (32.2% width, sideBg) with framed square game cover art, play time, prominent
 *   "Start Software" Switch button, optional shader update row, hairline divider, and Switch category
 *   sidebar (Graphics, Mods & Cheats, Saves, Game options, Controls, Companion, Files, Help, Advanced)
 *   with Switch Blue (#3150F0 / #56E2D8) active left bar
 * - Right scrolling detail pane hosting live restyled rows for the selected area (zero emoji tiles,
 *   zero banana cards, instant 0 ms category switching, breathing cyan #13B9CC <-> #5AFEDC square cursor)
 * - Fixed bottom Pro Controller footer ((Y) Start Software · (B) Back · (A) OK) with smooth
 *   130 ms enter / 95 ms exit stationary-footer cross-fades.
 */
final class QlaunchGamePage {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final Set<String> INLINE = Set.of(
            "GPU driver", "Resolution", "Window", "3D scene", "Upscaling quality", "Graphics quality",
            "Console mode", "Resolution scale", "Upscaler", "Motion clarity", "Sharpness",
            "Temporal sharpness", "FSR sharpness", "Display", "Aspect ratio", "Frame rate cap",
            "Dynamic resolution", "Game language", "Time of day", "Button mapping", "Motion sensitivity",
            "Second screen", "Keys profile", "Firmware profile", "Played"
    );

    private final Activity a;
    private final GamePage.Facts facts;
    private final boolean dark;
    private final Typeface font;
    private final int bg, sideBg, text, quiet, ink, bar, frame, frameBright, fill, rule, hairline, danger;
    private final float scale;
    private final List<RowSurface> surfaces = new ArrayList<>();
    private final Map<String, LinearLayout> areaPages = new HashMap<>();
    private final Map<String, java.util.function.Supplier<LinearLayout>> areaBuilders = new HashMap<>();
    private final Map<String, TextView> categoryEntries = new HashMap<>();
    private final List<String> shown;
    private final java.util.function.Consumer<String> onAreaChanged;

    private ScrollView sideScroll, optionsScroll;
    private LinearLayout optionsHost;
    private View mountedTop, mountedSide, mountedDivider, mountedOptions;
    private View playBtn, yHintView, lastOptionsFocus;
    private String currentArea;
    private Runnable pendingAreaSwap;
    private android.os.MessageQueue.IdleHandler prewarmIdle;
    private long lastNavInputMs;
    private ValueAnimator sharedPulseAnim;
    private Drawable activePulseSurface;
    private float sharedPulsePhase;
    private boolean exiting;

    QlaunchGamePage(Activity a, GamePage.Facts facts, List<String> shown, String initialArea,
                    java.util.function.Consumer<String> onAreaChanged) {
        this.a = a;
        this.facts = facts;
        this.shown = new ArrayList<>(shown);
        this.onAreaChanged = onAreaChanged;
        this.currentArea = (initialArea != null && shown.contains(initialArea))
                ? initialArea
                : (shown.isEmpty() ? GameAreas.GRAPHICS : shown.get(0));
        this.dark = OnyxTheme.dark(a);
        this.font = OnyxTheme.switchFont(a);
        this.bg = OnyxTheme.bg(a);
        this.sideBg = OnyxTheme.style(a) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        this.text = dark ? 0xFFF7F7F7 : 0xFF232323;
        this.quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        this.ink = OnyxTheme.focusInk(a);
        this.bar = ink;
        this.frame = OnyxTheme.focusBase(a);
        this.frameBright = OnyxTheme.focusBright(a);
        this.fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        this.rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        this.hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        this.danger = dark ? 0xFFFF6B6B : 0xFFD93025;

        Rect full = QlaunchHome.fullDisplayBounds(a);
        float d = Math.max(1f, a.getResources().getDisplayMetrics().density);
        float wDp = full.width() / d;
        float hDp = full.height() / d;
        this.scale = Math.max(0.78f, Math.min(1.25f, Math.min(wDp / 960f, hDp / 540f)));
    }

    int px(float units) { return PUi.dp(a, units * scale); }
    private static int optionsStart(int width) { return Math.round(width * 0.367f); }
    private static int optionsEnd(int width) { return Math.round(width * 0.929f); }
    private int paneDp(int widthDp) { return optionsEnd(widthDp) - optionsStart(widthDp); }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
        v.setSoundEffectsEnabled(false);
    }

    private void attachNavSound(View v, boolean dock) {
        if (v == null || v.getOnFocusChangeListener() != null) return;
        v.setOnFocusChangeListener((view, has) -> {
            if (has) {
                if (dock) OnyxSounds.playDock(a);
                else OnyxSounds.playNav(a);
            }
        });
    }

    private TextView label(CharSequence name, float size, int color) {
        TextView t = new TextView(a);
        t.setText(name);
        face(t, size, color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void face(TextView t, float size, int color) {
        t.setTypeface(font);
        t.setTextSize(size * scale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
    }

    private View line(boolean strong) {
        View v = new View(a);
        v.setBackgroundColor(strong ? rule : hairline);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    String currentArea() { return currentArea; }
    View playView() { return playBtn; }
    View sideView() { return sideScroll; }

    /** Register a lazy area builder so only the active area is built on open (zero startup lag on Y). */
    void registerLazyArea(String key, java.util.function.Supplier<LinearLayout> bodySupplier) {
        areaBuilders.put(key, bodySupplier);
    }

    /** Ensure the page for {@code key} is built and restyled once, then cached. */
    private LinearLayout ensureAreaPage(String key) {
        LinearLayout existing = areaPages.get(key);
        if (existing != null) return existing;
        java.util.function.Supplier<LinearLayout> sup = areaBuilders.remove(key);
        if (sup == null) return null;
        LinearLayout body = sup.get();
        if (body == null) return null;
        registerArea(key, body);
        return areaPages.get(key);
    }

    /** Register a pre-built area body and restyle it into native Switch OS UI. */
    void registerArea(String key, LinearLayout body) {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, px(16), 0, px(24));

        GameAreas.Area ar = GameAreas.area(key);
        if (ar != null) {
            TextView title = label(ar.label, 20.5f, text);
            title.setAccessibilityHeading(true);
            title.setPadding(px(14), 0, px(14), px(4));
            page.addView(title, new LinearLayout.LayoutParams(MATCH, WRAP));

            if (ar.line != null && !ar.line.isEmpty()) {
                TextView desc = label(ar.line, 13.5f, quiet);
                desc.setLineSpacing(0f, 1.2f);
                desc.setPadding(px(14), 0, px(14), px(12));
                page.addView(desc, new LinearLayout.LayoutParams(MATCH, WRAP));
            }
            page.addView(line(false));
        }

        restyleTree(body, true);
        page.addView(body, new LinearLayout.LayoutParams(MATCH, WRAP));
        areaPages.put(key, page);
    }

    /** Mount the full Switch Horizon OS chrome onto MainActivity's ScrollView/FrameLayout host. */
    void mount(LinearLayout scrollChild, LinearLayout paneHost, View shaderCard, Runnable onShaderClick, Runnable onBack, java.util.function.Function<KeyEvent, Boolean> onPlayKey) {
        ScrollView options = (ScrollView) scrollChild.getParent();
        FrameLayout host = (FrameLayout) options.getParent();
        int at = host.indexOfChild(options);
        View scrim = at + 1 < host.getChildCount() ? host.getChildAt(at + 1) : null;
        if (scrim != null) scrim.setVisibility(View.GONE);

        this.optionsScroll = options;
        this.optionsHost = paneHost;

        options.setBackgroundColor(bg);
        options.setClipToPadding(true);
        options.setFocusable(false);
        options.setOverScrollMode(View.OVER_SCROLL_NEVER);
        dev.onyx.ui.SwitchScrollFocus.attach(options, px(48));

        // ---- Top Header ----
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(bg);

        LinearLayout titleRow = PUi.row(a);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(px(27), 0, px(22), 0);

        ImageView headIcon = new ImageView(a);
        headIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        headIcon.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(2)); }
        });
        headIcon.setClipToOutline(true);
        headIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        headIcon.setBackgroundColor(dark ? 0xFF3E3E3E : 0xFFDDDDDD);
        titleRow.addView(headIcon, new LinearLayout.LayoutParams(px(36), px(36)));

        TextView titleTv = label(facts.name, 22, text);
        titleTv.setAccessibilityHeading(true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setPadding(px(14), 0, px(12), 0);
        titleRow.addView(titleTv, PUi.weight());

        if (dev.onyx.ui.DualScreenBadge.isSwitch2(facts.titleId)) {
            TextView s2Badge = dev.onyx.ui.DualScreenBadge.s2Pill(a, font, scale);
            LinearLayout.LayoutParams s2lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            s2lp.setMarginEnd(px(10));
            titleRow.addView(s2Badge, s2lp);
        }
        // Dual-screen companion symbol (shown ONLY inside the Y Software Options menu for games that actually have a companion)
        if (Library.hasDualScreenCompanion(a, facts.titleId)) {
            LinearLayout dsBadge = dev.onyx.ui.DualScreenBadge.pill(a, ink, dark, font, scale);
            LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(WRAP, WRAP);
            dslp.setMarginEnd(px(10));
            titleRow.addView(dsBadge, dslp);
        }
        // Silently prefetch HD wallpaper + logo for Smooth Experience launch screen
        LaunchArt.prefetch(a, facts.titleId, facts.name);

        TextView metaTv = label("", 13.5f, quiet);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        metaTv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        titleRow.addView(metaTv, new LinearLayout.LayoutParams(WRAP, WRAP));

        top.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(65)));
        top.addView(line(true));

        // ---- Left Sidebar (Cover + Play + Category List) ----
        sideScroll = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;   // SwitchScrollFocus owns smooth cursor tracking with zero 1-frame snap jumps
            }
            @Override public View focusSearch(View focused, int dir) {
                if (dir == FOCUS_RIGHT) {
                    flushPendingArea();
                    View t = rightFocusTarget();
                    if (t != null) return t;
                    return focused;
                }
                if (dir == FOCUS_LEFT) return focused;
                View next = super.focusSearch(focused, dir);
                if ((dir == FOCUS_UP || dir == FOCUS_DOWN) && next != null && !GamePage.isIn(next, this)) return focused;
                return next;
            }
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                return Boolean.TRUE.equals(onPlayKey.apply(e)) || super.dispatchKeyEvent(e);
            }
        };
        sideScroll.setBackgroundColor(sideBg);
        sideScroll.setClipToPadding(true);
        sideScroll.setFocusable(false);
        sideScroll.setVerticalScrollBarEnabled(false);
        sideScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        dev.onyx.ui.SwitchScrollFocus.attach(sideScroll, px(44));

        LinearLayout sideCol = new LinearLayout(a);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setPadding(0, px(16), 0, px(18));

        // Cover card at top of sidebar (authentic Switch '+' Software Options header)
        LinearLayout coverBlock = new LinearLayout(a);
        coverBlock.setOrientation(LinearLayout.VERTICAL);
        coverBlock.setGravity(Gravity.CENTER_HORIZONTAL);
        coverBlock.setPadding(px(6), 0, px(6), px(12));

        FrameLayout coverWrap = new FrameLayout(a);
        GradientDrawable coverFrame = new GradientDrawable();
        coverFrame.setColor(dark ? 0xFF3E3E3E : 0xFFFFFFFF);
        coverFrame.setStroke(Math.max(1, px(1)), hairline);
        coverFrame.setCornerRadius(px(2));
        coverWrap.setBackground(coverFrame);
        int cPad = Math.max(1, px(1));
        coverWrap.setPadding(cPad, cPad, cPad, cPad);

        ImageView sideCover = new ImageView(a);
        sideCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        sideCover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(2)); }
        });
        sideCover.setClipToOutline(true);
        sideCover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sideCover.setBackgroundColor(dark ? 0xFF3B3F46 : 0xFFE0E3E8);
        coverWrap.addView(sideCover, new FrameLayout.LayoutParams(MATCH, MATCH));
        int coverSize = px(120);
        coverBlock.addView(coverWrap, new LinearLayout.LayoutParams(coverSize, coverSize));

        if (facts.edition) {
            TextView ed = label("Switch 2 Edition", 11.5f, ink);
            ed.setPadding(px(8), px(2), px(8), px(2));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor((ink & 0x00FFFFFF) | (dark ? 0x26000000 : 0x18000000));
            pill.setCornerRadius(px(3));
            ed.setBackground(pill);
            LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            edLp.topMargin = px(8);
            coverBlock.addView(ed, edLp);
        }

        CharSequence played = dev.peanuts.launch.PlayTime.line(a, facts.titleId);
        if (played != null) {
            TextView pt = label(played, 12.5f, quiet);
            pt.setGravity(Gravity.CENTER_HORIZONTAL);
            pt.setMaxLines(2);
            pt.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            ptLp.topMargin = px(6);
            coverBlock.addView(pt, ptLp);
        }

        if (facts.play != null) {
            LinearLayout startRow = new LinearLayout(a);
            startRow.setOrientation(LinearLayout.HORIZONTAL);
            startRow.setGravity(Gravity.CENTER_VERTICAL);
            startRow.setMinimumHeight(px(46));
            startRow.setPadding(px(14), px(8), px(12), px(8));
            startRow.setFocusable(true);
            startRow.setClickable(true);
            ownFocus(startRow);
            RowSurface playSurf = new RowSurface(false, false, true);
            surfaces.add(playSurf);
            startRow.setBackground(playSurf);

            ImageView playIc = new ImageView(a);
            playIc.setImageResource(R.drawable.ic_play);
            playIc.setColorFilter(ink);
            playIc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(px(18), px(18));
            icLp.setMarginEnd(px(8));
            startRow.addView(playIc, icLp);

            TextView playTv = label("Start Software", 15.5f, ink);
            playTv.setSingleLine(true);
            startRow.addView(playTv, PUi.weight());
            startRow.setOnClickListener(Feel.launch(v -> { dev.peanuts.local.LocalStart.clear(a); facts.play.run(); }));
            attachNavSound(startRow, true);
            playBtn = startRow;

            LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            playLp.topMargin = px(10);
            coverBlock.addView(startRow, playLp);

            // Peanuts Local (LDN multiplayer): show "Play Together" when the game supports local wireless
            if (facts.gameDir != null && facts.packDir != null) {
                Runnable again = facts.again;
                Boolean localOn = dev.peanuts.local.PlayTogether.offered(facts.titleId, facts.packDir, () -> {
                    if (again != null && sideScroll != null && sideScroll.isAttachedToWindow()) again.run();
                });
                if (Boolean.TRUE.equals(localOn)) {
                    LinearLayout localRow = new LinearLayout(a);
                    localRow.setOrientation(LinearLayout.HORIZONTAL);
                    localRow.setGravity(Gravity.CENTER_VERTICAL);
                    localRow.setMinimumHeight(px(42));
                    localRow.setPadding(px(14), px(6), px(12), px(6));
                    localRow.setFocusable(true);
                    localRow.setClickable(true);
                    ownFocus(localRow);
                    RowSurface localSurf = new RowSurface(false, false, false);
                    surfaces.add(localSurf);
                    localRow.setBackground(localSurf);

                    TextView localTv = label(dev.peanuts.local.LocalText.PLAY_TOGETHER, 14f, ink);
                    localTv.setSingleLine(true);
                    localRow.addView(localTv, PUi.weight());
                    localRow.setOnClickListener(v -> {
                        OnyxSounds.playClick(a);
                        dev.peanuts.local.PlayTogether.open(a, facts.titleId, facts.name, facts.gameDir, facts.packDir, facts.play);
                    });
                    attachNavSound(localRow, true);
                    LinearLayout.LayoutParams locLp = new LinearLayout.LayoutParams(MATCH, WRAP);
                    locLp.topMargin = px(6);
                    coverBlock.addView(localRow, locLp);
                }
            }
        } else if (facts.sheet != null && facts.sheet.primary() != null) {
            GameSheet.Primary pr = facts.sheet.primary();
            LinearLayout buildRow = new LinearLayout(a);
            buildRow.setOrientation(LinearLayout.HORIZONTAL);
            buildRow.setGravity(Gravity.CENTER_VERTICAL);
            buildRow.setMinimumHeight(px(46));
            buildRow.setPadding(px(14), px(8), px(12), px(8));
            buildRow.setFocusable(true);
            buildRow.setClickable(true);
            buildRow.setEnabled(pr.enabled);
            buildRow.setAlpha(pr.enabled ? 1f : 0.45f);
            ownFocus(buildRow);
            RowSurface buildSurf = new RowSurface(false, false, true);
            surfaces.add(buildSurf);
            buildRow.setBackground(buildSurf);

            ImageView bIc = new ImageView(a);
            bIc.setImageResource(pr.icon != 0 ? pr.icon : R.drawable.ic_build);
            bIc.setColorFilter(ink);
            bIc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(px(18), px(18));
            icLp.setMarginEnd(px(8));
            buildRow.addView(bIc, icLp);

            TextView bTv = label(pr.label, 15.5f, ink);
            bTv.setSingleLine(true);
            buildRow.addView(bTv, PUi.weight());
            buildRow.setOnClickListener(Feel.heavy(v -> pr.run.run()));
            attachNavSound(buildRow, true);
            playBtn = buildRow;

            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            bLp.topMargin = px(10);
            coverBlock.addView(buildRow, bLp);

            if (pr.line != null && !pr.line.isEmpty()) {
                TextView sub = label(pr.line, 11.5f, quiet);
                sub.setGravity(Gravity.CENTER_HORIZONTAL);
                sub.setMaxLines(2);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(MATCH, WRAP);
                sLp.topMargin = px(4);
                coverBlock.addView(sub, sLp);
            }
        } else if (facts.missing != null) {
            TextView m = label(facts.missing, 12.5f, quiet);
            m.setGravity(Gravity.CENTER_HORIZONTAL);
            m.setMaxLines(4);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            mLp.topMargin = px(8);
            coverBlock.addView(m, mLp);
        }

        if (shaderCard != null && onShaderClick != null) {
            TextView sh = label("Shader update available", 13f, ink);
            sh.setGravity(Gravity.CENTER);
            sh.setMinimumHeight(px(38));
            sh.setPadding(px(10), px(6), px(10), px(6));
            sh.setFocusable(true);
            sh.setClickable(true);
            ownFocus(sh);
            RowSurface shSurf = new RowSurface(false, false, false);
            surfaces.add(shSurf);
            sh.setBackground(shSurf);
            sh.setOnClickListener(v -> { OnyxSounds.playClick(a); onShaderClick.run(); });
            attachNavSound(sh, true);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            shLp.topMargin = px(6);
            coverBlock.addView(sh, shLp);
        }

        sideCol.addView(coverBlock, new LinearLayout.LayoutParams(MATCH, WRAP));
        sideCol.addView(line(false));

        // Category entries (exact QlaunchSettings sidebar style!)
        categoryEntries.clear();
        for (int i = 0; i < shown.size(); i++) {
            String key = shown.get(i);
            GameAreas.Area ar = GameAreas.area(key);
            if (ar == null) continue;
            TextView entry = label(ar.label, 17, text);
            entry.setMinHeight(px(48));
            entry.setMaxLines(2);
            entry.setPadding(px(18), px(4), px(6), px(4));
            entry.setFocusable(true);
            entry.setClickable(true);
            ownFocus(entry);
            RowSurface surf = new RowSurface(false, true, false);
            surfaces.add(surf);
            entry.setBackground(surf);
            entry.setOnClickListener(v -> {
                OnyxSounds.playClick(a);
                cancelPendingArea();
                selectArea(key, true);
            });
            entry.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    lastNavInputMs = android.os.SystemClock.uptimeMillis();
                    OnyxSounds.playDock(a);
                    if (!key.equals(currentArea)) {
                        // Already-built areas switch at 0 ms instantaneously; unbuilt areas debounce briefly (32 ms)
                        // so rapid sweeps skip intermediate disk work while stopping on any tab updates immediately.
                        if (areaPages.containsKey(key)) {
                            cancelPendingArea();
                            selectArea(key, false);
                        } else {
                            currentArea = key;
                            for (Map.Entry<String, TextView> e : categoryEntries.entrySet()) {
                                boolean sel = key.equals(e.getKey());
                                e.getValue().setSelected(sel);
                                e.getValue().setTextColor(sel ? ink : text);
                            }
                            cancelPendingArea();
                            pendingAreaSwap = () -> {
                                pendingAreaSwap = null;
                                if (!exiting && key.equals(currentArea)) selectArea(key, false);
                            };
                            if (sideScroll != null) sideScroll.postDelayed(pendingAreaSwap, 32L);
                            else selectArea(key, false);
                        }
                    }
                }
            });
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
            if (i == 0) ep.topMargin = px(6);
            sideCol.addView(entry, ep);
            categoryEntries.put(key, entry);
        }

        // Switch-themed red "Delete Software" button at the very bottom for already-built games
        if (facts.play != null) {
            LinearLayout.LayoutParams divDelLp = new LinearLayout.LayoutParams(MATCH, 1);
            divDelLp.topMargin = px(12);
            divDelLp.bottomMargin = px(10);
            sideCol.addView(line(false), divDelLp);

            LinearLayout delRow = new LinearLayout(a);
            delRow.setOrientation(LinearLayout.HORIZONTAL);
            delRow.setGravity(Gravity.CENTER_VERTICAL);
            delRow.setMinimumHeight(px(46));
            delRow.setPadding(px(16), px(8), px(12), px(8));
            delRow.setFocusable(true);
            delRow.setClickable(true);
            ownFocus(delRow);
            RowSurface delSurf = new RowSurface(false, false, true);
            surfaces.add(delSurf);
            delRow.setBackground(delSurf);

            Drawable trashIc = Icons.get(a, "trash", Icons.Ink.NORMAL);
            if (trashIc != null) {
                trashIc = trashIc.mutate();
                trashIc.setTint(danger);
                ImageView delIc = new ImageView(a);
                delIc.setImageDrawable(trashIc);
                delIc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(px(18), px(18));
                icLp.setMarginEnd(px(10));
                delRow.addView(delIc, icLp);
            }

            TextView delTv = label("Delete Software", 15.5f, danger);
            delTv.setSingleLine(true);
            delRow.addView(delTv, PUi.weight());
            delRow.setOnClickListener(v -> {
                Bitmap cov = Library.cachedIcon(facts.titleId);
                File gDir = facts.gameDir != null && !facts.gameDir.isEmpty() ? new File(facts.gameDir) : null;
                File pDir = facts.packDir != null && !facts.packDir.isEmpty() ? new File(facts.packDir) : null;
                dev.onyx.ui.SwitchDeleteDialog.show(a, facts.titleId, facts.name, gDir, pDir, cov, onBack);
            });
            attachNavSound(delRow, true);
            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            delLp.leftMargin = px(6);
            delLp.rightMargin = px(6);
            sideCol.addView(delRow, delLp);
        }

        sideScroll.addView(sideCol, new FrameLayout.LayoutParams(MATCH, WRAP));

        // ---- Vertical Divider ----
        View sideDivider = new View(a);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);

        // ---- Bottom Switch Footer ----
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));

        LinearLayout hints = PUi.row(a);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(px(27), 0, px(22), 0);

        ImageView pad = new ImageView(a);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(34), px(34)));
        hints.addView(PUi.spacer(a));

        if (facts.play != null) {
            yHintView = prompt("Y", "Start Software", () -> { if (playBtn != null) playBtn.performClick(); });
            hints.addView(yHintView);
        } else if (facts.sheet != null && facts.sheet.primary() != null && facts.sheet.primary().enabled) {
            yHintView = prompt("Y", facts.sheet.primary().label, () -> { if (playBtn != null) playBtn.performClick(); });
            hints.addView(yHintView);
        }
        hints.addView(prompt("B", "Back", onBack));
        hints.addView(prompt("A", "OK", () -> {
            View f = a.getCurrentFocus();
            if (f != null && f.isClickable()) f.performClick();
        }));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(53)));

        // Load cover bitmap & metadata
        loadCoverAndMeta(headIcon, sideCover, metaTv);

        // Attach chrome to host FrameLayout
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(0, MATCH, Gravity.TOP | Gravity.LEFT);
        FrameLayout.LayoutParams divLp = new FrameLayout.LayoutParams(1, MATCH, Gravity.TOP | Gravity.LEFT);
        host.addView(sideScroll, leftLp);
        host.addView(sideDivider, divLp);
        host.addView(top, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        host.addView(footer, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));

        mountedTop = top;
        mountedSide = sideScroll;
        mountedDivider = sideDivider;
        mountedOptions = options;
        exiting = false;

        // Wire right-pane FocusSearch / Y-key interceptor via optionsHost wrapper
        options.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int width = Math.max(1, a.getResources().getDisplayMetrics().widthPixels - safe.left - safe.right);
            int edge = Math.round(width * 0.024f);
            top.setPadding(safe.left + edge, safe.top, safe.right + edge, 0);
            footer.setPadding(safe.left + edge, 0, safe.right + edge, safe.bottom);
            leftLp.leftMargin = safe.left;
            leftLp.width = Math.round(width * 0.322f);
            leftLp.topMargin = safe.top + px(65) + 1;
            leftLp.bottomMargin = safe.bottom + px(53) + 1;
            sideScroll.setLayoutParams(leftLp);
            sideScroll.setPadding(Math.round(width * 0.036f), 0, Math.round(width * 0.020f), 0);
            divLp.leftMargin = safe.left + leftLp.width;
            divLp.topMargin = leftLp.topMargin;
            divLp.bottomMargin = leftLp.bottomMargin;
            sideDivider.setLayoutParams(divLp);
            options.setPadding(
                    safe.left + optionsStart(width),
                    leftLp.topMargin,
                    safe.right + width - optionsEnd(width),
                    leftLp.bottomMargin);
            return in;
        });
        host.requestApplyInsets();

        // Build and attach ONLY the active initial area so pressing Y opens instantaneously;
        // other categories are built lazily on first visit and cached.
        optionsHost.removeAllViews();
        LinearLayout initialPage = ensureAreaPage(currentArea);
        if (initialPage != null) {
            if (initialPage.getParent() instanceof ViewGroup) ((ViewGroup) initialPage.getParent()).removeView(initialPage);
            initialPage.setVisibility(View.VISIBLE);
            optionsHost.addView(initialPage, new LinearLayout.LayoutParams(MATCH, WRAP));
        }

        // Show initial area
        selectArea(currentArea, false);

        // Snappy 115 ms enter fade (0 ms delay so there is zero white-screen wait)
        for (View p : new View[] { top, sideScroll, sideDivider, options }) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setDuration(115).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        }

        // Initial controller focus onto active sidebar category
        sideScroll.post(() -> {
            if (!sideScroll.isAttachedToWindow()) return;
            View cur = a.getCurrentFocus();
            if (cur != null && (GamePage.isIn(cur, sideScroll) || GamePage.isIn(cur, optionsScroll))) return;
            focusCategory();
        });

        // Quietly pre-build remaining areas one-per-idle-frame (yielding during active D-pad input) so switching tabs is 0 ms instant
        scheduleIdlePrewarm();
    }

    private void stopPrewarm() {
        if (prewarmIdle != null) {
            try { android.os.Looper.myQueue().removeIdleHandler(prewarmIdle); } catch (Throwable ignored) {}
            prewarmIdle = null;
        }
    }

    private void scheduleIdlePrewarm() {
        stopPrewarm();
        if (sideScroll == null || optionsHost == null) return;
        final java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
        // Pre-warm lightweight in-memory tabs first, then I/O-backed tabs last
        for (String k : shown) {
            if (!k.equals(currentArea) && !GameAreas.SAVES.equals(k) && !GameAreas.FILES.equals(k)
                    && !GameAreas.MODS.equals(k) && !GameAreas.AMIIBO.equals(k)) queue.add(k);
        }
        for (String k : shown) {
            if (!k.equals(currentArea) && (GameAreas.SAVES.equals(k) || GameAreas.FILES.equals(k)
                    || GameAreas.MODS.equals(k) || GameAreas.AMIIBO.equals(k))) queue.add(k);
        }
        if (queue.isEmpty()) return;
        sideScroll.postDelayed(() -> {
            if (exiting || sideScroll == null || !sideScroll.isAttachedToWindow()) return;
            android.os.MessageQueue.IdleHandler idle = () -> {
                if (exiting || sideScroll == null || !sideScroll.isAttachedToWindow() || optionsHost == null) {
                    prewarmIdle = null;
                    return false;
                }
                // Yield cleanly while user is actively stepping through the sidebar
                if (android.os.SystemClock.uptimeMillis() - lastNavInputMs < 85L) return true;
                while (!queue.isEmpty()) {
                    String next = queue.poll();
                    if (areaPages.containsKey(next) || !areaBuilders.containsKey(next)) continue;
                    LinearLayout built = ensureAreaPage(next);
                    if (built != null && built.getParent() == null) {
                        built.setVisibility(View.GONE);
                        optionsHost.addView(built, new LinearLayout.LayoutParams(MATCH, WRAP));
                    }
                    return !queue.isEmpty();
                }
                prewarmIdle = null;
                return false;
            };
            prewarmIdle = idle;
            android.os.Looper.myQueue().addIdleHandler(idle);
        }, 120L);
    }

    private void cancelPendingArea() {
        if (pendingAreaSwap != null && sideScroll != null) sideScroll.removeCallbacks(pendingAreaSwap);
        pendingAreaSwap = null;
    }

    private void flushPendingArea() {
        if (pendingAreaSwap != null) {
            cancelPendingArea();
            if (!exiting) selectArea(currentArea, false);
        }
    }

    /** Switch active area immediately without rebuilding the whole Activity (lazy-building on first visit). */
    void selectArea(String key, boolean focusOptions) {
        if (key == null || (!areaPages.containsKey(key) && !areaBuilders.containsKey(key))) return;
        cancelPendingArea();
        String prev = currentArea;
        currentArea = key;
        if (onAreaChanged != null) onAreaChanged.accept(key);

        for (Map.Entry<String, TextView> e : categoryEntries.entrySet()) {
            boolean sel = e.getKey().equals(key);
            e.getValue().setSelected(sel);
            e.getValue().setFocusedByDefault(sel);
            e.getValue().setTextColor(sel ? ink : text);
        }

        if (yHintView != null) {
            yHintView.setVisibility(GameAreas.MODS.equals(key) ? View.GONE : View.VISIBLE);
        }

        LinearLayout page = ensureAreaPage(key);
        if (optionsHost != null && page != null) {
            if (page.getParent() != optionsHost) {
                if (page.getParent() instanceof ViewGroup) ((ViewGroup) page.getParent()).removeView(page);
                optionsHost.addView(page, new LinearLayout.LayoutParams(MATCH, WRAP));
            }
            for (int i = 0; i < optionsHost.getChildCount(); i++) {
                View ch = optionsHost.getChildAt(i);
                int want = (ch == page) ? View.VISIBLE : View.GONE;
                if (ch.getVisibility() != want) ch.setVisibility(want);
            }
            if (!key.equals(prev)) {
                lastOptionsFocus = null;
                if (optionsScroll != null) dev.onyx.ui.SwitchScrollFocus.reset(optionsScroll);
            }
        }

        if (focusOptions) {
            optionsHost.post(() -> {
                View first = rightFocusTarget();
                if (first != null) dev.onyx.ui.SwitchFocus.focusNow(first);
            });
        }
    }

    /** Step L1/R1 between categories cleanly in place. */
    boolean step(int delta) {
        if (shown.isEmpty()) return false;
        int idx = shown.indexOf(currentArea);
        if (idx < 0) idx = 0;
        int nextIdx = Math.max(0, Math.min(shown.size() - 1, idx + Integer.signum(delta)));
        if (nextIdx == idx) return false;
        String next = shown.get(nextIdx);
        boolean wasInOptions = inOptions();
        OnyxSounds.playNav(a);
        selectArea(next, wasInOptions);
        if (!wasInOptions) {
            TextView cat = categoryEntries.get(next);
            if (cat != null) dev.onyx.ui.SwitchFocus.focusNow(cat);
        }
        return true;
    }

    /** True when focus is currently inside the right options pane. */
    boolean inOptions() {
        View f = a.getCurrentFocus();
        return f != null && optionsScroll != null && GamePage.isIn(f, optionsScroll);
    }

    /** Move focus back from right options pane to the active sidebar category. */
    boolean focusCategory() {
        TextView cat = categoryEntries.get(currentArea);
        if (cat == null && !categoryEntries.isEmpty()) cat = categoryEntries.values().iterator().next();
        if (cat != null && cat.isAttachedToWindow()) {
            OnyxSounds.playDock(a);
            return dev.onyx.ui.SwitchFocus.focusNow(cat);
        }
        return false;
    }

    /** Track last focused option for smooth Left -> Right re-entry. */
    void noteFocus(View now) {
        if (now != null && optionsScroll != null && GamePage.isIn(now, optionsScroll)) {
            lastOptionsFocus = now;
        }
    }

    View leftFocusTarget() {
        TextView cat = categoryEntries.get(currentArea);
        return cat != null && cat.isShown() ? cat : playBtn;
    }

    View rightFocusTarget() {
        if (lastOptionsFocus != null && lastOptionsFocus.isAttachedToWindow() && lastOptionsFocus.isShown()
                && optionsScroll != null && GamePage.isIn(lastOptionsFocus, optionsScroll)) {
            return lastOptionsFocus;
        }
        LinearLayout activePage = areaPages.get(currentArea);
        View searchRoot = (activePage != null && activePage.getVisibility() == View.VISIBLE) ? activePage : optionsHost;
        if (searchRoot == null) return null;
        View byDef = SettingsPage.byDefault(searchRoot);
        if (byDef != null) return byDef;
        View first = firstFocusable(searchRoot);
        return first != null ? first : SettingsPage.firstClickable(searchRoot);
    }

    /** First visible, enabled, focusable control in v (includes read-only Switch info rows like Game files). */
    private static View firstFocusable(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable() && v.isEnabled() && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView)) {
            if (v instanceof TextView && ((TextView) v).isTextSelectable() && !v.isClickable() && !(v instanceof android.widget.EditText)) {
                return null;
            }
            return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            if (vg.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return null;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View f = firstFocusable(vg.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /** 1:1 Switch Horizon OS 95 ms exit cross-fade back to Home (stationary footer). */
    boolean animateExit(Runnable finish) {
        if (exiting) return true;
        if (mountedOptions == null || !mountedOptions.isAttachedToWindow()) return false;
        exiting = true;
        stopAnimations();
        View[] parts = { mountedTop, mountedSide, mountedDivider, mountedOptions };
        for (View p : parts) {
            if (p == null) continue;
            p.animate().cancel();
            if (p == mountedOptions) {
                p.animate().alpha(0f).setDuration(115).setInterpolator(SwitchMotion.SWITCH_EASE).withEndAction(() -> {
                    QlaunchHome.requestEntranceFade("game");
                    finish.run();
                }).start();
            } else {
                p.animate().alpha(0f).setDuration(115).setInterpolator(SwitchMotion.SWITCH_EASE).start();
            }
        }
        return true;
    }

    void stopAnimations() {
        cancelPendingArea();
        stopPrewarm();
        activePulseSurface = null;
        if (sharedPulseAnim != null) { sharedPulseAnim.cancel(); sharedPulseAnim = null; }
        for (RowSurface s : surfaces) s.stopPulse();
    }

    // ---- Recursive native Switch OS restyler for live upstream GameSettings / Saves / Files / Mods views ----

    private void restyleTree(View v, boolean attachWatch) {
        if (v == null) return;
        // 1. Standard Ui.Setting / PUi.Setting row (horizontal LinearLayout: tile + col(title, value) + optional switch/chevron)
        if (isSettingRow(v)) {
            styleSettingRow((LinearLayout) v);
            return;
        }
        // 2. Standalone Button (e.g. "Reset to defaults", "Remove", "Use recommended", "Add cheat", "Import", etc.)
        if (v instanceof Button) {
            styleButton((Button) v);
            return;
        }
        // 2b. EditText (e.g. Amiibo search field)
        if (v instanceof android.widget.EditText) {
            android.widget.EditText et = (android.widget.EditText) v;
            ownFocus(et);
            attachNavSound(et, false);
            dev.onyx.ui.OnyxTheme.bindControllerKeyboard(et);
            if (!(et.getBackground() instanceof RowSurface)) {
                RowSurface surf = new RowSurface(false, false, true);
                surfaces.add(surf);
                et.setBackground(surf);
            }
            face(et, 14.5f, text);
            et.setHintTextColor(quiet);
            et.setMinimumHeight(px(46));
            et.setPadding(px(14), px(10), px(14), px(10));
            return;
        }
        // 3. Section heading or info TextView
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            if (tv.isAccessibilityHeading()) {
                face(tv, 14.5f, quiet);
                tv.setPadding(px(16), px(20), px(16), px(8));
            } else if (tv.hasOnClickListeners() || tv.isFocusable()) {
                ownFocus(tv);
                attachNavSound(tv, false);
                if (!(tv.getBackground() instanceof RowSurface)) {
                    RowSurface surf = new RowSurface(false, false, false);
                    surfaces.add(surf);
                    tv.setBackground(surf);
                }
                face(tv, 14.5f, ink);
                tv.setPadding(px(16), px(10), px(16), px(10));
            } else {
                face(tv, 13.5f, quiet);
                tv.setLineSpacing(0f, 1.3f);
                tv.setPadding(px(16), px(10), px(16), px(10));
            }
            return;
        }
        // 4. Containers (Cards, listCards, UserSaves HorizontalScrollView, Mods rows, Details)
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            // Strip Peanuts rounded card background so rows sit cleanly on Switch OS bg with 1 px hairlines
            if (vg instanceof LinearLayout && !(vg instanceof HorizontalScrollView)) {
                Drawable bgd = vg.getBackground();
                if (vg.isFocusable()) {
                    // Always give focusable cards (e.g. Base/Update/DLC fileCard, quietWay, user/mod cards)
                    // the breathing Switch cyan RowSurface and OWN_FOCUS_TAG so PadFocus never draws its fallback ring.
                    ownFocus(vg);
                    attachNavSound(vg, false);
                    if (!(bgd instanceof RowSurface)) {
                        RowSurface surf = new RowSurface(true, false, false);
                        surfaces.add(surf);
                        vg.setBackground(surf);
                    }
                } else if (bgd != null && !(bgd instanceof RowSurface)) {
                    vg.setBackground(null);
                    if (vg.getPaddingLeft() > 0 && vg.getPaddingTop() > 0) {
                        vg.setPadding(0, px(2), 0, px(4));
                    }
                }
            } else if (vg.isFocusable() && vg instanceof FrameLayout) {
                // Square media/amiibo cards: draw breathing cyan cursor in the FOREGROUND so it is never hidden behind the ImageView!
                ownFocus(vg);
                attachNavSound(vg, false);
                if (!(vg.getForeground() instanceof CardFocusSurface)) {
                    GradientDrawable cardBg = new GradientDrawable();
                    cardBg.setColor(dark ? 0xFF3A3A3A : 0xFFFFFFFF);
                    cardBg.setStroke(1, hairline);
                    cardBg.setCornerRadius(px(4));
                    vg.setBackground(cardBg);
                    vg.setClipToOutline(false);
                    vg.setForeground(new CardFocusSurface());
                }
            } else if (vg.isFocusable() && !(vg.getBackground() instanceof RowSurface)) {
                ownFocus(vg);
                attachNavSound(vg, false);
                RowSurface surf = new RowSurface(true, false, false);
                surfaces.add(surf);
                vg.setBackground(surf);
            }
            // Watch for dynamically added rows (e.g. Game files async read, Companion catalog read, Cheats refresh)
            if (attachWatch && vg instanceof LinearLayout) {
                vg.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override public void onChildViewAdded(View parent, View child) {
                        restyleTree(child, true);
                    }
                    @Override public void onChildViewRemoved(View parent, View child) {}
                });
            }
            for (int i = 0; i < vg.getChildCount(); i++) {
                restyleTree(vg.getChildAt(i), attachWatch);
            }
        }
    }

    private boolean isSettingRow(View v) {
        if (!(v instanceof LinearLayout)) return false;
        LinearLayout ll = (LinearLayout) v;
        if (ll.getOrientation() != LinearLayout.HORIZONTAL || ll.getChildCount() < 2) return false;
        View lead = ll.getChildAt(0);
        if (!(lead instanceof TextView || lead instanceof dev.peanuts.controllers.PadView) || !(ll.getChildAt(1) instanceof LinearLayout)) return false;
        LinearLayout col = (LinearLayout) ll.getChildAt(1);
        return col.getOrientation() == LinearLayout.VERTICAL && col.getChildCount() >= 2
                && col.getChildAt(0) instanceof TextView && col.getChildAt(1) instanceof TextView;
    }

    private void styleSettingRow(LinearLayout row) {
        View lead = row.getChildAt(0);
        if (lead instanceof TextView) {
            ((TextView) lead).setText(null);
            lead.setVisibility(View.GONE);
        } else if (lead != null && lead.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) lead.getLayoutParams();
            lp.setMarginEnd(px(14));
            lead.setLayoutParams(lp);
        }

        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);
        row.setMinimumHeight(px(66));
        row.setPadding(px(18), px(15), px(18), px(15));
        if (row.isEnabled()) {
            row.setFocusable(true);
            attachNavSound(row, false);
        }

        LinearLayout column = (LinearLayout) row.getChildAt(1);
        column.setPadding(0, 0, 0, 0);
        TextView titleTv = (TextView) column.getChildAt(0);
        String name = titleTv.getText() == null ? "" : titleTv.getText().toString().trim();
        boolean isDanger = name.startsWith("Delete") || name.startsWith("Remove");
        face(titleTv, 16.5f, isDanger ? danger : text);
        titleTv.setSingleLine(false);
        titleTv.setMaxLines(3);

        TextView valueTv = (TextView) column.getChildAt(1);
        CharSequence valText = valueTv.getText();
        boolean shortVal = valText == null || valText.length() <= 28;
        boolean inline = INLINE.contains(name) && shortVal && paneDp(a.getResources().getConfiguration().screenWidthDp) >= 360;
        if (inline && column.getChildCount() > 2) {
            // Keep extra grey note cleanly BELOW a spacious [Title | Blue Value] top line so blue bold text never crowds grey notes!
            List<View> extras = new ArrayList<>();
            for (int k = 2; k < column.getChildCount(); k++) extras.add(column.getChildAt(k));
            column.removeAllViews();
            column.setOrientation(LinearLayout.VERTICAL);
            LinearLayout topLine = new LinearLayout(a);
            topLine.setOrientation(LinearLayout.HORIZONTAL);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            topLine.addView(titleTv, new LinearLayout.LayoutParams(0, WRAP, 1));
            face(valueTv, 15f, ink);
            valueTv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            valueTv.setMaxLines(2);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vp.setMarginStart(px(18));
            topLine.addView(valueTv, vp);
            column.addView(topLine, new LinearLayout.LayoutParams(MATCH, WRAP));
            for (View ex : extras) {
                if (ex instanceof TextView) {
                    face((TextView) ex, 13.5f, quiet);
                    ((TextView) ex).setLineSpacing(0f, 1.28f);
                }
                LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
                ep.topMargin = px(7);
                column.addView(ex, ep);
            }
        } else if (!inline) {
            face(valueTv, 13.5f, quiet);
            valueTv.setLineSpacing(0f, 1.28f);
            valueTv.setMaxLines(8);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(MATCH, WRAP);
            vp.topMargin = px(6);
            valueTv.setLayoutParams(vp);
            for (int k = 2; k < column.getChildCount(); k++) {
                View ex = column.getChildAt(k);
                if (ex instanceof TextView) {
                    face((TextView) ex, 13f, quiet);
                    ((TextView) ex).setLineSpacing(0f, 1.28f);
                }
                LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
                ep.topMargin = px(6);
                ex.setLayoutParams(ep);
            }
        } else {
            face(valueTv, 15f, ink);
            valueTv.setLineSpacing(0f, 1.22f);
            valueTv.setMaxLines(2);
            column.setOrientation(LinearLayout.HORIZONTAL);
            column.setGravity(Gravity.CENTER_VERTICAL);
            titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1));
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vp.setMarginStart(px(20));
            valueTv.setLayoutParams(vp);
            valueTv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            valueTv.setMaxWidth(PUi.dp(a, paneDp(a.getResources().getConfiguration().screenWidthDp) * 0.44f));
        }

        for (int i = 2; i < row.getChildCount(); i++) {
            View trailing = row.getChildAt(i);
            if (trailing instanceof Switch) {
                Switch sw = (Switch) trailing;
                int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
                sw.setThumbTintList(new ColorStateList(states, new int[] {quiet, ink, dark ? 0xFFE0E0E0 : Color.WHITE}));
                sw.setTrackTintList(new ColorStateList(states, new int[] {hairline, bar, dark ? 0xFF777777 : 0xFFACACAC}));
                ownFocus(sw);
                sw.setFocusable(false);
            } else if (trailing instanceof ImageView && trailing.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO) {
                trailing.setVisibility(View.GONE);
            }
        }
    }

    private void styleButton(Button b) {
        ownFocus(b);
        attachNavSound(b, false);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        b.setBackground(surf);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        String label = b.getText() == null ? "" : b.getText().toString();
        boolean isDanger = label.startsWith("Remove") || label.startsWith("Delete") || label.startsWith("Reset");
        face(b, 15.5f, isDanger ? danger : ink);
        boolean inHorizontal = b.getParent() instanceof LinearLayout
                && ((LinearLayout) b.getParent()).getOrientation() == LinearLayout.HORIZONTAL;
        b.setGravity(Gravity.CENTER_VERTICAL | (inHorizontal ? Gravity.CENTER_HORIZONTAL : Gravity.START));
        b.setMinHeight(px(46));
        b.setMinimumHeight(px(46));
        b.setPadding(px(16), px(10), px(16), px(10));
        if (!inHorizontal && b.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.width = MATCH;
            b.setLayoutParams(lp);
        }
    }

    private void loadCoverAndMeta(ImageView headIcon, ImageView sideCover, TextView metaTv) {
        Bitmap cached = Library.cachedIcon(facts.titleId);
        if (cached != null) {
            headIcon.setBackgroundColor(Color.TRANSPARENT);
            sideCover.setBackgroundColor(Color.TRANSPARENT);
            headIcon.setImageBitmap(cached);
            sideCover.setImageBitmap(cached);
        } else {
            File kept = new File(dev.peanuts.PeanutsPrefs.iconsDir(a), facts.titleId.toUpperCase(Locale.ROOT) + ".png");
            new Thread(() -> {
                Bitmap b = kept.isFile() ? BitmapFactory.decodeFile(kept.getPath()) : null;
                if (b != null) a.runOnUiThread(() -> {
                    if (headIcon.getDrawable() == null) { headIcon.setBackgroundColor(Color.TRANSPARENT); headIcon.setImageBitmap(b); }
                    if (sideCover.getDrawable() == null) { sideCover.setBackgroundColor(Color.TRANSPARENT); sideCover.setImageBitmap(b); }
                });
            }, "onyx-game-cover").start();
        }
        if (facts.meta != null) {
            facts.meta.accept((icon, ver, pub) -> a.runOnUiThread(() -> {
                if (icon != null) {
                    if (headIcon.getDrawable() == null) { headIcon.setBackgroundColor(Color.TRANSPARENT); headIcon.setImageBitmap(icon); }
                    if (sideCover.getDrawable() == null) { sideCover.setBackgroundColor(Color.TRANSPARENT); sideCover.setImageBitmap(icon); }
                }
                StringBuilder sb = new StringBuilder();
                if (ver != null && !ver.isEmpty()) sb.append("Ver. ").append(ver);
                if (pub != null && !pub.isEmpty()) {
                    if (sb.length() > 0) sb.append("  ·  ");
                    sb.append(pub);
                }
                metaTv.setText(sb.toString());
            }));
        }
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(a);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(a, key, text, bg);
        touch.addView(badge, new LinearLayout.LayoutParams(px(21), px(21)));
        TextView hint = label(word, 17, text);
        hint.setPadding(px(8), 0, px(4), 0);
        touch.addView(hint, PUi.wrap());
        touch.setContentDescription(word);
        touch.setOnClickListener(v -> action.run());
        touch.setFocusable(false);
        touch.setFocusableInTouchMode(false);
        return touch;
    }

    private void ensureSharedPulse() {
        if (sharedPulseAnim != null && sharedPulseAnim.isRunning()) return;
        sharedPulseAnim = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
        sharedPulseAnim.setDuration(1000);
        sharedPulseAnim.setInterpolator(new LinearInterpolator());
        sharedPulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        sharedPulseAnim.addUpdateListener(an -> {
            float p = (float) an.getAnimatedValue();
            sharedPulsePhase = 0.5f - 0.5f * (float) Math.cos(p);
            Drawable cur = activePulseSurface;
            if (cur != null) cur.invalidateSelf();
        });
        sharedPulseAnim.start();
    }

    /** Square Switch cursor backed by one shared breathing-cyan clock (zero per-row ValueAnimator churn!). */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, category, cardIdle;
        boolean focused, selected;

        RowSurface(boolean divide, boolean category, boolean cardIdle) {
            this.divide = divide;
            this.category = category;
            this.cardIdle = cardIdle;
        }

        void startPulse() {
            activePulseSurface = this;
            ensureSharedPulse();
            invalidateSelf();
        }

        void startFadeOut() {
            if (activePulseSurface == this) activePulseSurface = null;
            invalidateSelf();
        }

        void stopPulse() {
            if (activePulseSurface == this) activePulseSurface = null;
            if (sharedPulseAnim != null) { sharedPulseAnim.cancel(); sharedPulseAnim = null; }
        }

        private int blendColor(int c0, int c1, float t) {
            int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
            int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
            int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
            return Color.rgb(r, g, b);
        }

        @Override public boolean isStateful() { return true; }
        @Override public boolean hasFocusStateSpecified() { return true; }
        @Override protected boolean onStateChange(int[] states) {
            boolean f = false, s = false, pressed = false;
            for (int st : states) {
                f |= st == android.R.attr.state_focused;
                s |= st == android.R.attr.state_selected;
                pressed |= st == android.R.attr.state_pressed;
            }
            f |= pressed;
            if (focused == f && selected == s) return false;
            focused = f;
            selected = s;
            if (focused) startPulse();
            else startFadeOut();
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            if (divide) {
                paint.setColor(hairline);
                c.drawRect(r.left, r.bottom - 1, r.right, r.bottom, paint);
            } else if (cardIdle && !focused) {
                paint.setColor(dark ? 0xFF3A3A3A : 0xFFFFFFFF);
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                paint.setColor(hairline);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                c.drawRect(r.left + 0.5f, r.top + 0.5f, r.right - 0.5f, r.bottom - 0.5f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (focused) {
                int col = blendColor(frame, frameBright, sharedPulsePhase);
                paint.setColor(0xFF000000 | (col & 0x00FFFFFF));
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                int stroke = Math.max(2, px(2.9f));
                paint.setColor(0xFF000000 | (fill & 0x00FFFFFF));
                c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
            }
            if (category && selected) {
                paint.setColor(bar);
                int inset = px(9);
                int bw = Math.max(3, px(3.5f));
                c.drawRect(r.left + px(7), r.top + inset, r.left + px(7) + bw, r.bottom - inset, paint);
            } else if (cardIdle) {
                paint.setColor(bar);
                int inset = px(8);
                int bw = Math.max(3, px(3.5f));
                c.drawRect(r.left + px(6), r.top + inset, r.left + px(6) + bw, r.bottom - inset, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Foreground breathing aqua-cyan border for square cards (e.g. Amiibo tiles) so the focus cursor draws ON TOP of artwork. */
    private final class CardFocusSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean focused;

        CardFocusSurface() {
            paint.setStyle(Paint.Style.STROKE);
        }

        private int blendColor(int c0, int c1, float t) {
            int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
            int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
            int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
            return Color.rgb(r, g, b);
        }

        @Override public boolean isStateful() { return true; }
        @Override public boolean hasFocusStateSpecified() { return true; }
        @Override protected boolean onStateChange(int[] states) {
            boolean f = false;
            for (int st : states) {
                f |= st == android.R.attr.state_focused || st == android.R.attr.state_pressed;
            }
            if (focused == f) return false;
            focused = f;
            if (focused) {
                activePulseSurface = this;
                ensureSharedPulse();
            } else if (activePulseSurface == this) {
                activePulseSurface = null;
            }
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            if (!focused) return;
            Rect r = getBounds();
            float stroke = Math.max(2f, px(3.0f));
            float half = stroke * 0.5f;
            int col = blendColor(frame, frameBright, sharedPulsePhase);
            paint.setColor(0xFF000000 | (col & 0x00FFFFFF));
            paint.setStrokeWidth(stroke);
            c.drawRect(r.left + half, r.top + half, r.right - half, r.bottom - half, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

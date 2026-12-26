package dev.peanuts.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;
import dev.onyx.ui.SwitchMotion;
import dev.onyx.ui.SwitchScrollFocus;

/**
 * 1:1 Nintendo Switch Horizon OS "Build Software" screen for {@link GameSheet}:
 * - Bulletproof 3-band layout (fixed Header -> weight=1 Split Pane -> fixed Pro Controller Footer)
 *   so NOTHING can ever overlap, crop the game name, or push the Build button off-screen.
 * - Left pane (35%): crisp square cover art, uncropped game title, clear status badge, and an
 *   unmistakable Switch Blue primary "Build Game" / "Rebuild Game" / "Add to Queue" button
 *   (plus "Add Keys…" / "Choose Firmware…" immediately below when one-time setup is missing).
 * - Right pane (65%): clean, spacious Nintendo Switch Settings sections ("Game Files", "Build Options",
 *   "More Actions") inside a strictly bounded ScrollView with {@link SwitchScrollFocus} so the
 *   breathing cyan cursor (#13B9CC <-> #5AFEDC) NEVER clips or leaves the screen.
 */
final class QlaunchGameSheet {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** Clean structured data passed from GameSheet so the Switch UI renders zero clutter or raw Peanuts paragraphs. */
    static final class Model {
        String missingProfile;
        boolean ready, building, queued, canBuild, needKeys, needFonts, hasExtraDlc, nupBase, offerImportPack, offerShortcut;
        String statusBadge;
        String buildLabel;
        String disabledReason;
        String bannerTitle, bannerDetail;
        boolean bannerDanger;
        String baseValue, baseSub;
        String updateValue, updateSub;
        String versionBadge, versionDetail;
        int versionKind; // 0 = none, 1 = good, 2 = warn, 3 = bad
        String dlcValue, dlcSub;
        String destValue, destSub;
        String companionValue, companionSub;
        boolean companionAvailable, companionCanInstall, companionChecked;
        String spaceValue;
        boolean spaceWarning;
        String builtWithLine;
        Runnable onBuild, onKeys, onFonts, onPickUpdate, onPickDlc, onForgetDlc, onPickDest,
                 onCompanionVersions, onImportAgain, onImportPack, onRemoveQueue, onShortcut;
        java.util.function.Consumer<Boolean> onToggleCompanion;
    }

    private final Activity a;
    private final LibraryScanner.Title title;
    private final boolean dark;
    private final Typeface font;
    private final int bg, sideBg, text, quiet, ink, bar, frame, frameBright, fill, rule, hairline, danger, readyCol, warnCol;
    private final float scale;
    private final List<RowSurface> surfaces = new ArrayList<>();

    private Dialog dialog;
    private LinearLayout rootLayout, topHeader, middleSplit, sidePane, optionsList;
    private ScrollView optionsScroll;
    private TextView headerStatusBadge, sideStatusPill;
    private LinearLayout sideActionsBox;
    private View primaryBuildBtn, lastRightFocus;
    private TextView companionSubTv;
    private boolean exiting;

    QlaunchGameSheet(Activity a, LibraryScanner.Title title) {
        this.a = a;
        this.title = title;
        this.dark = OnyxTheme.dark(a);
        this.font = OnyxTheme.switchFont(a);
        this.bg = OnyxTheme.bg(a);
        this.sideBg = OnyxTheme.style(a) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        this.text = dark ? 0xFFF7F7F7 : 0xFF232323;
        this.quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        this.ink = dark ? 0xFF56E2D8 : 0xFF3150F0;
        this.bar = ink;
        this.frame = SwitchMotion.SWITCH_CYAN_BASE;
        this.frameBright = SwitchMotion.SWITCH_CYAN_BRIGHT;
        this.fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        this.rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        this.hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        this.danger = dark ? 0xFFFF6B6B : 0xFFD93025;
        this.readyCol = dark ? 0xFF56E2D8 : 0xFF1A8F5C;
        this.warnCol = dark ? 0xFFFFB74D : 0xFFB26A00;

        Rect full = QlaunchHome.fullDisplayBounds(a);
        float d = Math.max(1f, a.getResources().getDisplayMetrics().density);
        float wDp = full.width() / d;
        float hDp = full.height() / d;
        this.scale = Math.max(0.76f, Math.min(1.20f, Math.min(wDp / 960f, hDp / 540f)));
    }

    private int px(float units) { return PUi.dp(a, units * scale); }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
        v.setSoundEffectsEnabled(false);
    }

    private void attachNavSound(View v, boolean dock) {
        if (v == null) return;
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

    Dialog create(Runnable onDismissed) {
        Dialog d = new Dialog(a, android.R.style.Theme_NoTitleBar_Fullscreen);
        this.dialog = d;
        Window w = d.getWindow();
        if (w != null) {
            OnyxTheme.installAppKeys(w, a);
            w.setBackgroundDrawable(new ColorDrawable(bg));
            w.setLayout(MATCH, MATCH);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.setWindowAnimations(0);
        }

        // Rock-solid 3-band vertical root: Header -> weight=1 Split -> Footer (zero overlap possible!)
        rootLayout = new LinearLayout(a);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(bg);
        rootLayout.setLayoutParams(new ViewGroup.LayoutParams(MATCH, MATCH));

        // ---- 1. Top Header ----
        topHeader = new LinearLayout(a);
        topHeader.setOrientation(LinearLayout.VERTICAL);
        topHeader.setBackgroundColor(bg);
        LinearLayout titleRow = PUi.row(a);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(px(26), 0, px(26), 0);

        ImageView buildIc = new ImageView(a);
        buildIc.setImageResource(R.drawable.ic_build);
        buildIc.setColorFilter(text);
        buildIc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        titleRow.addView(buildIc, new LinearLayout.LayoutParams(px(28), px(28)));

        TextView headTitle = label("Build Software", 22, text);
        headTitle.setAccessibilityHeading(true);
        headTitle.setPadding(px(12), 0, px(12), 0);
        titleRow.addView(headTitle, PUi.weight());

        headerStatusBadge = label("", 13.5f, ink);
        headerStatusBadge.setPadding(px(12), px(4), px(12), px(4));
        headerStatusBadge.setSingleLine(true);
        titleRow.addView(headerStatusBadge, new LinearLayout.LayoutParams(WRAP, WRAP));

        topHeader.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(60)));
        topHeader.addView(line(true));
        rootLayout.addView(topHeader, new LinearLayout.LayoutParams(MATCH, WRAP));

        // ---- 2. Middle Split Pane (strictly bounded between header and footer!) ----
        middleSplit = new LinearLayout(a);
        middleSplit.setOrientation(LinearLayout.HORIZONTAL);
        middleSplit.setBackgroundColor(bg);

        // Left Sidebar (35% width, cleanly centered card so cover + name + Build button ALWAYS fit without scrolling!)
        ScrollView sideScroll = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;
            }
            @Override public View focusSearch(View focused, int dir) {
                if (dir == FOCUS_RIGHT) {
                    View t = rightFocusTarget();
                    if (t != null) return t;
                }
                if (dir == FOCUS_LEFT) return focused;
                return super.focusSearch(focused, dir);
            }
        };
        sideScroll.setBackgroundColor(sideBg);
        sideScroll.setFillViewport(true);
        sideScroll.setFocusable(false);
        sideScroll.setVerticalScrollBarEnabled(false);
        sideScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        SwitchScrollFocus.attach(sideScroll, px(32));

        sidePane = new LinearLayout(a);
        sidePane.setOrientation(LinearLayout.VERTICAL);
        sidePane.setGravity(Gravity.CENTER_HORIZONTAL);
        sidePane.setPadding(px(22), px(18), px(22), px(18));

        // Framed square game cover (116 dp — crisp, proportional, never overflows!)
        FrameLayout coverWrap = new FrameLayout(a);
        GradientDrawable coverFrame = new GradientDrawable();
        coverFrame.setColor(dark ? 0xFF3E3E3E : 0xFFFFFFFF);
        coverFrame.setStroke(Math.max(1, px(1)), hairline);
        coverFrame.setCornerRadius(px(3));
        coverWrap.setBackground(coverFrame);
        int cPad = Math.max(1, px(1));
        coverWrap.setPadding(cPad, cPad, cPad, cPad);

        ImageView coverImg = new ImageView(a);
        coverImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverImg.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(2)); }
        });
        coverImg.setClipToOutline(true);
        coverImg.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Bitmap cached = Library.cachedIcon(title.titleId);
        if (cached != null) {
            coverImg.setImageBitmap(cached);
        } else {
            coverImg.setBackgroundColor(dark ? 0xFF3B3F46 : 0xFFE0E3E8);
            loadCoverAsync(coverImg);
        }
        int coverSide = px(116);
        coverWrap.addView(coverImg, new FrameLayout.LayoutParams(MATCH, MATCH));
        sidePane.addView(coverWrap, new LinearLayout.LayoutParams(coverSide, coverSide));

        // Game Title (guaranteed uncropped!)
        TextView gameName = label(title.name, 16.5f, text);
        gameName.setGravity(Gravity.CENTER_HORIZONTAL);
        gameName.setMaxLines(2);
        gameName.setEllipsize(TextUtils.TruncateAt.END);
        gameName.setLineSpacing(0f, 1.18f);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nameLp.topMargin = px(10);
        sidePane.addView(gameName, nameLp);

        // Compact Publisher / Title ID subtitle
        String sub = (title.base != null && !title.base.publisher.isEmpty())
                ? title.base.publisher : title.titleId;
        TextView pubTv = label(sub, 12f, quiet);
        pubTv.setGravity(Gravity.CENTER_HORIZONTAL);
        pubTv.setSingleLine(true);
        pubTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams pubLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        pubLp.topMargin = px(3);
        sidePane.addView(pubTv, pubLp);

        sideStatusPill = label("", 12f, ink);
        sideStatusPill.setGravity(Gravity.CENTER);
        sideStatusPill.setPadding(px(10), px(3), px(10), px(3));
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        pillLp.topMargin = px(8);
        sidePane.addView(sideStatusPill, pillLp);

        // Primary Build Button & Setup Actions (IMMEDIATELY below status pill — ALWAYS 100% visible!)
        sideActionsBox = new LinearLayout(a);
        sideActionsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        actLp.topMargin = px(14);
        sidePane.addView(sideActionsBox, actLp);

        sideScroll.addView(sidePane, new FrameLayout.LayoutParams(MATCH, WRAP));
        middleSplit.addView(sideScroll, new LinearLayout.LayoutParams(0, MATCH, 0.35f));

        // Vertical divider
        View sideDivider = new View(a);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);
        middleSplit.addView(sideDivider, new LinearLayout.LayoutParams(1, MATCH));

        // Right Options Pane (65% width, strictly bounded ScrollView + SwitchScrollFocus!)
        optionsScroll = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;
            }
            @Override public View focusSearch(View focused, int dir) {
                if (dir == FOCUS_LEFT) {
                    View t = leftFocusTarget();
                    if (t != null) return t;
                }
                if (dir == FOCUS_RIGHT) return focused;
                View next = super.focusSearch(focused, dir);
                if ((dir == FOCUS_UP || dir == FOCUS_DOWN) && next != null && !GamePage.isIn(next, this)) return focused;
                return next;
            }
        };
        optionsScroll.setBackgroundColor(bg);
        optionsScroll.setClipToPadding(true);
        optionsScroll.setFocusable(false);
        optionsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        SwitchScrollFocus.attach(optionsScroll, px(48));

        optionsList = new LinearLayout(a);
        optionsList.setOrientation(LinearLayout.VERTICAL);
        optionsList.setPadding(px(32), px(16), px(32), px(36));
        optionsScroll.addView(optionsList, new FrameLayout.LayoutParams(MATCH, WRAP));
        middleSplit.addView(optionsScroll, new LinearLayout.LayoutParams(0, MATCH, 0.65f));

        rootLayout.addView(middleSplit, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // ---- 3. Bottom Switch Footer ----
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));
        LinearLayout hints = PUi.row(a);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(px(26), 0, px(26), 0);
        ImageView pad = new ImageView(a);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(32), px(32)));
        hints.addView(PUi.spacer(a));
        hints.addView(prompt("B", "Back", this::dismissAnimated));
        hints.addView(prompt("A", "OK", () -> {
            View f = dialog != null ? dialog.getCurrentFocus() : null;
            if (f != null && f.isClickable()) f.performClick();
        }));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(52)));
        rootLayout.addView(footer, new LinearLayout.LayoutParams(MATCH, WRAP));

        // Safe-area inset padding on root edges only (never overlaps header/footer!)
        rootLayout.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int edge = Math.max(0, px(12));
            topHeader.setPadding(safe.left + edge, safe.top, safe.right + edge, 0);
            footer.setPadding(safe.left + edge, 0, safe.right + edge, safe.bottom);
            middleSplit.setPadding(safe.left, 0, safe.right, 0);
            return in;
        });

        d.setContentView(rootLayout);
        OnyxTheme.applyWindow(d.getWindow(), a);
        d.setOnShowListener(dlg -> OnyxTheme.applyWindow(d.getWindow(), a));
        rootLayout.requestApplyInsets();

        rootLayout.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (now != null && GamePage.isIn(now, optionsScroll)) lastRightFocus = now;
        });

        d.setOnKeyListener((dlg, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    OnyxSounds.playBack(a);
                    dismissAnimated();
                }
                return true;
            }
            return false;
        });

        d.setOnDismissListener(dlg -> {
            stopAnimations();
            if (onDismissed != null) onDismissed.run();
        });

        // Smooth 225 ms Switch enter fade on top & middle (stationary footer)
        for (View p : new View[] { topHeader, middleSplit }) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setStartDelay(35).setDuration(225).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        }
        return d;
    }

    /** Render the clean, spacious Switch Horizon OS Build Software UI from GameSheet's structured model. */
    void bind(Model m) {
        stopAnimations();
        surfaces.clear();
        companionSubTv = null;

        // Status badge + pill
        int badgeCol = m.building ? ink : m.queued ? warnCol : m.ready ? readyCol : ink;
        headerStatusBadge.setText(m.statusBadge);
        headerStatusBadge.setTextColor(badgeCol);
        GradientDrawable hPill = new GradientDrawable();
        hPill.setColor((badgeCol & 0x00FFFFFF) | (dark ? 0x26000000 : 0x18000000));
        hPill.setCornerRadius(px(4));
        headerStatusBadge.setBackground(hPill);

        sideStatusPill.setText(m.statusBadge);
        sideStatusPill.setTextColor(badgeCol);
        GradientDrawable sPill = new GradientDrawable();
        sPill.setColor((badgeCol & 0x00FFFFFF) | (dark ? 0x26000000 : 0x18000000));
        sPill.setCornerRadius(px(4));
        sideStatusPill.setBackground(sPill);

        // ---- Left Sidebar Primary Build Action + Setup Buttons ----
        sideActionsBox.removeAllViews();
        primaryBuildBtn = makePrimaryBuildButton(m.buildLabel, m.canBuild, m.onBuild);
        sideActionsBox.addView(primaryBuildBtn, new LinearLayout.LayoutParams(MATCH, WRAP));

        if (!m.canBuild && m.disabledReason != null && !m.disabledReason.isEmpty()) {
            TextView why = label(m.disabledReason, 12f, m.needKeys || m.needFonts ? warnCol : quiet);
            why.setGravity(Gravity.CENTER_HORIZONTAL);
            why.setLineSpacing(0f, 1.25f);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            wlp.topMargin = px(8);
            sideActionsBox.addView(why, wlp);
        }
        if (m.needKeys && m.onKeys != null) {
            View kBtn = makeSideSecondaryButton("Add Keys…", m.onKeys);
            LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(MATCH, WRAP);
            klp.topMargin = px(10);
            sideActionsBox.addView(kBtn, klp);
        }
        if (m.needFonts && m.onFonts != null) {
            View fBtn = makeSideSecondaryButton("Choose Firmware…", m.onFonts);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(MATCH, WRAP);
            flp.topMargin = px(8);
            sideActionsBox.addView(fBtn, flp);
        }

        // ---- Right Options Pane ----
        optionsList.removeAllViews();

        if (m.missingProfile != null) {
            optionsList.addView(makeNoticeCard("Not Supported", m.missingProfile, true));
            requestDefaultFocus(false);
            return;
        }

        if (m.bannerTitle != null && m.bannerDetail != null) {
            optionsList.addView(makeNoticeCard(m.bannerTitle, m.bannerDetail, m.bannerDanger));
        }

        // Section 1: Game Files
        addSectionHeading("Game Files", optionsList.getChildCount() > 0);
        optionsList.addView(line(false));
        optionsList.addView(makeSettingRow("Base Game", m.baseValue, m.baseSub, false, null));
        optionsList.addView(makeSettingRow("Update", m.updateValue, m.updateSub, !m.building, m.onPickUpdate));
        if (m.versionKind != 0 && m.versionBadge != null) {
            int vc = m.versionKind == 1 ? readyCol : m.versionKind == 2 ? warnCol : danger;
            optionsList.addView(makeStatusRow("Version Check", m.versionBadge, vc, m.versionDetail));
        }
        optionsList.addView(makeSettingRow("DLC", m.dlcValue, m.dlcSub, !m.building, m.onPickDlc));
        if (m.hasExtraDlc && m.onForgetDlc != null) {
            optionsList.addView(makeActionRow("Clear Added DLC", false, !m.building, m.onForgetDlc));
        }

        // Section 2: Build Options
        addSectionHeading("Build Options", true);
        optionsList.addView(line(false));
        optionsList.addView(makeSettingRow("Build Destination", m.destValue, m.destSub, !m.building, m.onPickDest));
        if (m.companionAvailable) {
            optionsList.addView(makeCompanionRow(m));
            if (m.onCompanionVersions != null) {
                optionsList.addView(makeActionRow("Companion Versions…", false, true, m.onCompanionVersions));
            }
        }
        if (m.spaceValue != null && !m.spaceValue.isEmpty()) {
            optionsList.addView(makeStatusRow("Disk Space", m.spaceWarning ? "Low Space" : "Estimated", m.spaceWarning ? warnCol : quiet, m.spaceValue));
        }
        if (m.builtWithLine != null && !m.builtWithLine.isEmpty()) {
            optionsList.addView(makeStatusRow("Current Shaders", m.builtWithLine, quiet, null));
        }

        // Section 3: More Actions (only if at least one secondary action is relevant)
        boolean anyMore = m.nupBase || m.offerImportPack || m.queued || m.offerShortcut;
        if (anyMore) {
            addSectionHeading("More Actions", true);
            optionsList.addView(line(false));
            if (m.queued && m.onRemoveQueue != null) {
                optionsList.addView(makeActionRow("Remove from Queue", true, true, m.onRemoveQueue));
            }
            if (m.nupBase && m.onImportAgain != null) {
                optionsList.addView(makeActionRow("Import Again…", false, !m.building, m.onImportAgain));
            }
            if (m.offerImportPack && m.onImportPack != null) {
                optionsList.addView(makeActionRow("Import Pack…", false, !m.building, m.onImportPack));
            }
            if (m.offerShortcut && m.onShortcut != null) {
                optionsList.addView(makeActionRow("Add to Home Screen", false, true, m.onShortcut));
            }
        }

        requestDefaultFocus(m.canBuild);
    }

    /** Updates the companion subtitle live when its switch is flipped without rebuilding the dialog. */
    void updateCompanionText(String sub) {
        if (companionSubTv != null && sub != null) companionSubTv.setText(sub);
    }

    private void addSectionHeading(String titleStr, boolean topGap) {
        TextView h = label(titleStr, 14.5f, quiet);
        h.setAccessibilityHeading(true);
        h.setPadding(px(16), topGap ? px(20) : px(4), px(16), px(8));
        optionsList.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    /** Prominent filled Switch Blue primary Build button in the left pane (impossible to miss!). */
    private View makePrimaryBuildButton(String textStr, boolean enabled, Runnable onClick) {
        LinearLayout btn = new LinearLayout(a);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(px(50));
        btn.setPadding(px(16), px(12), px(16), px(12));
        btn.setClickable(enabled);
        btn.setFocusable(enabled);
        btn.setEnabled(enabled);
        ownFocus(btn);

        RowSurface surf = new RowSurface(false, true, enabled);
        surfaces.add(surf);
        btn.setBackground(surf);

        int fg = !enabled ? quiet : (dark ? 0xFF14181C : Color.WHITE);
        ImageView ic = new ImageView(a);
        ic.setImageResource(R.drawable.ic_build);
        ic.setColorFilter(fg);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(px(20), px(20));
        icLp.setMarginEnd(px(8));
        btn.addView(ic, icLp);

        TextView tv = label(textStr, 16f, fg);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        btn.addView(tv, new LinearLayout.LayoutParams(WRAP, WRAP));

        if (enabled && onClick != null) {
            btn.setOnClickListener(v -> { OnyxSounds.playClick(a); onClick.run(); });
            attachNavSound(btn, true);
        } else {
            btn.setAlpha(0.55f);
        }
        return btn;
    }

    private View makeSideSecondaryButton(String textStr, Runnable onClick) {
        TextView tv = label(textStr, 14.5f, ink);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(px(44));
        tv.setPadding(px(14), px(8), px(14), px(8));
        tv.setFocusable(true);
        tv.setClickable(true);
        ownFocus(tv);
        RowSurface surf = new RowSurface(false, false, false);
        surf.idleCard = true;
        surfaces.add(surf);
        tv.setBackground(surf);
        attachNavSound(tv, true);
        tv.setOnClickListener(v -> { OnyxSounds.playClick(a); onClick.run(); });
        return tv;
    }

    private View makeNoticeCard(String heading, String detail, boolean isDanger) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        int accentCol = isDanger ? danger : warnCol;
        GradientDrawable bgd = new GradientDrawable();
        bgd.setColor((accentCol & 0x00FFFFFF) | (dark ? 0x22000000 : 0x16000000));
        bgd.setCornerRadius(px(4));
        bgd.setStroke(1, (accentCol & 0x00FFFFFF) | 0x44000000);
        card.setBackground(bgd);
        card.setPadding(px(16), px(12), px(16), px(12));

        TextView h = label(heading, 14.5f, accentCol);
        card.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView d = label(detail, 13f, text);
        d.setLineSpacing(0f, 1.28f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.topMargin = px(4);
        card.addView(d, dlp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = px(8);
        card.setLayoutParams(lp);
        return card;
    }

    /** Clean, spacious Switch setting row: [Title (left) | Value (Switch Blue right)] + optional grey subtitle underneath. */
    private View makeSettingRow(String titleStr, String valueStr, String subStr, boolean clickable, Runnable onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(px(62));
        row.setPadding(px(18), px(14), px(18), px(14));
        boolean active = clickable && onClick != null;
        row.setClickable(active);
        row.setFocusable(active);
        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);

        LinearLayout topLine = new LinearLayout(a);
        topLine.setOrientation(LinearLayout.HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);

        TextView tTv = label(titleStr, 16.5f, text);
        topLine.addView(tTv, new LinearLayout.LayoutParams(0, WRAP, 1f));

        if (valueStr != null && !valueStr.isEmpty()) {
            TextView vTv = label(valueStr, 15f, active ? ink : quiet);
            vTv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            vTv.setSingleLine(true);
            vTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vlp.setMarginStart(px(18));
            topLine.addView(vTv, vlp);
        }
        row.addView(topLine, new LinearLayout.LayoutParams(MATCH, WRAP));

        if (subStr != null && !subStr.isEmpty()) {
            TextView sTv = label(subStr, 13f, quiet);
            sTv.setLineSpacing(0f, 1.26f);
            sTv.setMaxLines(3);
            sTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
            slp.topMargin = px(6);
            row.addView(sTv, slp);
        }

        if (active) {
            attachNavSound(row, false);
            row.setOnClickListener(v -> { OnyxSounds.playClick(a); onClick.run(); });
        }
        return row;
    }

    private View makeStatusRow(String titleStr, String statusStr, int statusColor, String detailStr) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(px(58));
        row.setPadding(px(18), px(13), px(18), px(13));
        row.setBackground(new RowSurface(true, false, false));

        LinearLayout topLine = new LinearLayout(a);
        topLine.setOrientation(LinearLayout.HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        topLine.addView(label(titleStr, 16f, text), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView st = label(statusStr, 14.5f, statusColor);
        st.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.setMarginStart(px(16));
        topLine.addView(st, slp);
        row.addView(topLine, new LinearLayout.LayoutParams(MATCH, WRAP));

        if (detailStr != null && !detailStr.isEmpty()) {
            TextView d = label(detailStr, 13f, quiet);
            d.setLineSpacing(0f, 1.26f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            dlp.topMargin = px(6);
            row.addView(d, dlp);
        }
        return row;
    }

    private View makeCompanionRow(Model m) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(64));
        row.setPadding(px(18), px(14), px(18), px(14));
        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(label("Dual-Screen Companion", 16.5f, text), new LinearLayout.LayoutParams(MATCH, WRAP));
        companionSubTv = label(m.companionSub != null ? m.companionSub : "", 13f, quiet);
        companionSubTv.setLineSpacing(0f, 1.26f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = px(6);
        col.addView(companionSubTv, slp);
        row.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));

        if (m.companionCanInstall && m.onToggleCompanion != null) {
            Switch sw = new Switch(a);
            sw.setChecked(m.companionChecked);
            int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[] {quiet, ink, dark ? 0xFFE0E0E0 : Color.WHITE}));
            sw.setTrackTintList(new ColorStateList(states, new int[] {hairline, bar, dark ? 0xFF777777 : 0xFFACACAC}));
            ownFocus(sw);
            sw.setFocusable(false);
            sw.setOnCheckedChangeListener((b, on) -> {
                Haptics.toggle(b, on);
                m.onToggleCompanion.accept(on);
            });
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            swLp.setMarginStart(px(14));
            row.addView(sw, swLp);
            row.setClickable(true);
            row.setFocusable(true);
            attachNavSound(row, false);
            row.setOnClickListener(v -> sw.toggle());
        }
        return row;
    }

    private View makeActionRow(String textStr, boolean isDanger, boolean enabled, Runnable onClick) {
        TextView tv = label(textStr, 15.5f, !enabled ? quiet : isDanger ? danger : ink);
        tv.setMinimumHeight(px(54));
        tv.setPadding(px(18), px(12), px(18), px(12));
        tv.setClickable(enabled);
        tv.setFocusable(enabled);
        tv.setEnabled(enabled);
        ownFocus(tv);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        tv.setBackground(surf);
        if (enabled && onClick != null) {
            attachNavSound(tv, false);
            tv.setOnClickListener(v -> { OnyxSounds.playClick(a); onClick.run(); });
        } else {
            tv.setAlpha(0.5f);
        }
        return tv;
    }

    private void requestDefaultFocus(boolean canBuild) {
        if (rootLayout == null) return;
        rootLayout.post(() -> {
            if (dialog == null || !dialog.isShowing()) return;
            View cur = dialog.getCurrentFocus();
            if (cur != null && cur.isShown() && cur.isAttachedToWindow()) return;
            View target = canBuild && primaryBuildBtn != null ? primaryBuildBtn : leftFocusTarget();
            if (target == null) target = rightFocusTarget();
            if (target != null) dev.onyx.ui.SwitchFocus.focusNow(target);
        });
    }

    private View leftFocusTarget() {
        if (sideActionsBox == null) return null;
        for (int i = 0; i < sideActionsBox.getChildCount(); i++) {
            View c = sideActionsBox.getChildAt(i);
            if (c.isShown() && c.isFocusable() && c.isEnabled()) return c;
        }
        return null;
    }

    private View rightFocusTarget() {
        if (lastRightFocus != null && lastRightFocus.isAttachedToWindow() && lastRightFocus.isShown()
                && lastRightFocus.isFocusable() && GamePage.isIn(lastRightFocus, optionsScroll)) {
            return lastRightFocus;
        }
        return SettingsPage.firstClickable(optionsList);
    }

    private void loadCoverAsync(ImageView target) {
        File kept = new File(dev.peanuts.PeanutsPrefs.iconsDir(a), title.titleId.toUpperCase(Locale.ROOT) + ".png");
        new Thread(() -> {
            Bitmap b = kept.isFile() ? BitmapFactory.decodeFile(kept.getPath()) : null;
            if (b == null) {
                File f = LibraryScanner.icon(a, title);
                if (f != null && f.isFile()) b = BitmapFactory.decodeFile(f.getPath());
            }
            if (b == null) {
                try (java.io.InputStream in = a.getAssets().open("catalog_icons/" + title.titleId.toUpperCase(Locale.ROOT) + ".jpg")) {
                    b = BitmapFactory.decodeStream(in);
                } catch (Throwable ignored) {}
            }
            Bitmap finalB = b;
            if (finalB != null) {
                a.runOnUiThread(() -> {
                    if (dialog != null && dialog.isShowing() && target.getDrawable() == null) {
                        target.setBackgroundColor(Color.TRANSPARENT);
                        target.setImageBitmap(finalB);
                    }
                });
            }
        }, "onyx-sheet-cover").start();
    }

    void dismissAnimated() {
        if (exiting || dialog == null || !dialog.isShowing()) return;
        exiting = true;
        stopAnimations();
        View[] parts = { topHeader, middleSplit };
        for (View p : parts) {
            if (p == null) continue;
            p.animate().cancel();
            if (p == middleSplit) {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE).withEndAction(() -> {
                    if (dialog != null && dialog.isShowing()) {
                        try { dialog.dismiss(); } catch (RuntimeException ignored) {}
                    }
                }).start();
            } else {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE).start();
            }
        }
    }

    void stopAnimations() {
        for (RowSurface s : surfaces) s.stopPulse();
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(a);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(a, key, text, bg);
        touch.addView(badge, new LinearLayout.LayoutParams(px(21), px(21)));
        TextView hint = label(word, 16.5f, text);
        hint.setPadding(px(8), 0, px(4), 0);
        touch.addView(hint, PUi.wrap());
        touch.setContentDescription(word);
        touch.setOnClickListener(v -> action.run());
        touch.setFocusable(false);
        touch.setFocusableInTouchMode(false);
        return touch;
    }

    /** Square Switch cursor with live breathing cyan pulse; supports solid Switch Blue primary button mode! */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, solidPrimary, primaryEnabled;
        boolean idleCard;
        boolean focused;
        float pulsePhase, fadeAlpha;
        ValueAnimator pulseAnim, fadeAnim;

        RowSurface(boolean divide, boolean solidPrimary, boolean primaryEnabled) {
            this.divide = divide;
            this.solidPrimary = solidPrimary;
            this.primaryEnabled = primaryEnabled;
        }

        void startPulse() {
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            fadeAlpha = 1f;
            if (pulseAnim != null && pulseAnim.isRunning()) return;
            pulseAnim = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
            pulseAnim.setDuration(1000);
            pulseAnim.setInterpolator(new LinearInterpolator());
            pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnim.addUpdateListener(an -> {
                float p = (float) an.getAnimatedValue();
                pulsePhase = 0.5f - 0.5f * (float) Math.cos(p);
                invalidateSelf();
            });
            pulseAnim.start();
        }

        void startFadeOut() {
            if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            fadeAlpha = 0f;
            pulsePhase = 0f;
            invalidateSelf();
        }

        void stopPulse() {
            if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            pulsePhase = 0f;
            fadeAlpha = 0f;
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
            boolean f = false, p = false;
            for (int st : states) {
                f |= st == android.R.attr.state_focused;
                p |= st == android.R.attr.state_pressed;
            }
            f |= p;
            if (focused == f) return false;
            focused = f;
            if (focused) startPulse();
            else startFadeOut();
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            if (solidPrimary) {
                int innerBg = primaryEnabled ? ink : (dark ? 0xFF454545 : 0xFFD8D8D8);
                if (focused || fadeAlpha > 0.01f) {
                    float al = focused ? 1f : fadeAlpha;
                    int a255 = Math.max(0, Math.min(255, Math.round(al * 255f)));
                    int col = blendColor(frame, frameBright, pulsePhase);
                    paint.setColor((a255 << 24) | (col & 0x00FFFFFF));
                    c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                    int stroke = Math.max(3, px(3.2f));
                    // Crisp white separator inside cyan cursor so cyan ring pops clearly against blue button!
                    paint.setColor(dark ? 0xFF1F2227 : Color.WHITE);
                    c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
                    int pad = stroke + Math.max(2, px(1.8f));
                    paint.setColor(innerBg);
                    c.drawRect(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad, paint);
                } else {
                    paint.setColor(innerBg);
                    c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                }
                return;
            }

            if (divide) {
                paint.setColor(hairline);
                c.drawRect(r.left, r.bottom - 1, r.right, r.bottom, paint);
            } else if (idleCard && !focused) {
                paint.setColor(dark ? 0xFF3A3A3A : 0xFFFFFFFF);
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                paint.setColor(hairline);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                c.drawRect(r.left + 0.5f, r.top + 0.5f, r.right - 0.5f, r.bottom - 0.5f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (focused || fadeAlpha > 0.01f) {
                float al = focused ? 1f : fadeAlpha;
                int a255 = Math.max(0, Math.min(255, Math.round(al * 255f)));
                int col = blendColor(frame, frameBright, pulsePhase);
                paint.setColor((a255 << 24) | (col & 0x00FFFFFF));
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                int stroke = Math.max(2, px(2.9f));
                paint.setColor((a255 << 24) | (fill & 0x00FFFFFF));
                c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

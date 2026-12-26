package dev.peanuts.users;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;
import dev.onyx.ui.SwitchMotion;
import dev.onyx.ui.SwitchScrollFocus;
import dev.peanuts.mii.MiiEditor;
import dev.peanuts.mii.MiiStore;
import dev.peanuts.ui.Feel;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

/**
 * 1:1 Nintendo Switch Horizon OS User Icon Creator ("Edit User Icon"):
 * - Strict 3-band Switch layout (Header -> Split Pane -> Pro Controller Footer)
 * - Left sidebar (34%): live layered preview (Background/Color + Character/Icon + Frame),
 *   3 Switch category tabs (Character, Background, Frame) with Switch Blue active bar,
 *   and prominent Switch Blue "Use This Icon" button (+ "Edit Mii…" when a Mii is selected).
 * - Right pane (66%): strictly bounded ScrollView with {@link SwitchScrollFocus} and zero focus teleporting:
 *   - Character: Switch Icons (Console icons + all bundled Switch Online icons together) and Miis (+ New Mii)
 *   - Background: Unified Solid Colors (72 Switch colors) + Switch Backgrounds (all 1,543 patterned backgrounds)
 *   - Frame: No Frame + all 1,173 Switch Online frames overlaid live over your icon & background.
 */
public final class PictureActivity extends Activity {
    public static final String EXTRA_UID = "dev.peanuts.user.uid", EXTRA_INDEX = "dev.peanuts.user.index";
    static final int EDIT = 1;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int SECTION_CHAR = 0;
    private static final int SECTION_BG = 1;

    private static final int CHAR_SWITCH = 0; // Console icons from user's firmware
    private static final int CHAR_MII = 1;

    private static final int SW_PAGE_SIZE = 30;

    private String uid, name;
    private UserPictures.Picture pick;
    private int section = SECTION_CHAR;
    private int charTab = CHAR_SWITCH;

    // Paginated Console Icons (from user's firmware via FirmwarePictures)
    private int swIconPage = 0;
    private volatile int swPageGen = 0;
    private List<String> unifiedSwitchSources = Collections.emptyList();
    private LinearLayout swIconGridHost;
    private TextView swIconPrev, swIconNext, swIconBack10, swIconFwd10, swIconLabel;

    private final TextView[] charSubTabViews = new TextView[2];

    private boolean dark;
    private Typeface font;
    private int bg, sideBg, text, quiet, ink, bar, frameCol, frameBright, fill, rule, hairline;
    private float scale;
    private final List<RowSurface> surfaces = new ArrayList<>();
    private final List<RowSurface> rightSurfaces = new ArrayList<>();

    private LinearLayout rootLayout, topHeader, middleSplit, rightPane;
    private ScrollView sideScroll, rightScroll;
    private FrameLayout previewHost;
    private TextView recipeTv;
    private View useBtn, editMiiBtn, lastRightFocus;
    private final TextView[] catEntries = new TextView[2];

    // Live check badges & selection rings in the right grid so clicking NEVER teleports focus!
    private final Map<String, View> charChecks = new HashMap<>();
    private final Map<String, View> charTiles = new HashMap<>();
    private final Map<String, View> bgChecks = new HashMap<>();
    private final Map<String, View> bgTiles = new HashMap<>();

    private boolean exiting;
    private boolean restoringPageFocus;

    /** Returns the child tile index (0..29) if current focus is inside host's GridLayout, else -1. */
    private int focusedTileIndexIn(LinearLayout host) {
        if (host == null) return -1;
        View cur = getCurrentFocus();
        if (cur == null || !isDescendant(cur, host)) return -1;
        for (int i = 0; i < host.getChildCount(); i++) {
            View ch = host.getChildAt(i);
            if (ch instanceof GridLayout) {
                GridLayout g = (GridLayout) ch;
                for (int k = 0; k < g.getChildCount(); k++) {
                    View tile = g.getChildAt(k);
                    if (tile == cur || isDescendant(cur, tile)) return k;
                }
            }
        }
        return -1;
    }

    /**
     * Replaces a paginated grid's children while keeping the cursor 100% stationary at the exact same
     * tile slot (0..29) when browsing with L2/R2 triggers — preventing Android's removeAllViews() from
     * ever teleporting focus into the sidebar tabs or out of the current tab!
     */
    private void swapGridPreservingFocus(LinearLayout host, Runnable rebuild) {
        if (host == null) return;
        int prevIdx = focusedTileIndexIn(host);
        if (prevIdx < 0) {
            rebuild.run();
            return;
        }
        restoringPageFocus = true;
        int oldRootDesc = rootLayout != null ? rootLayout.getDescendantFocusability() : ViewGroup.FOCUS_AFTER_DESCENDANTS;
        if (rootLayout != null) rootLayout.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        try {
            rebuild.run();
        } finally {
            if (rootLayout != null) rootLayout.setDescendantFocusability(oldRootDesc);
        }
        GridLayout newGrid = null;
        for (int i = 0; i < host.getChildCount(); i++) {
            if (host.getChildAt(i) instanceof GridLayout) {
                newGrid = (GridLayout) host.getChildAt(i);
                break;
            }
        }
        if (newGrid != null && newGrid.getChildCount() > 0) {
            int idx = Math.max(0, Math.min(prevIdx, newGrid.getChildCount() - 1));
            View target = newGrid.getChildAt(idx);
            dev.onyx.ui.SwitchFocus.focusNow(target);
        }
        restoringPageFocus = false;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        OnyxTheme.applyWindow(this);
        initTheme();

        uid = getIntent().getStringExtra(EXTRA_UID);
        int index = getIntent().getIntExtra(EXTRA_INDEX, 0);
        name = "";
        for (UsersPort.User u : UsersPort.list(this)) if (u.uid.equals(uid)) name = u.name;
        pick = UserPictures.of(getFilesDir(), uid, index);

        if (saved != null) {
            pick = new UserPictures.Picture(
                    saved.getString("source", pick.source),
                    saved.getInt("bg", pick.background),
                    "", "");
            section = Math.max(0, Math.min(1, saved.getInt("section", SECTION_CHAR)));
            charTab = saved.getInt("charTab", defaultCharTab(pick));
            if (charTab != CHAR_SWITCH && charTab != CHAR_MII) charTab = CHAR_SWITCH;
        } else {
            // Clear any legacy bgImage/frame so preview matches clean solid-color + console/Mii icons
            if (pick.hasBgImage() || pick.hasFrame() || pick.switchIcon() != null) {
                pick = new UserPictures.Picture(pick.switchIcon() != null ? "" : pick.source, pick.background, "", "");
            }
            charTab = defaultCharTab(pick);
        }

        buildChrome();
        renderSection(false);
    }

    private static int defaultCharTab(UserPictures.Picture p) {
        if (p.mii() != null) return CHAR_MII;
        return CHAR_SWITCH;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("source", pick.source);
        out.putInt("bg", pick.background);
        out.putString("bgImg", pick.bgImage);
        out.putString("frame", pick.frame);
        out.putInt("section", section);
        out.putInt("charTab", charTab);
    }

    @Override protected void onDestroy() {
        stopAllAnimations();
        super.onDestroy();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent ev) {
        int code = ev.getKeyCode();
        if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) {
            if (code == KeyEvent.KEYCODE_BUTTON_L1) {
                stepSection(-1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_R1) {
                stepSection(1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_PAGE_UP) {
                stepActivePage(-1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BUTTON_R2 || code == KeyEvent.KEYCODE_PAGE_DOWN) {
                stepActivePage(1);
                return true;
            }
        }
        if (ev.getAction() == KeyEvent.ACTION_UP && (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
            handleBack();
            return true;
        }
        return super.dispatchKeyEvent(ev);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        View cur = getCurrentFocus();
        if (cur != null && rightScroll != null && isDescendant(cur, rightScroll)) {
            OnyxSounds.playDock(this);
            if (catEntries[section] != null) catEntries[section].requestFocus();
            return;
        }
        exitAnimated();
    }

    private void exitAnimated() {
        if (exiting) return;
        exiting = true;
        OnyxSounds.playBack(this);
        stopAllAnimations();
        if (middleSplit == null) { finish(); return; }
        for (View p : new View[] { topHeader, middleSplit }) {
            if (p == null) continue;
            p.animate().cancel();
            if (p == middleSplit) {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE)
                        .withEndAction(this::finish).start();
            } else {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE).start();
            }
        }
    }

    private void initTheme() {
        dark = OnyxTheme.dark(this);
        font = OnyxTheme.switchFont(this);
        bg = OnyxTheme.bg(this);
        sideBg = OnyxTheme.style(this) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        text = dark ? 0xFFF7F7F7 : 0xFF232323;
        quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        ink = dark ? 0xFF56E2D8 : 0xFF3150F0;
        bar = ink;
        frameCol = SwitchMotion.SWITCH_CYAN_BASE;
        frameBright = SwitchMotion.SWITCH_CYAN_BRIGHT;
        fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        hairline = dark ? 0xFF535353 : 0xFFD0D0D0;

        Rect full = QlaunchHome.fullDisplayBounds(this);
        float d = Math.max(1f, getResources().getDisplayMetrics().density);
        float wDp = full.width() / d;
        float hDp = full.height() / d;
        scale = Math.max(0.76f, Math.min(1.20f, Math.min(wDp / 960f, hDp / 540f)));
    }

    private int px(float units) { return PUi.dp(this, units * scale); }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
        v.setSoundEffectsEnabled(false);
    }

    private TextView label(CharSequence str, float size, int color) {
        TextView t = new TextView(this);
        t.setText(str);
        t.setTypeface(font);
        t.setTextSize(size * scale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private View line(boolean strong) {
        View v = new View(this);
        v.setBackgroundColor(strong ? rule : hairline);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    // ---- Switch OS 3-Band Chrome ----

    private void buildChrome() {
        stopAllAnimations();

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(bg);
        rootLayout.setLayoutParams(new ViewGroup.LayoutParams(MATCH, MATCH));

        // 1. Top Header
        topHeader = new LinearLayout(this);
        topHeader.setOrientation(LinearLayout.VERTICAL);
        topHeader.setBackgroundColor(bg);

        LinearLayout titleRow = PUi.row(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(px(26), 0, px(26), 0);

        TextView headTitle = label("Edit User Icon", 22, text);
        headTitle.setAccessibilityHeading(true);
        titleRow.addView(headTitle, PUi.weight());

        TextView userLabel = label(name.isEmpty() ? "User Icon" : name, 14.5f, quiet);
        userLabel.setSingleLine(true);
        userLabel.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(userLabel, new LinearLayout.LayoutParams(WRAP, WRAP));

        topHeader.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(60)));
        topHeader.addView(line(true));
        rootLayout.addView(topHeader, new LinearLayout.LayoutParams(MATCH, WRAP));

        // 2. Middle Split Pane
        middleSplit = new LinearLayout(this);
        middleSplit.setOrientation(LinearLayout.HORIZONTAL);
        middleSplit.setBackgroundColor(bg);

        // Left Sidebar (Live Preview + 3 Categories + Save Button)
        sideScroll = new ScrollView(this) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;
            }
            @Override public View focusSearch(View focused, int dir) {
                if (dir == FOCUS_RIGHT) {
                    View t = rightFocusTarget();
                    if (t != null) return t;
                }
                if (dir == FOCUS_LEFT) return focused;
                View next = super.focusSearch(focused, dir);
                if ((dir == FOCUS_UP || dir == FOCUS_DOWN) && next != null && !isDescendant(next, this)) return focused;
                return next;
            }
        };
        sideScroll.setBackgroundColor(sideBg);
        sideScroll.setFillViewport(true);
        sideScroll.setFocusable(false);
        sideScroll.setVerticalScrollBarEnabled(false);
        sideScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        SwitchScrollFocus.attach(sideScroll, px(32));

        LinearLayout sideCol = new LinearLayout(this);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setGravity(Gravity.CENTER_HORIZONTAL);
        sideCol.setPadding(px(18), px(14), px(18), px(16));

        // Live Large Layered Preview
        FrameLayout previewFrame = new FrameLayout(this);
        GradientDrawable pfBg = new GradientDrawable();
        pfBg.setColor(dark ? 0xFF3E3E3E : 0xFFFFFFFF);
        pfBg.setStroke(Math.max(1, px(1)), hairline);
        pfBg.setCornerRadius(px(8));
        previewFrame.setBackground(pfBg);
        int pfPad = px(3);
        previewFrame.setPadding(pfPad, pfPad, pfPad, pfPad);

        previewHost = new FrameLayout(this);
        int prevDp = Math.max(92, Math.round(112 * scale));
        int prevPx = PUi.dp(this, prevDp);
        previewFrame.addView(previewHost, new FrameLayout.LayoutParams(prevPx, prevPx));
        sideCol.addView(previewFrame, new LinearLayout.LayoutParams(WRAP, WRAP));

        recipeTv = label("", 11.5f, quiet);
        recipeTv.setGravity(Gravity.CENTER_HORIZONTAL);
        recipeTv.setMaxLines(2);
        recipeTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        rlp.topMargin = px(7);
        sideCol.addView(recipeTv, rlp);

        View div1 = line(false);
        LinearLayout.LayoutParams d1lp = new LinearLayout.LayoutParams(MATCH, 1);
        d1lp.topMargin = px(10);
        d1lp.bottomMargin = px(6);
        sideCol.addView(div1, d1lp);

        // 2 Switch Category Tabs: Character / Background
        String[] catNames = { "Character", "Background" };
        for (int i = 0; i < catNames.length; i++) {
            final int idx = i;
            TextView cat = label(catNames[i], 16.5f, text);
            cat.setMinHeight(px(46));
            cat.setPadding(px(18), px(4), px(8), px(4));
            cat.setFocusable(true);
            cat.setClickable(true);
            ownFocus(cat);
            RowSurface surf = new RowSurface(false, true, false, false);
            surfaces.add(surf);
            cat.setBackground(surf);
            cat.setOnClickListener(v -> {
                OnyxSounds.playClick(this);
                selectSection(idx, true);
            });
            cat.setOnFocusChangeListener((v, has) -> {
                if (has && !restoringPageFocus) {
                    OnyxSounds.playDock(this);
                    if (section != idx) selectSection(idx, false);
                }
            });
            sideCol.addView(cat, new LinearLayout.LayoutParams(MATCH, WRAP));
            catEntries[i] = cat;
        }

        // Primary Save Button ("Use This Icon")
        useBtn = makePrimaryButton("Use This Icon", this::saveAndFinish);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ulp.topMargin = px(12);
        sideCol.addView(useBtn, ulp);

        // Secondary Edit Mii button (only visible when a Mii is selected)
        editMiiBtn = makeSecondaryButton("Edit This Mii…", () -> {
            if (pick.mii() != null) MiiEditor.edit(this, EDIT, pick.mii());
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        mlp.topMargin = px(8);
        sideCol.addView(editMiiBtn, mlp);

        sideScroll.addView(sideCol, new FrameLayout.LayoutParams(MATCH, WRAP));
        middleSplit.addView(sideScroll, new LinearLayout.LayoutParams(0, MATCH, 0.34f));

        View sideDivider = new View(this);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);
        middleSplit.addView(sideDivider, new LinearLayout.LayoutParams(1, MATCH));

        // Right Pane (Strictly bounded ScrollView + SwitchScrollFocus!)
        rightScroll = new ScrollView(this) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;
            }
            @Override public View focusSearch(View focused, int dir) {
                if (dir == FOCUS_LEFT) {
                    // Only jump back to left sidebar when at the left edge of the grid
                    View leftInGrid = android.view.FocusFinder.getInstance().findNextFocus(this, focused, dir);
                    if (leftInGrid != null && isDescendant(leftInGrid, this)) return leftInGrid;
                    return catEntries[section] != null ? catEntries[section] : useBtn;
                }
                if (dir == FOCUS_RIGHT) {
                    View rightInGrid = android.view.FocusFinder.getInstance().findNextFocus(this, focused, dir);
                    return (rightInGrid != null && isDescendant(rightInGrid, this)) ? rightInGrid : focused;
                }
                View next = super.focusSearch(focused, dir);
                if ((dir == FOCUS_UP || dir == FOCUS_DOWN) && next != null && !isDescendant(next, this)) return focused;
                return next;
            }
        };
        rightScroll.setBackgroundColor(bg);
        rightScroll.setClipToPadding(true);
        rightScroll.setFocusable(false);
        rightScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        SwitchScrollFocus.attach(rightScroll, px(48));

        rightPane = new LinearLayout(this);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        rightPane.setPadding(px(26), px(16), px(26), px(36));
        rightScroll.addView(rightPane, new FrameLayout.LayoutParams(MATCH, WRAP));
        middleSplit.addView(rightScroll, new LinearLayout.LayoutParams(0, MATCH, 0.66f));

        rootLayout.addView(middleSplit, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // 3. Bottom Switch Footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));

        LinearLayout hints = PUi.row(this);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(px(26), 0, px(26), 0);

        ImageView pad = new ImageView(this);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(32), px(32)));
        hints.addView(PUi.spacer(this));
        hints.addView(prompt("B", "Back", this::handleBack));
        hints.addView(prompt("A", "OK", () -> {
            View f = getCurrentFocus();
            if (f != null && f.isClickable()) f.performClick();
        }));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(52)));
        rootLayout.addView(footer, new LinearLayout.LayoutParams(MATCH, WRAP));

        rootLayout.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int edge = Math.max(0, px(12));
            topHeader.setPadding(safe.left + edge, safe.top, safe.right + edge, 0);
            footer.setPadding(safe.left + edge, 0, safe.right + edge, safe.bottom);
            middleSplit.setPadding(safe.left, 0, safe.right, 0);
            return in;
        });

        setContentView(rootLayout);
        OnyxTheme.applyWindow(this);
        rootLayout.requestApplyInsets();

        rootLayout.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (now != null && isDescendant(now, rightScroll)) lastRightFocus = now;
        });

        refreshPreview();
        updateCategoryHighlight();

        // Calm Switch entrance fade
        for (View p : new View[] { topHeader, middleSplit }) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setStartDelay(35).setDuration(225).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        }
        dev.onyx.ui.SwitchFocus.ensureOnWindowReady(getWindow(), () -> catEntries[section] != null ? catEntries[section] : useBtn);
    }

    private void stepSection(int delta) {
        int next = Math.max(0, Math.min(1, section + Integer.signum(delta)));
        if (next == section) return;
        OnyxSounds.playDock(this);
        selectSection(next, false);
        if (catEntries[next] != null) catEntries[next].requestFocus();
    }

    private void selectSection(int idx, boolean focusRight) {
        section = idx;
        updateCategoryHighlight();
        renderSection(focusRight);
    }

    private void updateCategoryHighlight() {
        for (int i = 0; i < catEntries.length; i++) {
            TextView tv = catEntries[i];
            if (tv == null) continue;
            boolean sel = i == section;
            tv.setSelected(sel);
            tv.setFocusedByDefault(sel);
            tv.setTextColor(sel ? ink : text);
        }
    }

    private void refreshPreview() {
        if (previewHost != null) {
            previewHost.removeAllViews();
            int prevDp = Math.max(92, Math.round(112 * scale));
            previewHost.addView(UserFace.box(this, name, pick, prevDp, 8, false));
        }
        if (recipeTv != null) {
            String src = pick.firmware() != null ? "Console Icon"
                    : pick.mii() != null ? "Custom Mii"
                    : "Initials";
            String bgPart = " · " + UserPictures.BACKGROUND_NAMES[pick.background];
            recipeTv.setText(src + bgPart);
        }
        if (useBtn != null) {
            useBtn.setEnabled(true);
            useBtn.setAlpha(1f);
        }
        if (editMiiBtn != null) {
            editMiiBtn.setVisibility(pick.mii() != null ? View.VISIBLE : View.GONE);
        }
    }

    // ---- Right Pane Rendering (Character / Background / Frame) ----

    private void renderSection(boolean focusRight) {
        for (RowSurface s : rightSurfaces) s.stopPulse();
        rightSurfaces.clear();
        charChecks.clear(); charTiles.clear();
        bgChecks.clear(); bgTiles.clear();
        rightPane.removeAllViews();
        lastRightFocus = null;
        if (rightScroll != null) rightScroll.scrollTo(0, 0);

        if (section == SECTION_CHAR) renderCharacterSection();
        else renderBackgroundSection();

        if (focusRight) {
            rightPane.post(() -> {
                View first = findFirstFocusable(rightPane);
                if (first != null) first.requestFocus();
            });
        }
    }

    private int gridColumns(int tileDp) {
        Rect full = QlaunchHome.fullDisplayBounds(this);
        float d = Math.max(1f, getResources().getDisplayMetrics().density);
        float rightDp = (full.width() / d) * 0.66f - 56f;
        return Math.max(4, Math.min(7, Math.round(rightDp / (tileDp + 10f))));
    }

    // ---- 1. Character / Icon Section (Switch Icons [Console + Switch Online], Miis) ----

    private void renderCharacterSection() {
        // Sub-tabs row: Switch Icons | Miis
        LinearLayout subRow = PUi.row(this);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] subs = { "Switch Icons", "Miis" };
        for (int i = 0; i < subs.length; i++) {
            final int k = i;
            TextView pill = makeSubTabPill(subs[i], charTab == k, () -> {
                if (charTab == k) return;
                charTab = k;
                renderSection(false);
                // Keep focus cleanly on the exact sub-tab the user clicked (never jump up/left!)
                rightPane.post(() -> {
                    if (charSubTabViews[k] != null && charSubTabViews[k].isAttachedToWindow()) {
                        charSubTabViews[k].requestFocus();
                    }
                });
            });
            charSubTabViews[i] = pill;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            if (i > 0) lp.setMarginStart(px(10));
            subRow.addView(pill, lp);
        }
        rightPane.addView(subRow, new LinearLayout.LayoutParams(MATCH, WRAP));

        View hr = line(false);
        LinearLayout.LayoutParams hrlp = new LinearLayout.LayoutParams(MATCH, 1);
        hrlp.topMargin = px(12);
        hrlp.bottomMargin = px(12);
        rightPane.addView(hr, hrlp);

        int tileDp = 78;
        int cols = gridColumns(tileDp);

        if (charTab == CHAR_SWITCH) {
            // Console profile icons extracted from the user's own Switch firmware (Peanuts Native FirmwarePictures) + Initials option
            List<String> fwPics = FirmwarePictures.names(this);
            List<String> allSrc = new ArrayList<>(fwPics.size() + 1);
            allSrc.add(""); // Solid color + user initial
            for (String fw : fwPics) allSrc.add("fw:" + fw);
            unifiedSwitchSources = allSrc;

            if (fwPics.isEmpty()) {
                TextView note = label("Import your console firmware in Settings › System to unlock your console's built-in Switch profile icons, or create a custom Mii.", 13.5f, quiet);
                note.setPadding(px(14), px(12), px(14), px(12));
                note.setBackground(PUi.round(fill, px(8), hairline, 1));
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
                nlp.bottomMargin = px(12);
                rightPane.addView(note, nlp);
            } else if (allSrc.size() > SW_PAGE_SIZE) {
                LinearLayout pbar = PUi.row(this);
                pbar.setGravity(Gravity.CENTER_VERTICAL);
                swIconBack10 = makeCompactPill("«10", false, () -> stepSwIconPage(-10));
                swIconPrev = makeCompactPill("◀ Prev", false, () -> stepSwIconPage(-1));
                swIconLabel = label("", 13.5f, quiet);
                swIconLabel.setGravity(Gravity.CENTER);
                swIconLabel.setSingleLine(true);
                swIconLabel.setEllipsize(TextUtils.TruncateAt.END);
                swIconNext = makeCompactPill("Next ▶", false, () -> stepSwIconPage(1));
                swIconFwd10 = makeCompactPill("10»", false, () -> stepSwIconPage(10));

                pbar.addView(swIconBack10, new LinearLayout.LayoutParams(WRAP, WRAP));
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(WRAP, WRAP); mp.setMarginStart(px(6));
                pbar.addView(swIconPrev, mp);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                llp.setMarginStart(px(8)); llp.setMarginEnd(px(8));
                pbar.addView(swIconLabel, llp);
                pbar.addView(swIconNext, new LinearLayout.LayoutParams(WRAP, WRAP));
                LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(WRAP, WRAP); fp.setMarginStart(px(6));
                pbar.addView(swIconFwd10, fp);
                rightPane.addView(pbar, new LinearLayout.LayoutParams(MATCH, WRAP));
            } else {
                swIconBack10 = swIconPrev = swIconNext = swIconFwd10 = swIconLabel = null;
            }

            swIconGridHost = new LinearLayout(this);
            swIconGridHost.setOrientation(LinearLayout.VERTICAL);
            rightPane.addView(swIconGridHost, new LinearLayout.LayoutParams(MATCH, WRAP));
            refreshSwIconPage();
        } else {
            List<MiiStore.Mii> miis = MiiStore.load(getFilesDir());
            addRightHeading("Your Miis (" + miis.size() + ")", false);
            GridLayout miiGrid = makeGrid(cols);
            miiGrid.addView(makeNewMiiTile(tileDp), gridCellLp(tileDp));
            for (MiiStore.Mii m : miis) {
                String id = MiiStore.hex(m.createId);
                String src = "mii:" + id;
                UserPictures.Picture previewPic = new UserPictures.Picture(src, pick.background, pick.bgImage, "");
                miiGrid.addView(makeCharacterTile(src, previewPic, tileDp, m.name), gridCellLp(tileDp));
            }
            rightPane.addView(miiGrid, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
    }

    private View makeCharacterTile(String src, UserPictures.Picture previewPic, int tileDp, String caption) {
        boolean sel = src.equals(pick.source);
        FrameLayout cell = new FrameLayout(this);
        cell.setFocusable(true);
        cell.setClickable(true);
        ownFocus(cell);
        int pad = px(4);
        cell.setPadding(pad, pad, pad, pad);

        RowSurface surf = new RowSurface(false, false, false, true);
        rightSurfaces.add(surf);
        cell.setForeground(surf);

        int innerDp = tileDp - 8;
        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.CENTER_HORIZONTAL);
        stack.addView(UserFace.box(this, caption != null ? caption : name, previewPic, innerDp, 8, false));
        if (caption != null && !caption.isEmpty()) {
            TextView cap = label(caption, 11.5f, text);
            cap.setSingleLine(true);
            cap.setEllipsize(TextUtils.TruncateAt.END);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
            clp.topMargin = px(3);
            stack.addView(cap, clp);
        }
        cell.addView(stack, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER));

        View chk = makeCheckBadge();
        chk.setVisibility(sel ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(px(20), px(20), Gravity.TOP | Gravity.END);
        blp.setMargins(0, px(2), px(2), 0);
        cell.addView(chk, blp);

        charChecks.put(src, chk);
        charTiles.put(src, cell);
        applyTileLift(cell, sel, false);

        cell.setOnFocusChangeListener((v, has) -> { if (has && !restoringPageFocus) OnyxSounds.playNav(this); });
        cell.setOnClickListener(v -> {
            OnyxSounds.playClick(this);
            Haptics.play(v, Haptics.Word.CLICK);
            String prev = pick.source;
            pick = pick.withSource(src);
            if (charChecks.containsKey(prev)) {
                charChecks.get(prev).setVisibility(View.GONE);
                applyTileLift(charTiles.get(prev), false, true);
            }
            chk.setVisibility(View.VISIBLE);
            applyTileLift(cell, true, true);
            refreshPreview();
            // Keep focus firmly right here — NEVER teleport!
            v.requestFocus();
        });
        return cell;
    }

    private View makeNewMiiTile(int tileDp) {
        FrameLayout cell = new FrameLayout(this);
        cell.setFocusable(true);
        cell.setClickable(true);
        ownFocus(cell);
        int pad = px(4);
        cell.setPadding(pad, pad, pad, pad);

        RowSurface surf = new RowSurface(false, false, false, true);
        rightSurfaces.add(surf);
        cell.setForeground(surf);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setBackground(PUi.round(fill, px(8), hairline, 1));
        int sz = PUi.dp(this, tileDp - 8);
        TextView plus = label("+", 28, ink);
        plus.setGravity(Gravity.CENTER);
        TextView lbl = label("New Mii", 11.5f, text);
        lbl.setGravity(Gravity.CENTER);
        inner.addView(plus);
        inner.addView(lbl);
        cell.addView(inner, new FrameLayout.LayoutParams(sz, sz, Gravity.CENTER));

        cell.setOnFocusChangeListener((v, has) -> { if (has && !restoringPageFocus) OnyxSounds.playNav(this); });
        cell.setOnClickListener(v -> {
            OnyxSounds.playClick(this);
            MiiEditor.edit(this, EDIT, null);
        });
        return cell;
    }

    private void stepActivePage(int delta) {
        if (section == SECTION_CHAR && charTab == CHAR_SWITCH && unifiedSwitchSources.size() > SW_PAGE_SIZE) {
            stepSwIconPage(delta);
        }
    }

    private void stepSwIconPage(int delta) {
        int totalPages = Math.max(1, (unifiedSwitchSources.size() + SW_PAGE_SIZE - 1) / SW_PAGE_SIZE);
        int next = Math.max(0, Math.min(totalPages - 1, swIconPage + delta));
        if (next == swIconPage) return;
        swIconPage = next;
        OnyxSounds.playDock(this);
        refreshSwIconPage();
    }

    private void refreshSwIconPage() {
        if (swIconGridHost == null) return;
        swapGridPreservingFocus(swIconGridHost, () -> {
            final int gen = ++swPageGen;
            charChecks.clear();
            charTiles.clear();
            swIconGridHost.removeAllViews();

            int total = unifiedSwitchSources.size();
            int totalPages = Math.max(1, (total + SW_PAGE_SIZE - 1) / SW_PAGE_SIZE);
            if (swIconPage >= totalPages) swIconPage = totalPages - 1;
            if (swIconPage < 0) swIconPage = 0;

            if (swIconPrev != null) swIconPrev.setAlpha(swIconPage > 0 ? 1f : 0.40f);
            if (swIconBack10 != null) swIconBack10.setAlpha(swIconPage > 0 ? 1f : 0.40f);
            if (swIconNext != null) swIconNext.setAlpha(swIconPage + 1 < totalPages ? 1f : 0.40f);
            if (swIconFwd10 != null) swIconFwd10.setAlpha(swIconPage + 1 < totalPages ? 1f : 0.40f);
            if (swIconLabel != null) {
                swIconLabel.setText("Page " + (swIconPage + 1) + " of " + totalPages + "  ·  " + total + " icons (L2/R2)");
            }

            int start = swIconPage * SW_PAGE_SIZE;
            int end = Math.min(total, start + SW_PAGE_SIZE);
            int tileDp = 78;
            int cols = gridColumns(tileDp);
            GridLayout g = makeGrid(cols);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(MATCH, WRAP);
            glp.topMargin = px(10);
            for (int i = start; i < end; i++) {
                String src = unifiedSwitchSources.get(i);
                UserPictures.Picture previewPic = new UserPictures.Picture(src, pick.background, "", "");
                g.addView(makeCharacterTile(src, previewPic, tileDp, src.isEmpty() ? "Initials" : null), gridCellLp(tileDp));
            }
            swIconGridHost.addView(g, glp);
        });
    }

    // ---- 2. Solid Color Background Section (72 Switch Solid Colors) ----

    private void renderBackgroundSection() {
        // Part A: 72 Official Nintendo Switch Online Solid Colors (12 hue columns × 6 brightness rows!)
        addRightHeading("Solid Colors (" + UserPictures.BACKGROUNDS.length + ")", false);
        GridLayout colorGrid = makeGrid(12);
        for (int k = 0; k < UserPictures.BACKGROUNDS.length; k++) {
            final int idx = k;
            String key = "c:" + k;
            boolean sel = !pick.hasBgImage() && pick.background == k;

            FrameLayout sw = new FrameLayout(this);
            sw.setFocusable(true);
            sw.setClickable(true);
            ownFocus(sw);
            sw.setContentDescription(UserPictures.BACKGROUND_NAMES[k]);
            int pad = px(3);
            sw.setPadding(pad, pad, pad, pad);

            RowSurface surf = new RowSurface(false, false, false, true);
            rightSurfaces.add(surf);
            sw.setForeground(surf);

            View swatchFill = new View(this);
            int col = 0xff000000 | UserPictures.BACKGROUNDS[k];
            swatchFill.setBackground(PUi.round(col, px(5), dark ? 0x33FFFFFF : 0x26000000, 1));
            sw.addView(swatchFill, new FrameLayout.LayoutParams(MATCH, MATCH));

            TextView chk = new TextView(this);
            chk.setText("✓");
            chk.setTextSize(12.5f * scale);
            double lum = 0.299 * ((col >> 16) & 0xFF) + 0.587 * ((col >> 8) & 0xFF) + 0.114 * (col & 0xFF);
            chk.setTextColor(lum > 180 ? 0xFF1A1C20 : Color.WHITE);
            chk.setTypeface(Typeface.DEFAULT_BOLD);
            chk.setGravity(Gravity.CENTER);
            chk.setVisibility(sel ? View.VISIBLE : View.GONE);
            sw.addView(chk, new FrameLayout.LayoutParams(MATCH, MATCH));

            bgChecks.put(key, chk);
            bgTiles.put(key, sw);

            sw.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(this); });
            sw.setOnClickListener(v -> {
                OnyxSounds.playClick(this);
                Haptics.play(v, Haptics.Word.CLICK);
                clearAllBgSelection();
                pick = pick.withBackground(idx);
                chk.setVisibility(View.VISIBLE);
                refreshPreview();
                v.requestFocus();
            });

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = px(34);
            int m = px(2);
            lp.setMargins(m, m, m, m);
            colorGrid.addView(sw, lp);
        }
        rightPane.addView(colorGrid, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private void clearAllBgSelection() {
        for (Map.Entry<String, View> e : bgChecks.entrySet()) {
            if (e.getValue().getVisibility() == View.VISIBLE) {
                e.getValue().setVisibility(View.GONE);
            }
        }
    }

    // ---- UI Pieces ----

    private void addRightHeading(String titleStr, boolean topGap) {
        TextView h = label(titleStr, 14.5f, quiet);
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), topGap ? px(20) : px(2), px(4), px(8));
        rightPane.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private GridLayout makeGrid(int cols) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(cols);
        g.setClipChildren(false);
        g.setClipToPadding(false);
        return g;
    }

    private GridLayout.LayoutParams gridCellLp(int tileDp) {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED));
        lp.width = PUi.dp(this, tileDp);
        int m = px(3);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private View makeCheckBadge() {
        TextView chk = new TextView(this);
        chk.setText("✓");
        chk.setTextSize(11.5f * scale);
        chk.setTextColor(dark ? 0xFF14181C : Color.WHITE);
        chk.setTypeface(Typeface.DEFAULT_BOLD);
        chk.setGravity(Gravity.CENTER);
        chk.setIncludeFontPadding(false);
        chk.setBackground(PUi.round(ink, px(99), dark ? 0xFF14181C : Color.WHITE, px(1.5f)));
        return chk;
    }

    private void applyTileLift(View v, boolean selected, boolean animate) {
        if (v == null) return;
        float sc = selected ? 1.045f : 1.0f;
        float ty = selected ? -px(2) : 0f;
        if (animate) {
            v.animate().cancel();
            v.animate().scaleX(sc).scaleY(sc).translationY(ty).setDuration(110).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        } else {
            v.setScaleX(sc);
            v.setScaleY(sc);
            v.setTranslationY(ty);
        }
    }

    private TextView makeSubTabPill(String labelStr, boolean active, Runnable onClick) {
        TextView tv = label(labelStr, 14.5f, active ? (dark ? 0xFF14181C : Color.WHITE) : text);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(16), px(8), px(16), px(8));
        tv.setMinHeight(px(40));
        tv.setFocusable(true);
        tv.setClickable(true);
        ownFocus(tv);

        RowSurface surf = new RowSurface(false, false, active, false);
        surf.pillFill = active ? ink : (dark ? 0xFF3E3E3E : 0xFFE2E4E8);
        surf.isPill = true;
        rightSurfaces.add(surf);
        tv.setBackground(surf);

        // Distinct non-icon navigation sound (matches Switch Home dock vs game tiles!)
        tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playDock(this); });
        tv.setOnClickListener(v -> { OnyxSounds.playClick(this); onClick.run(); });
        return tv;
    }

    private TextView makeCompactPill(String labelStr, boolean active, Runnable onClick) {
        RowSurface surf = new RowSurface(false, false, active, false);
        surf.pillFill = active ? ink : (dark ? 0xFF3E3E3E : 0xFFE2E4E8);
        surf.isPill = true;
        rightSurfaces.add(surf);
        return makeCompactPillWithSurface(labelStr, active, surf, onClick);
    }

    private TextView makeCompactPillWithSurface(String labelStr, boolean active, RowSurface surf, Runnable onClick) {
        TextView tv = label(labelStr, 13f, active ? (dark ? 0xFF14181C : Color.WHITE) : text);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(px(12), px(6), px(12), px(6));
        tv.setMinHeight(px(36));
        tv.setFocusable(true);
        tv.setClickable(true);
        ownFocus(tv);
        tv.setBackground(surf);

        tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playDock(this); });
        tv.setOnClickListener(v -> { OnyxSounds.playClick(this); onClick.run(); });
        return tv;
    }

    private View makePrimaryButton(String textStr, Runnable onClick) {
        TextView tv = label(textStr, 15.5f, dark ? 0xFF14181C : Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(px(46));
        tv.setPadding(px(14), px(10), px(14), px(10));
        tv.setFocusable(true);
        tv.setClickable(true);
        ownFocus(tv);

        RowSurface surf = new RowSurface(false, false, true, false);
        surf.solidPrimary = true;
        surfaces.add(surf);
        tv.setBackground(surf);

        tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playDock(this); });
        tv.setOnClickListener(v -> { OnyxSounds.playClick(this); onClick.run(); });
        return tv;
    }

    private View makeSecondaryButton(String textStr, Runnable onClick) {
        TextView tv = label(textStr, 14f, ink);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(px(40));
        tv.setPadding(px(12), px(8), px(12), px(8));
        tv.setFocusable(true);
        tv.setClickable(true);
        ownFocus(tv);

        RowSurface surf = new RowSurface(false, false, false, false);
        surf.idleCard = true;
        surfaces.add(surf);
        tv.setBackground(surf);

        tv.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playDock(this); });
        tv.setOnClickListener(v -> { OnyxSounds.playClick(this); onClick.run(); });
        return tv;
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(this);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(this, key, text, bg);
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

    private View rightFocusTarget() {
        if (lastRightFocus != null && lastRightFocus.isAttachedToWindow() && lastRightFocus.isShown()
                && isDescendant(lastRightFocus, rightScroll)) {
            return lastRightFocus;
        }
        return findFirstFocusable(rightPane);
    }

    private static View findFirstFocusable(View root) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        if (root.isFocusable() && root.isClickable()) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findFirstFocusable(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean isDescendant(View child, View ancestor) {
        for (View v = child; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == ancestor) return true;
        }
        return false;
    }

    private void stopAllAnimations() {
        for (RowSurface s : surfaces) s.stopPulse();
        for (RowSurface s : rightSurfaces) s.stopPulse();
    }

    private void saveAndFinish() {
        try { UserPictures.set(getFilesDir(), uid, pick); }
        catch (IOException e) { Toast.makeText(this, "The icon could not be saved. Try again.", Toast.LENGTH_LONG).show(); return; }
        UserImages.write(this, uid, pick);
        Feel.done(this);
        setResult(RESULT_OK);
        exitAnimated();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        String id = MiiEditor.result(result, data);
        if (request == EDIT && id != null) {
            pick = pick.withSource("mii:" + id);
            section = SECTION_CHAR;
            charTab = CHAR_MII;
            refreshPreview();
            updateCategoryHighlight();
            renderSection(false);
        }
    }

    /** Crisp zero-lag Switch cursor surface supporting category bars, solid Switch Blue buttons, pills, and hollow tile rings. */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, category, activeAccent, hollow;
        boolean solidPrimary, idleCard, isPill;
        int pillFill;
        boolean focused, selected;
        float pulsePhase;
        ValueAnimator pulseAnim;

        RowSurface(boolean divide, boolean category, boolean activeAccent, boolean hollow) {
            this.divide = divide;
            this.category = category;
            this.activeAccent = activeAccent;
            this.hollow = hollow;
        }

        void startPulse() {
            if (pulseAnim != null && pulseAnim.isRunning()) return;
            pulseAnim = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
            pulseAnim.setDuration(1000);
            pulseAnim.setInterpolator(new LinearInterpolator());
            pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnim.addUpdateListener(an -> {
                pulsePhase = 0.5f - 0.5f * (float) Math.cos((float) an.getAnimatedValue());
                invalidateSelf();
            });
            pulseAnim.start();
        }

        void stopPulse() {
            if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
            pulsePhase = 0f;
            invalidateSelf();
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
            boolean f = false, s = false, p = false;
            for (int st : states) {
                f |= st == android.R.attr.state_focused;
                s |= st == android.R.attr.state_selected;
                p |= st == android.R.attr.state_pressed;
            }
            f |= p;
            if (focused == f && selected == s) return false;
            focused = f; selected = s;
            if (focused) startPulse();
            else stopPulse();
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            int stroke = Math.max(2, px(2.9f));

            if (hollow) {
                if (focused) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(stroke);
                    paint.setColor(blendColor(frameCol, frameBright, pulsePhase));
                    float h = stroke * 0.5f;
                    c.drawRoundRect(r.left + h, r.top + h, r.right - h, r.bottom - h, px(9), px(9), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                return;
            }

            if (solidPrimary || isPill) {
                int innerCol = solidPrimary ? ink : pillFill;
                if (focused) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(blendColor(frameCol, frameBright, pulsePhase));
                    c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                    paint.setColor(dark ? 0xFF1F2227 : Color.WHITE);
                    c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
                    int pad = stroke + Math.max(2, px(1.5f));
                    paint.setColor(innerCol);
                    c.drawRect(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad, paint);
                } else {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(innerCol);
                    c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                }
                return;
            }

            if (divide) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(hairline);
                c.drawRect(r.left, r.bottom - 1, r.right, r.bottom, paint);
            } else if (idleCard && !focused) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(dark ? 0xFF3A3A3A : 0xFFFFFFFF);
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                paint.setColor(hairline);
                c.drawRect(r.left + 0.5f, r.top + 0.5f, r.right - 0.5f, r.bottom - 0.5f, paint);
                paint.setStyle(Paint.Style.FILL);
            }

            if (focused) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(blendColor(frameCol, frameBright, pulsePhase));
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                paint.setColor(fill);
                c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
            }

            if (category && selected) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(bar);
                int inset = px(9);
                int bw = Math.max(3, px(3.5f));
                c.drawRect(r.left + px(7), r.top + inset, r.left + px(7) + bw, r.bottom - inset, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

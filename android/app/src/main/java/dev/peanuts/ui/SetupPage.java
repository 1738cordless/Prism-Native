package dev.peanuts.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.SwitchMotion;
import dev.peanuts.PeanutsPrefs;
import dev.peanuts.folders.FolderKind;
import dev.peanuts.folders.FolderKinds;
import dev.peanuts.folders.FolderList;
import dev.peanuts.setup.SetupSteps;
import dev.peanuts.setup.SetupSteps.Step;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Prism Native Initial Setup (Nintendo Switch Horizon OS inspired):
 * - Clean Switch Basic White / Basic Black / OLED surfaces with Prism Native app emblem
 * - Left Switch step sidebar (on landscape handhelds) showing live completion status across all 5 steps:
 *   1. File Access, 2. Console Keys, 3. System Firmware, 4. Game Folders, 5. Updates & DLC
 * - Right pane with crisp Switch typography, controller-first navigation, Switch sounds, and clear primary/secondary actions
 * - Dedicated Updates & DLC step so users can point Prism Native to their updates & DLC folder during first-run setup
 */
final class SetupPage {
    private SetupPage() {}

    static final int WIDE_DP = 600;

    private static Activity owner;
    private static LinearLayout root;
    private static LinearLayout page;
    private static LinearLayout sidebarBox;
    private static String builtFor;
    private static String shown;
    private static Step shownStep;
    private static Object lastFocus;
    private static Activity focusWatched;
    private static View primary;
    private static View firstChoice;
    private static boolean moved;
    private static boolean drawnWithAccess;
    private static int fitH;
    private static boolean fitWide;
    private static View stageView;
    private static boolean waitTimed;
    private static final android.os.Handler UI = new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean covering;
    private static ScrollView pageScroll;
    private static boolean pageFocusable;
    /** The last prod.keys picked was not taken (LibrarySettings.copyKeys): what the keys step says until another is picked */
    static boolean keysRejected;
    private static final java.util.Map<View, Boolean> HIDDEN = new java.util.WeakHashMap<>();

    /** Whether Home shows the setup: no game folder yet, or the setup not ended, while the app lists no games yet (SetupSteps.needed) */
    static boolean needed(Activity a) {
        boolean done = PeanutsPrefs.setupDone(a);
        if (SetupSteps.needed(PeanutsPrefs.allGameDirs(a).size(), done, listedGames(a))) return true;
        if (!done) PeanutsPrefs.setupDone(a, true);
        return false;
    }

    /** The games in the launcher's own list (added, or built here), read where FrontendFolder reads it; 0 when the list is damaged */
    @SuppressWarnings("deprecation")
    private static int listedGames(Activity a) {
        try { return new org.json.JSONArray(a.getSharedPreferences("games", android.content.Context.MODE_MULTI_PROCESS).getString("list", "[]")).length(); }
        catch (org.json.JSONException e) { return 0; }
    }

    // ---- State ----

    static SetupSteps.State state(Activity a) {
        SetupSteps.State st = new SetupSteps.State();
        st.access = Environment.isExternalStorageManager();
        st.keys = PeanutsPrefs.hasKeys(a) && !keysRejected;
        st.firmware = PeanutsPrefs.hasFonts(a);
        st.gameFolders = PeanutsPrefs.allGameDirs(a).size();
        st.addonFolders = PeanutsPrefs.addonDirs(a).size();
        st.keysLater = PeanutsPrefs.setupMark(a, "keys_later");
        st.firmwareLater = PeanutsPrefs.setupMark(a, "firmware_later");
        st.addonsLater = PeanutsPrefs.setupMark(a, "addons_skipped");
        st.furthest = SetupSteps.further(SetupSteps.of(PeanutsPrefs.setupStep(a)), SetupSteps.of(PeanutsPrefs.setupFurthest(a)));
        return st;
    }

    /** The screen that shows: the one the player was on (kept while the setup is open), else the welcome */
    static Step current(Activity a) {
        Step s = SetupSteps.of(PeanutsPrefs.setupStep(a));
        return s != null ? s : Step.WELCOME;
    }

    /** Another screen: only the step's part of the page changes (Home is not built again, nothing is scanned) */
    private static void go(Activity a, Step s) {
        PeanutsPrefs.setupStep(a, s.key);
        if (SetupSteps.further(s, SetupSteps.of(PeanutsPrefs.setupFurthest(a))) == s) PeanutsPrefs.setupFurthest(a, s.key);
        moved = true;
        OnyxSounds.playClick(a);
        if (root != null && root.getParent() instanceof LinearLayout) fill(a, (LinearLayout) root.getParent());
        else Library.changed(a);
    }

    // ---- Switch Theme Helpers ----

    private static boolean dark(Activity a) { return OnyxTheme.dark(a); }
    private static Typeface font(Activity a) { return OnyxTheme.switchFont(a); }
    private static int bgCol(Activity a) { return OnyxTheme.bg(a); }
    private static int sideBgCol(Activity a) { return OnyxTheme.style(a) == OnyxTheme.Style.OLED ? 0xFF0A0A0A : (dark(a) ? 0xFF323232 : 0xFFF2F2F2); }
    private static int cardBgCol(Activity a) { return OnyxTheme.style(a) == OnyxTheme.Style.OLED ? 0xFF141414 : (dark(a) ? 0xFF383838 : 0xFFFFFFFF); }
    private static int textCol(Activity a) { return dark(a) ? 0xFFF7F7F7 : 0xFF232323; }
    private static int quietCol(Activity a) { return dark(a) ? 0xFFBFBFBF : 0xFF616161; }
    private static int inkCol(Activity a) { return dark(a) ? 0xFF56E2D8 : 0xFF3150F0; }
    private static int ruleCol(Activity a) { return dark(a) ? 0xFF4D4D4D : 0xFFD4D4D4; }
    private static int switchRed() { return 0xFFE60012; }
    private static int okCol(Activity a) { return dark(a) ? 0xFF4CD995 : 0xFF1B8A5A; }
    private static int warnCol(Activity a) { return dark(a) ? 0xFFFF6B6B : 0xFFD93025; }

    private static TextView swText(Activity a, CharSequence s, float sp, int color, boolean bold) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTypeface(font(a), bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private static View rule(Activity a) {
        View v = new View(a);
        v.setBackgroundColor(ruleCol(a));
        return v;
    }

    // ---- The page ----

    static void fill(Activity a, LinearLayout box) {
        if (a != owner) { root = null; waitTimed = false; covering = false; }
        owner = a;
        chrome(box, false);
        holdPageFocus(box);
        watchFocus(a);
        Step s = current(a);
        SetupSteps.State st = state(a);
        android.content.res.Configuration cf = a.getResources().getConfiguration();
        boolean wide = cf.screenWidthDp >= WIDE_DP && cf.screenWidthDp > cf.screenHeightDp;
        String screenNow = cf.screenWidthDp + "x" + cf.screenHeightDp + ":" + OnyxTheme.style(a).name();
        if (root == null || !screenNow.equals(builtFor)) build(a, cf, wide, screenNow);
        boolean back = root.getParent() != box;
        if (back) {
            if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
            box.removeAllViews();
            box.setBackgroundColor(bgCol(a));
            box.addView(root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            fitHeight(box);
        }
        boolean other = s != shownStep;
        if (other) moved = true;
        String sig = signature(a, s, st);
        if (!sig.equals(shown)) {
            Step was = shownStep;
            shown = sig;
            shownStep = s;
            renderSidebar(a, s, st, wide);
            LinearLayout fresh = new LinearLayout(a);
            fresh.setOrientation(LinearLayout.VERTICAL);
            fresh.setPadding(PUi.dp(a, wide ? 28 : 16), PUi.dp(a, wide ? 22 : 14), PUi.dp(a, wide ? 28 : 16), PUi.dp(a, 18));
            primary = null;
            firstChoice = null;
            drawnWithAccess = Environment.isExternalStorageManager();
            screen(a, fresh, s, st, wide);
            BottomScreen.setup(a, explain(a, s, st));
            View lead = firstChoice != null ? firstChoice : primary;
            if (lead != null) lead.setFocusedByDefault(true);
            swap(a, box, fresh, wide, other && was != null ? (s.ordinal() > was.ordinal() ? 1 : -1) : 0);
        } else {
            if (back) BottomScreen.setup(a, explain(a, s, st));
            if (!box.isInTouchMode()) focus(a);
        }
        if (s == Step.DONE && !waitTimed) {
            waitTimed = true;
            UI.postDelayed(() -> { waitTimed = false; if (owner != null && needed(owner) && current(owner) == Step.DONE) lastWait(owner); }, 900L);
        }
        moved = false;
    }

    /** Switch-inspired two-pane setup frame: left Switch brand & step checklist + 1 px divider + right step content. */
    private static void build(Activity a, android.content.res.Configuration cf, boolean wide, String screenNow) {
        if (root != null && root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
        builtFor = screenNow;
        shown = null;
        shownStep = null;
        page = null;
        root = new LinearLayout(a);
        root.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(bgCol(a));
        boolean landscape = cf.screenWidthDp > cf.screenHeightDp;
        if (fitH > 0 && fitWide == landscape) root.setMinimumHeight(fitH);

        sidebarBox = new LinearLayout(a);
        sidebarBox.setOrientation(LinearLayout.VERTICAL);
        sidebarBox.setBackgroundColor(sideBgCol(a));

        if (wide) {
            stageView = sidebarBox;
            int sideW = Math.max(PUi.dp(a, 240), Math.min(PUi.dp(a, 286), Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.30f)));
            root.addView(sidebarBox, new LinearLayout.LayoutParams(sideW, fitH > 0 && fitWide == landscape ? fitH : ViewGroup.LayoutParams.MATCH_PARENT));
            View div = rule(a);
            root.addView(div, new LinearLayout.LayoutParams(PUi.dp(a, 1), ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            stageView = null;
            root.addView(sidebarBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View div = rule(a);
            root.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 1)));
        }
    }

    /** Renders the Prism Native emblem + live 5-step checklist in the left sidebar (or compact top bar on portrait). */
    private static void renderSidebar(Activity a, Step cur, SetupSteps.State st, boolean wide) {
        if (sidebarBox == null) return;
        sidebarBox.removeAllViews();
        int pad = PUi.dp(a, wide ? 20 : 14);
        sidebarBox.setPadding(pad, PUi.dp(a, wide ? 24 : 12), pad, PUi.dp(a, wide ? 20 : 12));

        // Brand row: Prism Native icon + "Prism Native"
        LinearLayout brand = PUi.row(a);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView emblem = new ImageView(a);
        emblem.setImageResource(R.mipmap.ic_launcher);
        emblem.setScaleType(ImageView.ScaleType.CENTER_CROP);
        emblem.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), PUi.dp(a, 8)); }
        });
        emblem.setClipToOutline(true);
        int emSz = PUi.dp(a, wide ? 44 : 34);
        brand.addView(emblem, new LinearLayout.LayoutParams(emSz, emSz));

        LinearLayout nameCol = new LinearLayout(a);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setPadding(PUi.dp(a, 12), 0, 0, 0);
        nameCol.addView(swText(a, "Prism Native", wide ? 17.5f : 16f, textCol(a), true));
        TextView sub = swText(a, "Initial Setup", 11.5f, quietCol(a), false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = PUi.dp(a, 2);
        nameCol.addView(sub, subLp);
        brand.addView(nameCol, PUi.weight());
        sidebarBox.addView(brand);

        if (!wide) {
            // Compact 5-segment progress bar on portrait
            LinearLayout segs = PUi.row(a);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 4));
            sLp.topMargin = PUi.dp(a, 10);
            for (int i = 0; i < SetupSteps.COUNTED.size(); i++) {
                Step k = SetupSteps.COUNTED.get(i);
                View seg = new View(a);
                boolean done = SetupSteps.done(k, st);
                boolean active = k == cur;
                GradientDrawable d = new GradientDrawable();
                d.setCornerRadius(PUi.dp(a, 2));
                d.setColor(done ? okCol(a) : active ? inkCol(a) : ruleCol(a));
                seg.setBackground(d);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (i > 0) lp.setMarginStart(PUi.dp(a, 4));
                segs.addView(seg, lp);
            }
            sidebarBox.addView(segs, sLp);
            return;
        }

        // Landscape Switch sidebar: hairline + 5-step checklist
        View sep = rule(a);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 1));
        sepLp.topMargin = PUi.dp(a, 18);
        sepLp.bottomMargin = PUi.dp(a, 14);
        sidebarBox.addView(sep, sepLp);

        String[] names = { "File Access", "Console Keys", "System Firmware", "Game Folders", "Updates & DLC" };
        for (int i = 0; i < SetupSteps.COUNTED.size(); i++) {
            Step k = SetupSteps.COUNTED.get(i);
            boolean active = k == cur;
            boolean done = SetupSteps.done(k, st);
            boolean skipped = SetupSteps.left(k, st);

            LinearLayout row = PUi.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(PUi.dp(a, 42));
            row.setPadding(PUi.dp(a, 4), PUi.dp(a, 6), PUi.dp(a, 6), PUi.dp(a, 6));

            // Switch left active indicator bar
            View bar = new View(a);
            bar.setBackgroundColor(active ? inkCol(a) : Color.TRANSPARENT);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(PUi.dp(a, 4), PUi.dp(a, 24));
            bLp.setMarginEnd(PUi.dp(a, 12));
            row.addView(bar, bLp);

            // Step number / checkmark pill
            TextView badge = swText(a, done ? "✓" : String.valueOf(i + 1), 12f,
                    done ? Color.WHITE : active ? Color.WHITE : quietCol(a), true);
            badge.setGravity(Gravity.CENTER);
            GradientDrawable pill = new GradientDrawable();
            pill.setShape(GradientDrawable.OVAL);
            pill.setColor(done ? okCol(a) : active ? inkCol(a) : (dark(a) ? 0xFF454545 : 0xFFDFDFDF));
            badge.setBackground(pill);
            int bs = PUi.dp(a, 22);
            LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(bs, bs);
            bgLp.setMarginEnd(PUi.dp(a, 10));
            row.addView(badge, bgLp);

            TextView lbl = swText(a, names[i], 14.5f, active ? inkCol(a) : done ? textCol(a) : quietCol(a), active || done);
            row.addView(lbl, PUi.weight());

            if (skipped) {
                row.addView(swText(a, "Later", 11.5f, quietCol(a), false), PUi.wrap());
            }
            sidebarBox.addView(row);
        }

        // Bottom privacy reassurance in sidebar
        sidebarBox.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView note = swText(a, "All keys, firmware, and folders stay locally on this device.", 11.5f, quietCol(a), false);
        note.setLineSpacing(0f, 1.25f);
        sidebarBox.addView(note);
    }

    /** What a step shows, in one string: the same twice, and the step is not built again */
    private static String signature(Activity a, Step s, SetupSteps.State st) {
        StringBuilder b = new StringBuilder(s.key);
        b.append('|').append(st.keys).append(st.firmware).append(st.keysLater).append(st.firmwareLater).append(st.addonsLater)
                .append(keysRejected).append(Environment.isExternalStorageManager());
        b.append('|').append(LibrarySettings.firmwareState()).append('|').append(PeanutsPrefs.firmwareDir(a));
        for (FolderKind k : new FolderKind[] {FolderKinds.GAMES, FolderKinds.GAMES_GEN2, FolderKinds.ADDONS})
            for (String d : k.list(a)) b.append('|').append(k.key).append(':').append(d).append('=').append(holds(k, d));
        b.append('|').append(gamesFound());
        Library lib = Library.now();
        if (s == Step.DONE) b.append('|').append(lib != null && lib.scanningNow());
        return b.toString();
    }

    private static void swap(Activity a, LinearLayout box, LinearLayout fresh, boolean wide, int dir) {
        LinearLayout.LayoutParams lp;
        if (wide) {
            lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            fresh.setMinimumHeight(fitWide ? fitH : 0);
        } else {
            lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        }
        LinearLayout old = page;
        page = fresh;
        root.addView(fresh, lp);
        if (!box.isInTouchMode()) focus(a);
        if (old != null) { old.animate().cancel(); root.removeView(old); }
        if (dir != 0 && Motion.on() && ValueAnimator.areAnimatorsEnabled()) {
            fresh.setAlpha(0f);
            if (wide) fresh.setTranslationX(PUi.dp(a, 16) * dir); else fresh.setTranslationY(PUi.dp(a, 10));
            fresh.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(200).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        }
    }

    private static void focus(Activity a) {
        View lead = firstChoice != null ? firstChoice : primary;
        View target = !moved && lastFocus != null ? root.findViewWithTag(lastFocus) : null;
        if (target == null || !target.isFocusable() || !target.isEnabled()) target = lead;
        View now = a.getCurrentFocus();
        if (target == null || !moved && now != null && now.isAttachedToWindow() && isIn(now, page)) return;
        target.requestFocus();
    }

    private static void watchFocus(Activity a) {
        if (focusWatched == a) return;
        focusWatched = a;
        a.getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> {
            if (n != null && root != null && n.getTag() != null && isIn(n, root)) lastFocus = n.getTag();
        });
    }

    private static boolean isIn(View v, View group) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == group) return true;
        return false;
    }

    static void leave(LinearLayout box) {
        if (root != null && (root.getParent() == box || root.getParent() == null)) {
            root = null;
            page = null;
            sidebarBox = null;
            stageView = null;
            shown = null;
            shownStep = null;
            lastFocus = null;
            if (owner != null) BottomScreen.setup(owner, null);
        }
        if (box != null) box.setBackground(null);
        if (pageScroll != null) { pageScroll.setFocusable(pageFocusable); pageScroll = null; }
        chrome(box, true);
    }

    private static void holdPageFocus(LinearLayout box) {
        if (pageScroll != null) return;
        for (android.view.ViewParent p = box.getParent(); p != null; p = p.getParent())
            if (p instanceof ScrollView) { pageScroll = (ScrollView) p; pageFocusable = pageScroll.isFocusable(); pageScroll.setFocusable(false); return; }
    }

    static void resumed(Activity a) {
        if (a != owner || root == null || !(root.getParent() instanceof LinearLayout) || !needed(a)) return;
        chrome((LinearLayout) root.getParent(), false);
        if (Environment.isExternalStorageManager() != drawnWithAccess) Library.changed(a);
    }

    private static void chrome(LinearLayout box, boolean show) {
        if (!(box.getParent() instanceof ViewGroup)) return;
        ViewGroup p = (ViewGroup) box.getParent();
        int at = p.indexOfChild(box);
        for (int i = 0; i < at; i++) {
            View v = p.getChildAt(i);
            if (!show) {
                if (v.getVisibility() == View.VISIBLE) { HIDDEN.put(v, Boolean.TRUE); v.setVisibility(View.GONE); }
            } else if (HIDDEN.remove(v) != null) {
                boolean access = i == 1;
                v.setVisibility(access && Environment.isExternalStorageManager() ? View.GONE : View.VISIBLE);
            }
        }
    }

    private static void fitHeight(LinearLayout box) {
        root.post(() -> {
            ScrollView sv = null;
            for (android.view.ViewParent p = box.getParent(); p != null && sv == null; p = p.getParent()) if (p instanceof ScrollView) sv = (ScrollView) p;
            if (sv == null || root == null || !root.isAttachedToWindow()) return;
            int[] at = new int[2], top = new int[2];
            root.getLocationInWindow(at);
            sv.getLocationInWindow(top);
            View content = sv.getChildAt(0);
            int below = sv.getPaddingBottom() + (content != null ? content.getPaddingBottom() : 0);
            int h = sv.getHeight() - (at[1] - top[1] + sv.getScrollY()) - Math.max(below, PUi.dp(sv.getContext(), 8));
            if (h <= 0) return;
            fitH = h;
            fitWide = sv.getResources().getConfiguration().screenWidthDp > sv.getResources().getConfiguration().screenHeightDp;
            if (root.getMinimumHeight() != h) root.setMinimumHeight(h);
            View st = stageView;
            if (st != null && st.getParent() == root && st.getLayoutParams().height != h) { st.getLayoutParams().height = h; st.requestLayout(); }
            if (st != null && page != null && page.getMinimumHeight() != h) page.setMinimumHeight(h);
        });
    }

    // ---- A screen ----

    private static void screen(Activity a, LinearLayout page, Step s, SetupSteps.State st, boolean wide) {
        List<View> buttons = new ArrayList<>();
        if (s == Step.WELCOME && wide) page.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 0.5f));

        String over = s == Step.WELCOME ? "INITIAL SETUP" : s == Step.DONE ? "ALL SET" : place(s).toUpperCase(Locale.ROOT);
        LinearLayout head = PUi.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (s != Step.WELCOME && s != Step.DONE) {
            View back = PUi.back(a, Haptics.on(Haptics.Word.TICK, v -> {
                OnyxSounds.playBack(a);
                go(a, SetupSteps.previous(s));
            }));
            back.setTag("back");
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(PUi.dp(a, 38), PUi.dp(a, 38));
            bl.setMarginEnd(PUi.dp(a, 10));
            head.addView(back, bl);
        }
        TextView overTv = swText(a, over, 12.5f, s == Step.WELCOME ? switchRed() : inkCol(a), true);
        overTv.setLetterSpacing(0.08f);
        head.addView(overTv);
        page.addView(head);

        TextView q = swText(a, question(a, s), s == Step.WELCOME ? 28f : 24f, textCol(a), true);
        q.setAccessibilityHeading(true);
        PUi.add(page, q, 6);

        TextView desc = swText(a, line(a, s, st), 14.5f, quietCol(a), false);
        desc.setLineSpacing(0f, 1.3f);
        PUi.add(page, desc, 8);

        View div = rule(a);
        PUi.add(page, div, 14, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 1)));

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        PUi.add(page, body, 16, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        switch (s) {
            case WELCOME: welcome(a, body, buttons); break;
            case ACCESS: access(a, body, st, buttons); break;
            case KEYS: keys(a, body, st, buttons); break;
            case FIRMWARE: firmware(a, body, st, buttons, wide); break;
            case GAMES: games(a, body, st, buttons); break;
            case ADDONS: addons(a, body, st, buttons); break;
            default: done(a, body, st, buttons);
        }

        page.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));

        // Bottom action bar
        LinearLayout row = new LinearLayout(a);
        boolean welcomeWide = s == Step.WELCOME && wide;
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        row.setGravity(welcomeWide ? Gravity.START | Gravity.CENTER_VERTICAL : wide ? Gravity.END | Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
        if (!wide) java.util.Collections.reverse(buttons);
        for (View b : buttons) {
            LinearLayout.LayoutParams lp = wide ? PUi.wrap() : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (row.getChildCount() > 0) { if (wide) lp.setMarginStart(PUi.dp(a, 12)); else lp.topMargin = PUi.dp(a, 8); }
            row.addView(b, lp);
        }
        PUi.add(page, row, 14, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (s == Step.WELCOME && wide) page.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 0.5f));
    }

    private static String question(Activity a, Step s) {
        switch (s) {
            case WELCOME: return "Welcome to Prism Native";
            case ACCESS: return "Allow File Access";
            case KEYS: return "Add Your Console Keys";
            case FIRMWARE: return "Add System Firmware";
            case GAMES: return "Where Are Your Games?";
            case ADDONS: return "Updates & DLC Folder";
            default: {
                int n = gamesFound();
                Library lib = Library.now();
                return n > 0 ? count(n, "game") + " found" : lib != null && lib.scanningNow() ? "Scanning your library…" : "Prism Native is ready";
            }
        }
    }

    private static String line(Activity a, Step s, SetupSteps.State st) {
        switch (s) {
            case WELCOME: return "Your legally dumped console games running natively on Android. Let's configure your storage, keys, firmware, Gen 1 & Gen 2 game folders, and updates in five quick steps.";
            case ACCESS: return "Prism Native reads your games, updates, and firmware from internal storage or your microSD card. Android asks for this permission once.";
            case KEYS: return "Select the prod.keys dumped from your own console to read NSP and XCI files. Your keys never leave this device.";
            case FIRMWARE: return "Provides system fonts for games and Mii assets. Match the firmware version to your keys.";
            case GAMES: return "Add your Gen 1 and Gen 2 game folders separately so each library stays organized. Gen 2 is optional if you only play original-generation titles.";
            case ADDONS: return "If you store game updates or DLC in a separate folder, add it here so Prism Native matches them automatically. If they're in your games folder, you can skip this step.";
            default:
                return "Configured " + count(st.gameFolders, "game folder")
                        + (st.addonFolders > 0 ? " and " + count(st.addonFolders, "updates & DLC folder") : "")
                        + ". You can change any of these later in System Settings.";
        }
    }

    private static void welcome(Activity a, LinearLayout body, List<View> buttons) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PUi.round(cardBgCol(a), PUi.dp(a, 6), ruleCol(a), PUi.dp(a, 1)));
        card.setPadding(PUi.dp(a, 16), PUi.dp(a, 14), PUi.dp(a, 16), PUi.dp(a, 14));
        String[][] rows = {
                {"1. File Access", "Read your library on internal storage or SD card"},
                {"2. Console Keys & Firmware", "Open NSP/XCI files and load system fonts"},
                {"3. Gen 1, Gen 2 & Updates", "Point Prism Native to separate Gen 1, Gen 2, and add-on folders"}
        };
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) {
                View sep = rule(a);
                PUi.add(card, sep, 10, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 1)));
            }
            LinearLayout r = new LinearLayout(a);
            r.setOrientation(LinearLayout.VERTICAL);
            r.addView(swText(a, rows[i][0], 14f, textCol(a), true));
            TextView sub = swText(a, rows[i][1], 12.5f, quietCol(a), false);
            PUi.add(r, sub, 3);
            PUi.add(card, r, i == 0 ? 0 : 10);
        }
        body.addView(card);
        buttons.add(primary = main(a, "Get Started", null, v -> go(a, SetupSteps.next(Step.WELCOME))));
    }

    private static void access(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons) {
        if (st.access) {
            body.addView(chip(a, "check", "File access allowed", null, Chip.DONE, null), PUi.wrap());
            buttons.add(primary = next(a, Step.ACCESS));
            return;
        }
        body.addView(swText(a, "Android will open its permission page for Prism Native. Turn on All files access, then press Back to continue.", 13.5f, quietCol(a), false));
        buttons.add(primary = main(a, "Allow File Access", "lock", v -> LibrarySettings.openAccessSettings(a)));
    }

    private static void keys(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons) {
        if (keysRejected) {
            body.addView(chip(a, "warning", "Not a valid prod.keys file. Nothing was changed.", null, Chip.WARN, null), PUi.wrap());
            buttons.add(quiet(a, "Skip for Now", v -> later(a, "keys_later", Step.KEYS)));
            buttons.add(primary = main(a, "Choose Another File", "key", v -> LibrarySettings.pickFile(a, LibrarySettings.REQ_KEYS, "Pick your prod.keys")));
        } else if (st.keys) {
            body.addView(chip(a, "check", "prod.keys added", null, Chip.DONE, null), PUi.wrap());
            buttons.add(quiet(a, "Choose Another", v -> LibrarySettings.pickFile(a, LibrarySettings.REQ_KEYS, "Pick your prod.keys")));
            buttons.add(primary = next(a, Step.KEYS));
        } else {
            buttons.add(quiet(a, "Skip for Now", v -> later(a, "keys_later", Step.KEYS)));
            buttons.add(primary = main(a, "Choose prod.keys", "key", v -> LibrarySettings.pickFile(a, LibrarySettings.REQ_KEYS, "Pick your prod.keys")));
        }
    }

    private static void firmware(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons, boolean wide) {
        String state = LibrarySettings.firmwareState();
        String fw = PeanutsPrefs.firmwareDir(a);
        String name = fw == null ? "Firmware" : new File(fw).getName();
        boolean reading = state != null && (state.startsWith("Reading") || state.startsWith("Copying"));
        if (reading) {
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PUi.round(cardBgCol(a), PUi.dp(a, 6), ruleCol(a), PUi.dp(a, 1)));
            card.setPadding(PUi.dp(a, 16), PUi.dp(a, 14), PUi.dp(a, 16), PUi.dp(a, 16));
            LinearLayout head = PUi.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(icon(a, "driver", 22));
            TextView t = swText(a, "Reading " + name + "…", 15.5f, textCol(a), true);
            LinearLayout.LayoutParams tl = PUi.weight();
            tl.setMarginStart(PUi.dp(a, 10));
            head.addView(t, tl);
            card.addView(head);
            PUi.add(card, Strip.of(a, ruleCol(a), true), 12, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            body.addView(card);
            buttons.add(primary = quiet(a, "Skip for Now", v -> later(a, "firmware_later", Step.FIRMWARE)));
            return;
        }
        if (st.firmware) {
            body.addView(chip(a, "check", "System firmware added", null, Chip.DONE, null), PUi.wrap());
            buttons.add(quiet(a, "Choose Another", v -> LibrarySettings.pickFirmwareSource(a)));
            buttons.add(primary = next(a, Step.FIRMWARE));
            return;
        }
        if (state != null && state.startsWith("Firmware not added: add your prod.keys")) {
            body.addView(chip(a, "warning", "Add your keys first: firmware is read with prod.keys", null, Chip.WARN, null), PUi.wrap());
            buttons.add(quiet(a, "Skip for Now", v -> later(a, "firmware_later", Step.FIRMWARE)));
            buttons.add(primary = main(a, "Go to Keys", "key", v -> go(a, Step.KEYS)));
            return;
        }
        if (state != null && state.startsWith("Waiting for file access")) {
            View access = chip(a, "lock", "Allow file access to read firmware", null, Chip.WARN, v -> LibrarySettings.openAccessSettings(a));
            body.addView(access, PUi.wrap());
            firstChoice = access;
        } else if (state != null && state.startsWith("Firmware not added")) {
            body.addView(chip(a, "warning", "Could not read firmware. Pick firmware matching your keys.", null, Chip.WARN, null), PUi.wrap());
        }
        LinearLayout tiles = new LinearLayout(a);
        tiles.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        View folder = choice(a, "folder", "Firmware Folder", "Unpacked NCA files", v -> LibrarySettings.pickFolder(a, LibrarySettings.REQ_FIRMWARE, "Pick your firmware folder"));
        View zip = choice(a, "pack-in", "Firmware .zip", "Select the firmware archive", v -> LibrarySettings.pickFile(a, LibrarySettings.REQ_FIRMWARE_ZIP, "Pick your firmware zip", "application/zip"));
        LinearLayout.LayoutParams f = wide ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams z = wide ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (wide) z.setMarginStart(PUi.dp(a, 12)); else z.topMargin = PUi.dp(a, 10);
        tiles.addView(folder, f);
        tiles.addView(zip, z);
        PUi.add(body, tiles, body.getChildCount() > 0 ? 12 : 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (firstChoice == null) firstChoice = folder;
        buttons.add(primary = quiet(a, "Skip for Now", v -> later(a, "firmware_later", Step.FIRMWARE)));
    }

    private static void games(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons) {
        if (!Environment.isExternalStorageManager()) {
            Flow accessFlow = new Flow(a);
            View access = chip(a, "lock", "Allow file access first", null, Chip.WARN, v -> LibrarySettings.openAccessSettings(a));
            accessFlow.addView(access);
            firstChoice = access;
            body.addView(accessFlow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // ---- Section 1: Gen 1 Games (Original Console, 01... titles) ----
        List<String> gen1Dirs = FolderKinds.GAMES.list(a);
        LinearLayout gen1Head = new LinearLayout(a);
        gen1Head.setOrientation(LinearLayout.VERTICAL);
        gen1Head.addView(swText(a, "Gen 1 Games", 14.5f, textCol(a), true));
        TextView gen1Sub = swText(a, "Original console backups · 01… titles (NSP, NSZ, XCI, .nup, dumps)", 12f, quietCol(a), false);
        PUi.add(gen1Head, gen1Sub, 2);
        PUi.add(body, gen1Head, body.getChildCount() > 0 ? 14 : 0);

        Flow gen1Chips = new Flow(a);
        for (String d : gen1Dirs) {
            String held = holds(FolderKinds.GAMES, d);
            View c = chip(a, FolderKinds.GAMES.icon, shortPath(d), held, Chip.NORMAL, v -> LibraryFolders.folderSheet(a, FolderKinds.GAMES, d));
            c.setTag("folder:" + d);
            c.setContentDescription(FolderKinds.GAMES.title + ", " + d + (held != null ? ", " + held : ""));
            gen1Chips.addView(c);
        }
        View addGen1 = chip(a, "add", gen1Dirs.isEmpty() ? "Add Gen 1 Games Folder" : "Add Another Gen 1 Folder", null, Chip.ADD, v -> LibraryFolders.pick(a, FolderKinds.GAMES, false));
        addGen1.setTag("add:games");
        gen1Chips.addView(addGen1);
        if (firstChoice == null) firstChoice = addGen1;
        if (Environment.isExternalStorageManager()) {   // #1384: Android's picker refuses the storage's top and Download, so these go in by path
            File root = Environment.getExternalStorageDirectory(), download = new File(root, Environment.DIRECTORY_DOWNLOADS), games = new File(root, "Games");
            if (download.isDirectory() && FolderList.holding(gen1Dirs, download.getPath()) == null)
                gen1Chips.addView(chip(a, "folder", "Use Download", null, Chip.ADD, v -> LibraryFolders.picked(a, FolderKinds.GAMES, download.getPath(), null)));
            if (FolderList.holding(gen1Dirs, games.getPath()) == null)
                gen1Chips.addView(chip(a, "add", games.isDirectory() ? "Use the Games folder" : "Make a Games folder", null, Chip.ADD, v -> {
                    if (games.isDirectory() || games.mkdirs()) LibraryFolders.picked(a, FolderKinds.GAMES, games.getPath(), null);
                    else LibrarySettings.error(a, "The Games folder could not be made. Add a folder instead.");
                }));
        }
        PUi.add(body, gen1Chips, 8, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- Section 2: Gen 2 Games (Next-Gen Console, 04... titles, optional) ----
        List<String> gen2Dirs = FolderKinds.GAMES_GEN2.list(a);
        LinearLayout gen2Head = new LinearLayout(a);
        gen2Head.setOrientation(LinearLayout.VERTICAL);
        gen2Head.addView(swText(a, "Gen 2 Games (Optional)", 14.5f, textCol(a), true));
        TextView gen2Sub = swText(a, "Next-gen console backups · 04… titles (dumps, .nup, NSP, XCI)", 12f, quietCol(a), false);
        PUi.add(gen2Head, gen2Sub, 2);
        PUi.add(body, gen2Head, 16);

        Flow gen2Chips = new Flow(a);
        for (String d : gen2Dirs) {
            String held = holds(FolderKinds.GAMES_GEN2, d);
            View c = chip(a, FolderKinds.GAMES_GEN2.icon, shortPath(d), held, Chip.NORMAL, v -> LibraryFolders.folderSheet(a, FolderKinds.GAMES_GEN2, d));
            c.setTag("folder_gen2:" + d);
            c.setContentDescription(FolderKinds.GAMES_GEN2.title + ", " + d + (held != null ? ", " + held : ""));
            gen2Chips.addView(c);
        }
        View addGen2 = chip(a, "add", gen2Dirs.isEmpty() ? "Add Gen 2 Games Folder" : "Add Another Gen 2 Folder", null, Chip.ADD, v -> LibraryFolders.pick(a, FolderKinds.GAMES_GEN2, false));
        addGen2.setTag("add:games_gen2");
        gen2Chips.addView(addGen2);
        PUi.add(body, gen2Chips, 8, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button next = (Button) next(a, Step.GAMES);
        if (!SetupSteps.canGoOn(Step.GAMES, st)) { next.setEnabled(false); next.setAlpha(0.45f); }
        else primary = next;
        buttons.add(next);
    }

    /** Dedicated Updates & DLC step so users can add their updates/DLC folder directly during initial setup. */
    private static void addons(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons) {
        Flow chips = new Flow(a);
        for (String d : FolderKinds.ADDONS.list(a)) {
            String held = holds(FolderKinds.ADDONS, d);
            View c = chip(a, FolderKinds.ADDONS.icon, shortPath(d), held, Chip.NORMAL, v -> LibraryFolders.folderSheet(a, FolderKinds.ADDONS, d));
            c.setTag("addon:" + d);
            c.setContentDescription(FolderKinds.ADDONS.title + ", " + d + (held != null ? ", " + held : ""));
            chips.addView(c);
        }
        View add = chip(a, "update", st.addonFolders == 0 ? "Add Updates & DLC Folder" : "Add Another Updates & DLC Folder",
                null, Chip.ADD, v -> LibraryFolders.pick(a, FolderKinds.ADDONS, false));
        add.setTag("add:addons");
        chips.addView(add);
        if (st.addonFolders == 0) firstChoice = add;
        body.addView(chips, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (st.addonFolders == 0) {
            buttons.add(primary = quiet(a, "Skip (Same Folder)", v -> later(a, "addons_skipped", Step.ADDONS)));
        } else {
            buttons.add(primary = main(a, "Finish Setup", "check", v -> go(a, SetupSteps.next(Step.ADDONS))));
        }
    }

    private static void done(Activity a, LinearLayout body, SetupSteps.State st, List<View> buttons) {
        Flow chips = new Flow(a);
        if (!st.keys) chips.addView(chip(a, "key", "Keys skipped: add before your first build", null, Chip.WARN, null));
        if (!st.firmware) chips.addView(chip(a, "driver", "Firmware skipped: add before your first build", null, Chip.WARN, null));
        if (chips.getChildCount() > 0) body.addView(chips, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static final long COVER_MIN_MS = 1200, COVER_MAX_MS = 10000, COVER_POLL_MS = 200;

    /** Clean Prism Native finish splash while the first library scan completes. */
    private static void lastWait(Activity a) {
        if (covering || a.isFinishing() || a.isDestroyed() || !SetupSteps.canFinish(state(a))) return;
        covering = true;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        FrameLayout cover = new FrameLayout(a);
        cover.setBackgroundColor(bgCol(a));
        cover.setClickable(true);
        cover.setFocusable(true);
        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView icon = new ImageView(a);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), PUi.dp(a, 16)); }
        });
        icon.setClipToOutline(true);
        int sz = PUi.dp(a, 96);
        mid.addView(icon, new LinearLayout.LayoutParams(sz, sz));

        TextView t = swText(a, "Setting up Prism Native…", 19f, textCol(a), true);
        LinearLayout.LayoutParams tLp = PUi.wrap();
        tLp.topMargin = PUi.dp(a, 16);
        mid.addView(t, tLp);

        ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(inkCol(a)));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(PUi.dp(a, 180), PUi.dp(a, 8));
        pbLp.topMargin = PUi.dp(a, 12);
        mid.addView(pb, pbLp);

        cover.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        cover.setAlpha(0f);
        decor.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cover.requestFocus();
        cover.animate().alpha(1f).setDuration(160).start();
        long start = android.os.SystemClock.uptimeMillis();
        cover.postDelayed(new Runnable() {
            @Override public void run() {
                long gone = android.os.SystemClock.uptimeMillis() - start;
                Library lib = Library.now();
                boolean reading = lib != null && lib.scanningNow();
                if (gone < COVER_MIN_MS || reading && gone < COVER_MAX_MS) { cover.postDelayed(this, COVER_POLL_MS); return; }
                finish(a);
                cover.animate().alpha(0f).setDuration(240).withEndAction(() -> { decor.removeView(cover); covering = false; }).start();
            }
        }, COVER_POLL_MS);
    }

    private static void finish(Activity a) {
        if (!SetupSteps.canFinish(state(a))) return;
        PeanutsPrefs.setupDone(a, true);
        PeanutsPrefs.setupClear(a);
        keysRejected = false;
        waitTimed = false;
        Library.changed(owner != null ? owner : a);
    }

    private static void later(Activity a, String mark, Step s) {
        PeanutsPrefs.setupMark(a, mark, true);
        go(a, SetupSteps.next(s));
    }

    // ---- B ----

    static boolean onBack(Activity a) {
        if (a != owner || root == null || !root.isAttachedToWindow() || !root.isShown()) return false;
        Step s = current(a);
        if (s != Step.WELCOME && s != Step.DONE) {
            OnyxSounds.playBack(a);
            go(a, SetupSteps.previous(s));
        } else {
            Haptics.play(a.getWindow().getDecorView(), Haptics.Word.EDGE);
        }
        return true;
    }

    // ---- The second screen ----

    private static BottomScreen.Explain explain(Activity a, Step s, SetupSteps.State st) {
        BottomScreen.Explain e = new BottomScreen.Explain();
        e.key = "setup:" + s.key;
        e.icon = s.icon;
        e.rows = new ArrayList<>();
        e.keys = new ArrayList<>();
        switch (s) {
            case WELCOME:
                e.title = "Prism Native"; e.place = "Initial Setup";
                e.text = "Five short steps. Everything can be changed later in System Settings.";
                e.rows.add(new CharSequence[] {"File Access", "Step 1"});
                e.rows.add(new CharSequence[] {"Console Keys", "Step 2"});
                e.rows.add(new CharSequence[] {"System Firmware", "Step 3"});
                e.rows.add(new CharSequence[] {"Game Folders", "Step 4"});
                e.rows.add(new CharSequence[] {"Updates & DLC", "Step 5"});
                e.keys.add(new String[] {"A", "Get Started"});
                break;
            case ACCESS:
                e.title = "File Access"; e.place = place(s);
                e.text = "Allows Prism Native to read your games, updates, and firmware from internal storage or SD card.";
                e.rows.add(new CharSequence[] {"Status", st.access ? "Allowed" : "Not allowed yet"});
                break;
            case KEYS:
                e.title = "Console Keys"; e.place = place(s);
                e.text = "Reads NSP and XCI files locally on your device.";
                e.rows.add(new CharSequence[] {"Status", st.keys ? "Added" : "Not added yet"});
                break;
            case FIRMWARE:
                e.title = "System Firmware"; e.place = place(s);
                e.text = "Provides Switch system fonts and Mii assets.";
                e.rows.add(new CharSequence[] {"Status", st.firmware ? "Added" : "Not added yet"});
                break;
            case GAMES:
                e.title = "Game Folders"; e.place = place(s);
                e.text = "Add your Gen 1 (01…) and optional Gen 2 (04…) game folders separately.";
                e.rows.add(new CharSequence[] {"Gen 1 folders", String.valueOf(FolderKinds.GAMES.list(a).size())});
                e.rows.add(new CharSequence[] {"Gen 2 folders", String.valueOf(FolderKinds.GAMES_GEN2.list(a).size())});
                e.rows.add(new CharSequence[] {"Games found", String.valueOf(gamesFound())});
                break;
            case ADDONS:
                e.title = "Updates & DLC"; e.place = place(s);
                e.text = "Optional: add a separate folder holding your game updates and DLC.";
                e.rows.add(new CharSequence[] {"Updates & DLC folders", String.valueOf(st.addonFolders)});
                break;
            default:
                e.title = "All Set"; e.place = "Initial Setup";
                e.text = "Prism Native is ready.";
                e.rows.add(new CharSequence[] {"Game folders", String.valueOf(st.gameFolders)});
                e.rows.add(new CharSequence[] {"Updates & DLC folders", String.valueOf(st.addonFolders)});
                e.rows.add(new CharSequence[] {"Games", String.valueOf(gamesFound())});
        }
        if (s != Step.WELCOME && s != Step.DONE) { e.keys.add(new String[] {"A", "Select"}); e.keys.add(new String[] {"B", "Back"}); }
        return e;
    }

    // ---- Pieces ----

    private static String place(Step s) { return String.format(Locale.ROOT, "Step %d of %d", SetupSteps.number(s), SetupSteps.COUNTED.size()); }

    private enum Chip { NORMAL, ADD, DONE, WARN }

    private static View chip(Activity a, String icon, CharSequence text, CharSequence count, Chip kind, View.OnClickListener l) {
        LinearLayout c = PUi.row(a);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setMinimumHeight(PUi.dp(a, 42));
        c.setPadding(PUi.dp(a, 14), PUi.dp(a, 8), PUi.dp(a, 16), PUi.dp(a, 8));
        int fill, ink, stroke;
        switch (kind) {
            case ADD: fill = cardBgCol(a); ink = inkCol(a); stroke = inkCol(a); break;
            case DONE: fill = okCol(a); ink = Color.WHITE; stroke = 0; break;
            case WARN: fill = dark(a) ? 0xFF452426 : 0xFFFCE8E6; ink = warnCol(a); stroke = warnCol(a); break;
            default: fill = cardBgCol(a); ink = textCol(a); stroke = ruleCol(a);
        }
        GradientDrawable bg = PUi.round(fill, PUi.dp(a, 6), stroke, stroke == 0 ? 0 : PUi.dp(a, 1));
        c.setBackground(l == null ? bg : PUi.ripple(a, bg));
        ImageView ic = new ImageView(a);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Drawable d = Icons.get(a, icon, Icons.Ink.NORMAL);
        if (d != null) { d = d.mutate(); d.setTint(ink); }
        ic.setImageDrawable(d);
        c.addView(ic, new LinearLayout.LayoutParams(PUi.dp(a, 18), PUi.dp(a, 18)));
        TextView t = swText(a, text, 14f, ink, kind != Chip.NORMAL);
        LinearLayout.LayoutParams tl = PUi.wrap();
        tl.setMarginStart(PUi.dp(a, 8));
        c.addView(t, tl);
        if (count != null) {
            TextView n = swText(a, count, 13f, quietCol(a), false);
            LinearLayout.LayoutParams nl = PUi.wrap();
            nl.setMarginStart(PUi.dp(a, 8));
            c.addView(n, nl);
        }
        if (l != null) {
            c.setFocusable(true);
            c.setClickable(true);
            c.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> { OnyxSounds.playClick(a); l.onClick(v); }));
        }
        return c;
    }

    private static View choice(Activity a, String icon, String title, String line, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(PUi.dp(a, 16), PUi.dp(a, 16), PUi.dp(a, 16), PUi.dp(a, 16));
        c.setBackground(PUi.ripple(a, PUi.round(cardBgCol(a), PUi.dp(a, 6), ruleCol(a), PUi.dp(a, 1))));
        ImageView ic = new ImageView(a);
        Drawable d = Icons.get(a, icon, Icons.Ink.NORMAL);
        if (d != null) { d = d.mutate(); d.setTint(inkCol(a)); }
        ic.setImageDrawable(d);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        c.addView(ic, new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 28)));
        PUi.add(c, swText(a, title, 15.5f, textCol(a), true), 10);
        PUi.add(c, swText(a, line, 12.5f, quietCol(a), false), 4);
        c.setFocusable(true);
        c.setClickable(true);
        c.setContentDescription(title + ", " + line);
        c.setOnClickListener(Haptics.on(Haptics.Word.TICK, v -> { OnyxSounds.playClick(a); l.onClick(v); }));
        c.setTag("choice:" + title);
        return c;
    }

    private static ImageView icon(Activity a, String name, int dp) {
        ImageView v = new ImageView(a);
        Drawable d = Icons.get(a, name, Icons.Ink.NORMAL);
        if (d != null) { d = d.mutate(); d.setTint(inkCol(a)); }
        v.setImageDrawable(d);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(PUi.dp(a, dp), PUi.dp(a, dp)));
        return v;
    }

    private static View main(Activity a, String text, String icon, View.OnClickListener l) {
        Button b = PUi.button(a, text, PUi.Kind.PRIMARY, Haptics.on(Haptics.Word.TICK, l));
        b.setTypeface(font(a), Typeface.BOLD);
        Drawable d = icon == null ? null : Icons.get(a, icon, Icons.Ink.ON_BANANA);
        if (d != null) { b.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null); b.setCompoundDrawablePadding(PUi.dp(a, 8)); }
        b.setTag("main:" + text);
        return b;
    }

    private static View quiet(Activity a, String text, View.OnClickListener l) {
        Button b = PUi.button(a, text, PUi.Kind.QUIET, Haptics.on(Haptics.Word.TICK, l));
        b.setTypeface(font(a), Typeface.NORMAL);
        b.setTag("quiet:" + text);
        return b;
    }

    private static View next(Activity a, Step s) {
        Button b = PUi.button(a, "Continue", PUi.Kind.PRIMARY, Haptics.on(Haptics.Word.TICK, v -> {
            if (!SetupSteps.canGoOn(s, state(a))) { Haptics.play(v, Haptics.Word.REJECT); return; }
            go(a, SetupSteps.next(s));
        }));
        b.setTypeface(font(a), Typeface.BOLD);
        b.setTag("next");
        return b;
    }

    static String shortPath(String path) {
        String p = FolderList.clean(path);
        if (p == null) return "";
        if (p.startsWith("/storage/emulated/0")) return "Phone" + p.substring("/storage/emulated/0".length());
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/storage/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}(.*)").matcher(p);
        if (m.matches()) return "SD card" + m.group(1);
        return p;
    }

    private static int gamesFound() {
        List<LibraryScanner.Title> t = Library.titlesNow();
        return t == null ? 0 : t.size();
    }

    private static String holds(FolderKind k, String path) {
        List<LibraryScanner.Title> titles = Library.titlesNow();
        if (titles == null || !Library.scannedOnce()) return null;
        List<String> one = java.util.Collections.singletonList(path);
        int games = 0, updates = 0, dlc = 0;
        for (LibraryScanner.Title t : titles) {
            if (t.base != null && FolderList.holding(one, t.base.file.getPath()) != null) games++;
            for (LibraryScanner.Source s : t.updates) if (FolderList.holding(one, s.file.getPath()) != null) updates++;
            for (LibraryScanner.Source s : t.dlcs) if (FolderList.holding(one, s.file.getPath()) != null) dlc++;
        }
        if (k == FolderKinds.ADDONS) {
            if (updates == 0 && dlc == 0) return null;
            return updates == 0 ? dlc + " DLC" : dlc == 0 ? count(updates, "update") : count(updates, "update") + ", " + dlc + " DLC";
        }
        return String.valueOf(games);
    }

    private static String count(int n, String what) { return String.format(Locale.ROOT, "%d %s%s", n, what, n == 1 ? "" : "s"); }

    private static final class Flow extends ViewGroup {
        private final int gap;
        Flow(android.content.Context c) { super(c); gap = PUi.dp(c, 8); }

        @Override protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws), x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + v.getMeasuredWidth() > max) { x = 0; y += line + gap; line = 0; }
                x += v.getMeasuredWidth() + gap;
                line = Math.max(line, v.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + line);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int max = r - l, x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                if (x > 0 && x + v.getMeasuredWidth() > max) { x = 0; y += line + gap; line = 0; }
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + gap;
                line = Math.max(line, v.getMeasuredHeight());
            }
        }
    }
}

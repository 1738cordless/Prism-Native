package dev.peanuts.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;

/** The Switch Home presentation of the real Settings rows. Owns no preferences or actions. */
final class QlaunchSettings {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    // These rows have a short current value, not an explanation, warning or status badge.
    private static final Set<String> INLINE = Set.of("GPU driver", "Frame rate cap", "Upscaler", "FSR sharpness",
            "CRT filter", "Dynamic resolution", "Accent color", "Color mode", "Background pattern", "Cover style",
            "Focus indicator", "Grid density", "UI sound volume", "SteamGridDB API key");

    private final Activity a;
    private final boolean dark;
    private final int bg, sideBg, text, quiet, ink, bar, frame, frameBright, fill, rule, hairline;
    private final float scale;
    private final java.util.List<RowSurface> surfaces = new java.util.ArrayList<>();
    private View mountedTop, mountedSide, mountedDivider, mountedOptions;
    private boolean exiting;

    QlaunchSettings(Activity a) {
        this.a = a;
        dark = OnyxTheme.dark(a);
        bg = OnyxTheme.bg(a);
        sideBg = OnyxTheme.style(a) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        text = dark ? 0xFFF7F7F7 : 0xFF232323;
        quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        // Exact Nintendo Switch System Settings colors: Switch Blue (#3150F0) in Basic White for both
        // selected category text AND left vertical bar; crisp cyan-aqua in Basic Black.
        ink = dark ? 0xFF56E2D8 : 0xFF3150F0;
        bar = ink;
        frame = dark ? 0xFF13B9CC : 0xFF13B9CC;
        frameBright = dark ? 0xFF5AFEDC : 0xFF5AFEDC;
        fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        android.content.res.Configuration config = a.getResources().getConfiguration();
        scale = Math.max(.78f, Math.min(1.25f, Math.min(config.screenWidthDp / 960f, config.screenHeightDp / 540f)));
    }

    void stopAnimations() {
        for (RowSurface s : surfaces) s.stopPulse();
    }

    /** 1:1 Switch Horizon OS exit cross-fade (fades header/sidebar/options while bottom footer stays stationary). */
    boolean animateExit(Runnable finish) {
        if (exiting) return true;
        if (mountedOptions == null || !mountedOptions.isAttachedToWindow()) return false;
        exiting = true;
        stopAnimations();
        android.view.animation.Interpolator ease = dev.onyx.ui.SwitchMotion.SWITCH_EASE;
        View[] parts = { mountedTop, mountedSide, mountedDivider, mountedOptions };
        for (View p : parts) {
            if (p == null) continue;
            p.animate().cancel();
            if (p == mountedOptions) {
                p.animate().alpha(0f).setDuration(115).setInterpolator(ease).withEndAction(() -> {
                    QlaunchHome.requestEntranceFade("settings");
                    finish.run();
                }).start();
            } else {
                p.animate().alpha(0f).setDuration(115).setInterpolator(ease).start();
            }
        }
        return true;
    }

    int px(float units) { return PUi.dp(a, units * scale); }

    private static int optionsStart(int width) { return Math.round(width * .367f); }
    private static int optionsEnd(int width) { return Math.round(width * .929f); }

    int paneDp(int widthDp) { return optionsEnd(widthDp) - optionsStart(widthDp); }

    private TextView label(CharSequence name, float size, int color) {
        TextView t = new TextView(a);
        t.setText(name);
        face(t, size, color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void face(TextView t, float size, int color) {
        t.setTypeface(OnyxTheme.switchFont(a));
        t.setTextSize(size * scale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
    }

    LinearLayout list() {
        LinearLayout out = new LinearLayout(a);
        out.setOrientation(LinearLayout.VERTICAL);
        return out;
    }

    View groupHeading(String name) {
        TextView t = label(name, 15, quiet);
        t.setAccessibilityHeading(true);
        t.setPadding(px(11), px(3), px(11), px(6));
        return t;
    }

    View line(boolean strong) {
        View v = new View(a);
        v.setBackgroundColor(strong ? rule : hairline);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
    }

    TextView category(String label) {
        TextView t = label(label, 18, text);
        t.setMinHeight(px(53));
        t.setMaxLines(2);
        t.setPadding(px(19), px(4), px(6), px(4));
        t.setFocusable(true);
        t.setClickable(true);
        ownFocus(t);
        RowSurface surf = new RowSurface(false, true);
        surfaces.add(surf);
        t.setBackground(surf);
        return t;
    }

    void select(View entry, boolean selected) {
        entry.setSelected(selected);
        entry.setFocusedByDefault(selected);
        ((TextView) entry).setTextColor(selected ? ink : text);
    }

    /** Retain the original view hierarchy, switch, listeners and live text references. */
    /** Restyle a container of indented sub-setting rows (such as Smooth Experience's parts) to match Switch Horizon OS. */
    void subSettings(View v) {
        if (!(v instanceof LinearLayout)) return;
        LinearLayout box = (LinearLayout) v;
        if (box.getOrientation() != LinearLayout.VERTICAL) return;
        box.setBackground(null);
        for (int i = 0; i < box.getChildCount(); i++) {
            View ch = box.getChildAt(i);
            String t = SettingsPage.title(ch);
            if (t != null) setting(ch, t);
        }
    }

    void setting(View view, String name) {
        if (!(view instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) view;
        if (row.getChildCount() < 2 || !(row.getChildAt(1) instanceof LinearLayout)) return;
        View lead = row.getChildAt(0);
        if (lead instanceof TextView) {
            ((TextView) lead).setText(null);   // PagePlace identifies the row by its title rather than the decorative tile's emoji
            lead.setVisibility(View.GONE);
        } else if (lead != null && lead.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            // Keep live controller preview (PadView on the Controllers row) visible with clean Switch spacing
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) lead.getLayoutParams();
            lp.setMarginEnd(px(14));
            lead.setLayoutParams(lp);
        }
        ownFocus(row);
        RowSurface rowSurf = new RowSurface(true, false);
        surfaces.add(rowSurf);
        row.setBackground(rowSurf);
        row.setMinimumHeight(px(66));
        row.setPadding(px(18), px(15), px(18), px(15));
        if (row.hasOnClickListeners()) row.setFocusable(true);
        LinearLayout column = (LinearLayout) row.getChildAt(1);
        if (column.getChildCount() == 0 || !(column.getChildAt(0) instanceof TextView)) return;
        column.setPadding(0, 0, 0, 0);
        TextView title = (TextView) column.getChildAt(0);
        face(title, 17, text);
        title.setSingleLine(false);
        title.setMaxLines(3);
        TextView value = column.getChildCount() > 1 && column.getChildAt(1) instanceof TextView
                ? (TextView) column.getChildAt(1) : null;
        if (value == null) return;
        CharSequence valText = value.getText();
        boolean shortVal = valText == null || valText.length() <= 28;
        boolean inline = INLINE.contains(name) && shortVal && paneDp(a.getResources().getConfiguration().screenWidthDp) >= 360;
        if (inline && column.getChildCount() > 2) {
            // Preserve any extra grey note child cleanly BELOW a horizontal [Title | Blue Value] top line
            List<View> extras = new ArrayList<>();
            for (int k = 2; k < column.getChildCount(); k++) extras.add(column.getChildAt(k));
            column.removeAllViews();
            column.setOrientation(LinearLayout.VERTICAL);
            LinearLayout topLine = new LinearLayout(a);
            topLine.setOrientation(LinearLayout.HORIZONTAL);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            topLine.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));
            face(value, 15.5f, ink);
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            value.setMaxLines(2);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vp.setMarginStart(px(18));
            topLine.addView(value, vp);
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
            face(value, 13.5f, quiet);
            value.setLineSpacing(0f, 1.28f);
            value.setMaxLines(8);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(MATCH, WRAP);
            vp.topMargin = px(6);
            value.setLayoutParams(vp);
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
            face(value, 15.5f, ink);
            value.setLineSpacing(0f, 1.22f);
            value.setMaxLines(2);
            column.setOrientation(LinearLayout.HORIZONTAL);
            column.setGravity(Gravity.CENTER_VERTICAL);
            title.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1));
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vp.setMarginStart(px(20));
            value.setLayoutParams(vp);
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            value.setMaxWidth(PUi.dp(a, paneDp(a.getResources().getConfiguration().screenWidthDp) * .44f));
        }
        for (int i = 2; i < row.getChildCount(); i++) {
            View trailing = row.getChildAt(i);
            if (trailing instanceof Switch) {
                Switch sw = (Switch) trailing;
                int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
                sw.setThumbTintList(new ColorStateList(states, new int[] {quiet, ink, dark ? 0xFFE0E0E0 : Color.WHITE}));
                sw.setTrackTintList(new ColorStateList(states, new int[] {hairline, bar, dark ? 0xFF777777 : 0xFFACACAC}));
                ownFocus(sw);
                // Overlay has a separate click action (configures its items); its switch must also remain reachable.
                if (name.equals("Overlay")) sw.setBackground(new RowSurface(false, false));
                else sw.setFocusable(false);
            } else if (trailing instanceof ImageView && trailing.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO) {
                trailing.setVisibility(View.GONE);   // original decorative chevron
            }
        }
    }

    TextView search(Runnable click) {
        TextView t = label("Search", 15, text);
        t.setContentDescription("Search settings");
        t.setPadding(px(9), 0, px(9), 0);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setOnClickListener(v -> click.run());
        ownFocus(t);
        t.setBackground(new RowSurface(false, false));
        return t;
    }

    /** Keep the right ScrollView where MainActivity and PagePlace look for it. Pin chrome as siblings. */
    void mount(LinearLayout content, ScrollView side, View search, Runnable back, Runnable ok, Runnable enterOptions) {
        ScrollView options = (ScrollView) content.getParent();
        FrameLayout host = (FrameLayout) options.getParent();
        View scrim = host.getChildAt(host.indexOfChild(options) + 1);
        if (scrim != null) scrim.setVisibility(View.GONE);
        options.setBackgroundColor(bg);
        options.setClipToPadding(true);
        options.setFocusable(false);
        options.setOverScrollMode(View.OVER_SCROLL_NEVER);
        side.setClipToPadding(true);
        side.setFocusable(false);
        side.setVerticalScrollBarEnabled(false);
        side.setOverScrollMode(View.OVER_SCROLL_NEVER);
        side.setBackgroundColor(sideBg);
        dev.onyx.ui.SwitchScrollFocus.attach(side, px(44));
        dev.onyx.ui.SwitchScrollFocus.attach(options, px(48));
        installSplitPaneFocus(side, options, content, search, enterOptions);

        LinearLayout top = list();
        top.setBackgroundColor(bg);
        LinearLayout titleRow = PUi.row(a);
        titleRow.setPadding(px(27), 0, px(18), 0);
        ImageView gear = new ImageView(a);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setColorFilter(text);
        gear.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        titleRow.addView(gear, new LinearLayout.LayoutParams(px(34), px(34)));
        TextView title = label("System Settings", 24, text);
        title.setAccessibilityHeading(true);
        title.setPadding(px(12), 0, px(8), 0);
        titleRow.addView(title, PUi.weight());
        titleRow.addView(search, new LinearLayout.LayoutParams(WRAP, px(42)));
        top.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(65)));
        top.addView(line(true));

        LinearLayout footer = list();
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));
        LinearLayout hints = PUi.row(a);
        hints.setPadding(px(27), 0, px(22), 0);
        ImageView pad = new ImageView(a);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(34), px(34)));
        hints.addView(PUi.spacer(a));
        hints.addView(prompt("B", "Back", back));
        hints.addView(prompt("A", "OK", ok));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(53)));

        FrameLayout.LayoutParams left = new FrameLayout.LayoutParams(0, MATCH, Gravity.TOP | Gravity.LEFT);
        host.addView(side, left);
        View sideDivider = new View(a);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);
        FrameLayout.LayoutParams divLp = new FrameLayout.LayoutParams(1, MATCH, Gravity.TOP | Gravity.LEFT);
        host.addView(sideDivider, divLp);
        host.addView(top, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        host.addView(footer, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));
        mountedTop = top;
        mountedSide = side;
        mountedDivider = sideDivider;
        mountedOptions = options;
        exiting = false;
        android.view.animation.Interpolator ease = dev.onyx.ui.SwitchMotion.SWITCH_EASE;
        for (View p : new View[] { top, side, sideDivider, options }) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setDuration(110).setInterpolator(ease).start();
        }
        options.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int width = Math.max(1, a.getResources().getDisplayMetrics().widthPixels - safe.left - safe.right);
            int edge = Math.round(width * .024f);
            top.setPadding(safe.left + edge, safe.top, safe.right + edge, 0);
            footer.setPadding(safe.left + edge, 0, safe.right + edge, safe.bottom);
            left.leftMargin = safe.left;
            left.width = Math.round(width * .322f);
            left.topMargin = safe.top + px(65) + 1;
            left.bottomMargin = safe.bottom + px(53) + 1;
            side.setLayoutParams(left);
            side.setPadding(Math.round(width * .058f), 0, Math.round(width * .024f), 0);
            divLp.leftMargin = safe.left + left.width;
            divLp.topMargin = left.topMargin;
            divLp.bottomMargin = left.bottomMargin;
            sideDivider.setLayoutParams(divLp);
            options.setPadding(safe.left + optionsStart(width), left.topMargin, safe.right + width - optionsEnd(width), left.bottomMargin);
            return in;
        });
        host.requestApplyInsets();
    }

    /**
     * Locks D-pad / analog stick focus inside each split pane so pressing Up/Down in the right
     * options pane or on the Search header button never leaks sideways into the left category rail.
     */
    private void installSplitPaneFocus(ScrollView side, ScrollView options, LinearLayout content, View search, Runnable enterOptions) {
        Runnable focusActiveSide = () -> {
            View target = findSelectedOrFirst(side);
            if (target != null) {
                dev.onyx.ui.OnyxSounds.playNav(a);
                target.requestFocus();
            }
        };
        Runnable focusFirstOption = () -> {
            if (enterOptions != null) {
                dev.onyx.ui.OnyxSounds.playNav(a);
                enterOptions.run();
                return;
            }
            View target = findFirstFocusable(options);
            if (target != null) {
                dev.onyx.ui.OnyxSounds.playNav(a);
                target.requestFocus();
            }
        };
        if (search != null) {
            search.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                    View target = findFirstFocusable(options);
                    if (target != null) { dev.onyx.ui.OnyxSounds.playNav(a); target.requestFocus(); }
                    else focusActiveSide.run();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                    focusActiveSide.run();
                    return true;
                }
                return code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
            });
        }
        View.OnKeyListener sideNav = (v, code, ev) -> {
            if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                focusFirstOption.run();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return true;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                int dir = code == android.view.KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN;
                View next = android.view.FocusFinder.getInstance().findNextFocus(side, v, dir);
                if (next != null && next != v) next.requestFocus();
                return true;
            }
            return false;
        };
        View.OnKeyListener rightNav = (v, code, ev) -> {
            if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(options, v, View.FOCUS_UP);
                if (next != null && next != v) next.requestFocus();
                else if (search != null && search.isShown()) { dev.onyx.ui.OnyxSounds.playNav(a); search.requestFocus(); }
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(options, v, View.FOCUS_DOWN);
                if (next != null && next != v) next.requestFocus();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(options, v, View.FOCUS_RIGHT);
                if (next != null && next != v) next.requestFocus();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(options, v, View.FOCUS_LEFT);
                if (next != null && next != v) next.requestFocus();
                else focusActiveSide.run();
                return true;
            }
            return false;
        };
        attachKeyNav(side, sideNav);
        attachKeyNav(content, rightNav);
        content.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { attachKeyNav(child, rightNav); }
            @Override public void onChildViewRemoved(View parent, View child) {}
        });
    }

    private static void attachKeyNav(View v, View.OnKeyListener l) {
        if (v == null) return;
        if (v.isFocusable()) v.setOnKeyListener(l);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) attachKeyNav(g.getChildAt(i), l);
        }
    }

    private static View findFirstFocusable(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable() && v.isEnabled() && !(v instanceof ScrollView)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findFirstFocusable(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static View findSelectedOrFirst(View v) {
        View sel = findSelected(v);
        return sel != null ? sel : findFirstFocusable(v);
    }

    private static View findSelected(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable() && v.isSelected()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findSelected(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(a);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        dev.onyx.ui.QlaunchHome.SwitchButtonGlyphView badge =
                new dev.onyx.ui.QlaunchHome.SwitchButtonGlyphView(a, key, text, bg);
        touch.addView(badge, new LinearLayout.LayoutParams(px(21), px(21)));
        TextView hint = label(word, 17, text);
        hint.setPadding(px(8), 0, px(4), 0);
        touch.addView(hint, PUi.wrap());
        touch.setContentDescription(word);
        touch.setOnClickListener(v -> action.run());
        touch.setFocusable(false);   // these mirror the hardware buttons, not D-pad stops
        touch.setFocusableInTouchMode(false);
        return touch;
    }

    private android.animation.ValueAnimator sharedPulseAnim;
    private float sharedPulsePhase;
    private RowSurface activePulseSurface;

    private void ensureSharedPulse() {
        if (sharedPulseAnim != null && sharedPulseAnim.isRunning()) return;
        sharedPulseAnim = android.animation.ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
        sharedPulseAnim.setDuration(1000);
        sharedPulseAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        sharedPulseAnim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        sharedPulseAnim.addUpdateListener(an -> {
            float p = (float) an.getAnimatedValue();
            sharedPulsePhase = 0.5f - 0.5f * (float) Math.cos(p);
            RowSurface cur = activePulseSurface;
            if (cur != null && cur.focused) cur.invalidateSelf();
        });
        sharedPulseAnim.start();
    }

    /** Square Switch cursor backed by one shared breathing-cyan clock (zero per-row ValueAnimator churn or ghosting). */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, category;
        boolean focused, selected;

        RowSurface(boolean divide, boolean category) { this.divide = divide; this.category = category; }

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
            for (int state : states) {
                f |= state == android.R.attr.state_focused;
                s |= state == android.R.attr.state_selected;
                pressed |= state == android.R.attr.state_pressed;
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
                int left = r.left + px(9), inset = Math.min(px(9), r.height() / 4);
                c.drawRect(left, r.top + inset, left + Math.max(2, px(3.2f)), r.bottom - inset, paint);
            }
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

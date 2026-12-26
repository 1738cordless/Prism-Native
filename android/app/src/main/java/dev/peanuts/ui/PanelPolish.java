package dev.peanuts.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/**
 * 1:1 Nintendo Switch Horizon OS styling for every control inside the in-game Quick Menu tabs
 * (Performance, Display, Controls, Menu settings): segmented choices, radio lists, Switch toggles,
 * sliders, section headings, notes, and rounded action buttons.
 *
 * Reads Switch Home's theme preferences directly (Basic Black #2D2D2D, Basic White #EBEBEB, OLED,
 * and active accent) with zero external imports so standalone JVM/javac checks stay green.
 */
public final class PanelPolish {
    private PanelPolish() {}

    private static final String DONE = "pn_polish";
    private static final java.util.Set<View> INSET = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final int ACCENT = 0xFF15C8D4;   // Switch aqua-cyan fallback
    private static final java.util.regex.Pattern VALUED = java.util.regex.Pattern.compile("^(\\D+?)\\s+(\\d.*)$");
    private static Typeface switchFont;

    /** Dynamic Switch Home palette resolved from onyx_ui_prefs (no external imports!). */
    private static final class Palette {
        final boolean dark;
        final int accent, head, track, pillActive, pillActiveText, text, quiet, disabled, btnFill, btnRim, hairline, toggleOff, thumbOff;

        @SuppressWarnings("deprecation")
        Palette(Context c) {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences("onyx_ui_prefs", Context.MODE_MULTI_PROCESS);
            String mode = p.getString("mode", "light");
            if ("dark".equals(mode)) dark = true;
            else if ("light".equals(mode)) dark = false;
            else dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

            String accKey = p.getString("accent", "cyan");
            accent = resolveAccent(accKey, dark);
            head = "cyan".equals(accKey) ? (dark ? 0xFF56E2D8 : 0xFF3150F0) : accent;
            track = dark ? 0xFF232428 : 0xFFDFDFDF;
            pillActive = "cyan".equals(accKey) ? (dark ? 0xFF13B9CC : 0xFF3150F0) : accent;
            pillActiveText = luminance(pillActive) > 175 ? 0xFF14181D : 0xFFFFFFFF;
            text = dark ? 0xFFF7F7F7 : 0xFF232323;
            quiet = dark ? 0xFFBFBFBF : 0xFF616161;
            disabled = dark ? 0x66B0B3B8 : 0x66616161;
            btnFill = dark ? 0xFF3B3C40 : 0xFFFFFFFF;
            btnRim = dark ? 0xFF535353 : 0xFFD0D0D0;
            hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
            toggleOff = dark ? 0xFF52545B : 0xFFB8BDC7;
            thumbOff = 0xFFFFFFFF;
        }

        private static int resolveAccent(String key, boolean dark) {
            if ("mono".equals(key)) return dark ? 0xFFFFFFFF : 0xFF181B22;
            if ("coral".equals(key)) return dark ? 0xFFFF5A5F : 0xFFD92D3A;
            if ("cobalt".equals(key)) return dark ? 0xFF38A1FF : 0xFF1D4ED8;
            if ("emerald".equals(key)) return dark ? 0xFF2EE59D : 0xFF047857;
            if ("violet".equals(key)) return dark ? 0xFFA78BFA : 0xFF6D28D9;
            if ("amber".equals(key)) return dark ? 0xFFFBBF24 : 0xFFB45309;
            return dark ? 0xFF15C8D4 : 0xFF3150F0;
        }

        private static double luminance(int col) {
            return 0.299 * ((col >> 16) & 0xFF) + 0.587 * ((col >> 8) & 0xFF) + 0.114 * (col & 0xFF);
        }
    }

    private static Typeface font(Context c) {
        if (switchFont != null) return switchFont;
        try {
            switchFont = Typeface.createFromAsset(c.getAssets(), "fonts/switch_ui.ttf");
        } catch (RuntimeException e) {
            switchFont = Typeface.SANS_SERIF;
        }
        return switchFont;
    }

    public static void apply(View root) {
        if (root == null) return;
        float dp = root.getResources().getDisplayMetrics().density, sp = root.getResources().getDisplayMetrics().scaledDensity;
        Palette pal = new Palette(root.getContext());
        Typeface tf = font(root.getContext());
        walk(root, dp, sp, pal, tf);
    }

    private static void walk(View v, float dp, float sp, Palette pal, Typeface tf) {
        if (v.isFocusable()) v.setDefaultFocusHighlightEnabled(false);
        if ((v instanceof CompoundButton || v instanceof android.widget.SeekBar) && v.getBackground() instanceof android.graphics.drawable.RippleDrawable) {
            v.setBackground(null);
        }
        if (DONE.equals(v.getTag())) return;
        if (v instanceof RadioGroup) {
            for (int i = 0; i < ((RadioGroup) v).getChildCount(); i++) ((RadioGroup) v).getChildAt(i).setDefaultFocusHighlightEnabled(false);
            if (!segmented((RadioGroup) v, dp, pal, tf)) radios((RadioGroup) v, dp, pal, tf);
        }
        else if (v instanceof android.widget.CheckBox) switchLook((android.widget.CheckBox) v, dp, pal, tf);
        else if (v instanceof android.widget.SeekBar) slider((android.widget.SeekBar) v, pal);
        else if (v instanceof Button) button((Button) v, dp, pal, tf);
        else if (v instanceof TextView && !(v instanceof CompoundButton)) text((TextView) v, dp, sp, pal, tf);
        if (v.isFocusable() && !(v instanceof android.widget.SeekBar) && !(v.getParent() instanceof RadioGroup) && v.getPaddingLeft() < Math.round(6 * dp)) inset(v, dp);
        if (v instanceof ViewGroup && !(v instanceof RadioGroup)) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), dp, sp, pal, tf);
            for (int i = 0; i + 1 < g.getChildCount(); i++) valued(g, i, dp, pal, tf);
        }
    }

    /** Short choice (up to 4, labels up to 12 characters): crisp 1:1 Nintendo Switch architectural segmented bar. */
    private static boolean segmented(RadioGroup g, float dp, Palette pal, Typeface tf) {
        int n = g.getChildCount();
        if (n < 1 || n > 4) return false;
        for (int i = 0; i < n; i++) {
            View c = g.getChildAt(i);
            if (!(c instanceof RadioButton) || String.valueOf(((RadioButton) c).getText()).length() > 12) return false;
        }
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setTag(DONE);
        int pad = Math.round(2 * dp);
        g.setPadding(pad, pad, pad, pad);
        g.setBackground(pill(pal.track, pal.hairline, dp, 2));
        for (int i = 0; i < n; i++) {
            RadioButton b = (RadioButton) g.getChildAt(i);
            b.setButtonDrawable(null);
            b.setGravity(Gravity.CENTER);
            b.setMaxLines(1);   // not setSingleLine: its horizontal scrolling moves the foreground focus frame out of sight
            b.setMinHeight(Math.round(36 * dp));
            b.setPadding(Math.round(8 * dp), 0, Math.round(8 * dp), 0);
            b.setTypeface(Typeface.create(tf, Typeface.BOLD));
            b.setTextColor(new ColorStateList(
                    new int[][] {{android.R.attr.state_checked}, {-android.R.attr.state_enabled}, {}},
                    new int[] {pal.pillActiveText, pal.disabled, pal.text}));
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[] {android.R.attr.state_checked}, pill(pal.pillActive, 0, dp, 1.5f));
            bg.addState(new int[] {}, pill(Color.TRANSPARENT, 0, dp, 1.5f));
            b.setBackground(bg);
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, 0, 0, 0);
            b.setLayoutParams(lp);
        }
        return true;
    }

    /** Focus entering a horizontal track of choices lands on the checked choice first. */
    public static View chosen(View old, View now) {
        if (!(now instanceof RadioButton) || !(now.getParent() instanceof RadioGroup)) return null;
        if (old != null) for (android.view.ViewParent o = old.getParent(); o != null; o = o.getParent()) if (o == now.getParent()) return null;
        View c = landing(now);
        return c == now ? null : c;
    }

    /** Where the focus lands for v: the chosen one of a track of choices when v is another of its choices, else v itself */
    public static View landing(View v) {
        if (!(v instanceof RadioButton) || ((RadioButton) v).isChecked() || !(v.getParent() instanceof RadioGroup)) return v;
        RadioGroup g = (RadioGroup) v.getParent();
        if (!DONE.equals(g.getTag()) || g.getOrientation() != LinearLayout.HORIZONTAL) return v;
        View c = g.findViewById(g.getCheckedRadioButtonId());
        return c != null && c.getParent() == g && c.isEnabled() && c.isFocusable() ? c : v;
    }

    /** Longer vertical choice lists (Frame rate cap, Upscaler, Resolution): crisp Switch radio mark + themed ink. */
    private static void radios(RadioGroup g, float dp, Palette pal, Typeface tf) {
        if (DONE.equals(g.getTag())) return;
        g.setTag(DONE);
        int in = Math.round(10 * dp);
        ViewGroup p = g.getParent() instanceof ViewGroup ? (ViewGroup) g.getParent() : null;
        boolean room = p != null && p.getPaddingLeft() >= in && p.getPaddingRight() >= in && g.getOrientation() == LinearLayout.VERTICAL
                && g.getLayoutParams() instanceof LinearLayout.LayoutParams;
        if (room) {
            p.setClipToPadding(false);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) g.getLayoutParams();
            lp.leftMargin -= in;
            lp.rightMargin -= in;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            g.setLayoutParams(lp);
        }
        ColorStateList labelColors = new ColorStateList(
                new int[][] {{android.R.attr.state_checked, android.R.attr.state_enabled}, {-android.R.attr.state_enabled}, {}},
                new int[] {pal.head, pal.disabled, pal.text});
        for (int i = 0; i < g.getChildCount(); i++) {
            if (!(g.getChildAt(i) instanceof RadioButton)) continue;
            RadioButton b = (RadioButton) g.getChildAt(i);
            b.setButtonTintList(null);
            b.setTextColor(labelColors);
            b.setTypeface(tf);
            if (b.getBackground() instanceof android.graphics.drawable.RippleDrawable) b.setBackground(null);
            b.setButtonDrawable(radioMark(dp, room ? in : 0));
            b.setButtonDrawable(radioMarkThemed(dp, room ? in : 0, pal));
            b.setMinHeight(Math.round(42 * dp));
            if (i + 1 < g.getChildCount()) b.setBackground(bottomHairline(pal.hairline, room ? in : 0));
            if (room) {
                b.setPadding(b.getPaddingLeft(), b.getPaddingTop(), b.getPaddingRight() + in, b.getPaddingBottom());
                ViewGroup.LayoutParams blp = b.getLayoutParams();
                if (blp != null) { blp.width = ViewGroup.LayoutParams.MATCH_PARENT; b.setLayoutParams(blp); }
            }
        }
    }

    private static android.graphics.drawable.Drawable bottomHairline(int color, int insetX) {
        return new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint p = new android.graphics.Paint();
            { p.setColor(color); }
            @Override public void draw(android.graphics.Canvas c) {
                android.graphics.Rect r = getBounds();
                if (!r.isEmpty()) c.drawRect(r.left + insetX, r.bottom - 1, r.right - insetX, r.bottom, p);
            }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { p.setColorFilter(cf); }
            @SuppressWarnings("deprecation")
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    private static android.graphics.drawable.Drawable radioMark(float dp, int left) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_checked, android.R.attr.state_enabled}, ring(dp, ACCENT, true));
        s.addState(new int[] {android.R.attr.state_checked}, ring(dp, 0x669AA0A6, true));
        s.addState(new int[] {-android.R.attr.state_enabled}, ring(dp, 0x669AA0A6, false));
        s.addState(new int[] {}, ring(dp, 0xFF9AA0A6, false));
        return new android.graphics.drawable.InsetDrawable(s, left + Math.round(3 * dp), 0, Math.round(12 * dp), 0);
    }

    private static android.graphics.drawable.Drawable radioMarkThemed(float dp, int left, Palette pal) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_checked, android.R.attr.state_enabled}, ring(dp, pal.head, true));
        s.addState(new int[] {android.R.attr.state_checked}, ring(dp, pal.disabled, true));
        s.addState(new int[] {-android.R.attr.state_enabled}, ring(dp, pal.disabled, false));
        s.addState(new int[] {}, ring(dp, pal.quiet, false));
        return new android.graphics.drawable.InsetDrawable(s, left + Math.round(3 * dp), 0, Math.round(12 * dp), 0);
    }

    private static android.graphics.drawable.Drawable ring(float dp, int color, boolean dot) {
        int size = Math.round(18 * dp);
        GradientDrawable r = new GradientDrawable();
        r.setShape(GradientDrawable.OVAL);
        r.setStroke(Math.round(2 * dp), color);
        r.setSize(size, size);
        if (!dot) return r;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {r, d});
        int i = Math.round(5 * dp);
        l.setLayerInset(1, i, i, i, i);
        return l;
    }

    /** CheckBox styled as a 1:1 Nintendo Switch pill toggle row with themed label ink. */
    private static void switchLook(android.widget.CheckBox b, float dp, Palette pal, Typeface tf) {
        if (DONE.equals(b.getTag())) return;
        b.setTag(DONE);
        b.setButtonDrawable(null);
        b.setTypeface(tf);
        b.setTextColor(new ColorStateList(new int[][] {{-android.R.attr.state_enabled}, {}}, new int[] {pal.disabled, pal.text}));
        StateListDrawable sw = new StateListDrawable();
        sw.addState(new int[] {android.R.attr.state_checked}, toggle(dp, true, pal));
        sw.addState(new int[] {}, toggle(dp, false, pal));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, sw, null);
        b.setCompoundDrawablePadding(Math.round(12 * dp));
        b.setMinHeight(Math.round(44 * dp));
        if (b.getLayoutParams() instanceof LinearLayout.LayoutParams) b.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
        b.setPaddingRelative(0, b.getPaddingTop(), 0, b.getPaddingBottom());
        inset(b, dp);
    }

    /** Keeps the breathing Switch focus border cleanly clear of the row's leading letter. */
    private static void inset(View v, float dp) {
        int in = Math.round(10 * dp);
        if (INSET.contains(v) || !(v.getParent() instanceof ViewGroup) || !(v.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        ViewGroup p = (ViewGroup) v.getParent();
        if (p.getPaddingLeft() < in || p.getPaddingRight() < in) return;
        INSET.add(v);
        p.setClipToPadding(false);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.leftMargin -= in;
        lp.rightMargin -= in;
        v.setLayoutParams(lp);
        v.setPadding(v.getPaddingLeft() + in, v.getPaddingTop(), v.getPaddingRight() + in, v.getPaddingBottom());
    }

    private static android.graphics.drawable.Drawable toggle(float dp, boolean on, Palette pal) {
        int trackCol = on ? pal.head : pal.toggleOff;
        GradientDrawable track = pill(trackCol, 0, dp, 11);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(pal.thumbOff);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {track, thumb});
        int w = Math.round(42 * dp), h = Math.round(24 * dp);
        l.setLayerSize(0, Math.round(40 * dp), Math.round(22 * dp));
        l.setLayerGravity(0, Gravity.CENTER);
        l.setLayerSize(1, Math.round(18 * dp), Math.round(18 * dp));
        l.setLayerGravity(1, Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
        int thumbInset = Math.round(3 * dp);
        l.setLayerInset(1, on ? 0 : thumbInset, 0, on ? thumbInset : 0, 0);
        l.setBounds(0, 0, w, h);
        return new android.graphics.drawable.InsetDrawable(l, 0) { @Override public int getIntrinsicWidth() { return w; } @Override public int getIntrinsicHeight() { return h; } };
    }

    /** Slider themed with Switch Blue/Cyan active progress and thumb. */
    private static void slider(android.widget.SeekBar s, Palette pal) {
        if (DONE.equals(s.getTag())) return;
        s.setTag(DONE);
        s.setProgressTintList(ColorStateList.valueOf(pal.head));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(pal.toggleOff));
        s.setThumbTintList(ColorStateList.valueOf(pal.head));
    }

    private static GradientDrawable pill(int fill, int stroke, float dp, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius * dp);
        if (stroke != 0) d.setStroke(Math.round(dp), stroke);
        return d;
    }

    private static void text(TextView t, float dp, float sp, Palette pal, Typeface tf) {
        if (t.isFocusable() || t.isClickable() || inWeightedRow(t)) return;
        Typeface curTf = t.getTypeface();
        boolean bold = curTf != null && curTf.isBold();
        float size = t.getTextSize();
        if (bold && t.getPaddingLeft() == 0 && t.getPaddingTop() >= Math.round(12 * dp) && size >= 13 * sp) {
            float scale = size / (15 * sp);
            t.setTag(DONE);
            t.setTypeface(Typeface.create(tf, Typeface.BOLD));
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * sp * scale);
            t.setAllCaps(false);
            t.setLetterSpacing(0.01f);
            t.setTextColor(pal.head);
            t.setPadding(0, Math.round(16 * dp), 0, Math.round(6 * dp));
            GradientDrawable bar = new GradientDrawable();
            bar.setColor(pal.head);
            bar.setSize(Math.max(2, Math.round(3 * dp)), Math.round(14 * dp));
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(bar, null, null, null);
            t.setCompoundDrawablePadding(Math.round(8 * dp));
            t.setGravity(Gravity.CENTER_VERTICAL);
        } else if (!bold && t.getCurrentTextColor() == Color.LTGRAY && size <= 13 * sp) {
            float scale = size / (12 * sp);
            t.setTag(DONE);
            t.setTypeface(tf);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f * sp * scale);
            t.setTextColor(pal.quiet);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(t.getPaddingLeft(), Math.round(4 * dp), t.getPaddingRight(), Math.round(4 * dp));
        } else {
            t.setTypeface(bold ? Typeface.create(tf, Typeface.BOLD) : tf);
            if (t.getCurrentTextColor() == Color.LTGRAY || t.getCurrentTextColor() == 0xFF8A8A8A) {
                t.setTextColor(pal.quiet);
            } else {
                t.setTextColor(pal.text);
            }
        }
    }

    /** Splits a slider's label ("Size 100 %") into left name and right Switch-accented value. */
    private static void valued(ViewGroup g, int i, float dp, Palette pal, Typeface tf) {
        View v = g.getChildAt(i), next = g.getChildAt(i + 1);
        if (!(next instanceof android.widget.SeekBar) || !(v instanceof TextView) || v instanceof CompoundButton || v instanceof Button || v.getVisibility() != View.VISIBLE) return;
        TextView label = (TextView) v;
        java.util.regex.Matcher m = VALUED.matcher(String.valueOf(label.getText()));
        if (!m.matches() || !(g instanceof LinearLayout) || ((LinearLayout) g).getOrientation() != LinearLayout.VERTICAL) return;
        LinearLayout row = new LinearLayout(g.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Math.round(8 * dp), 0, Math.round(2 * dp));
        TextView name = new TextView(g.getContext()), value = new TextView(g.getContext());
        name.setTextSize(TypedValue.COMPLEX_UNIT_PX, label.getTextSize());
        name.setTextColor(pal.text);
        name.setTypeface(tf);
        name.setSingleLine(true);
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, label.getTextSize());
        value.setTextColor(pal.head);
        value.setTypeface(Typeface.create(tf, Typeface.BOLD));
        value.setSingleLine(true);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(value, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Runnable split = () -> {
            java.util.regex.Matcher x = VALUED.matcher(String.valueOf(label.getText()));
            if (x.matches()) { name.setText(x.group(1)); value.setText(x.group(2)); } else { name.setText(label.getText()); value.setText(""); }
        };
        split.run();
        label.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) { split.run(); }
        });
        label.setVisibility(View.GONE);
        g.addView(row, i);
    }

    private static boolean inWeightedRow(View v) {
        if (!(v.getParent() instanceof LinearLayout)) return false;
        LinearLayout row = (LinearLayout) v.getParent();
        int n = row.getChildCount();
        if (n == 0) return false;
        for (int i = 0; i < n; i++) {
            View c = row.getChildAt(i);
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            if (!(lp instanceof LinearLayout.LayoutParams) || ((LinearLayout.LayoutParams) lp).weight <= 0) return false;
        }
        return true;
    }

    private static void button(Button b, float dp, Palette pal, Typeface tf) {
        if (!b.isAllCaps()) {
            b.setTypeface(tf);
            return;
        }
        b.setTag(DONE);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setBackground(pill(pal.btnFill, pal.btnRim, dp, 2));
        b.setTextColor(pal.text);
        b.setTypeface(Typeface.create(tf, Typeface.BOLD));
        b.setMinHeight(Math.round(40 * dp));
        b.setMinimumHeight(Math.round(40 * dp));
        b.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
    }
}

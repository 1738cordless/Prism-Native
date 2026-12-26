package dev.peanuts.ingame;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;

/**
 * 1:1 Nintendo Switch Horizon OS in-game menus visual design system.
 * Synchronizes dynamically with Switch Home (Basic Black #2D2D2D, Basic White #EBEBEB, OLED Pure,
 * Switch UI typography, breathing aqua-cyan selection cursor, and non-focusable Pro Controller footers).
 */
public final class Look {
    private Look() {}

    // Legacy static fallbacks kept for any caller without a Context (dark Basic Black defaults)
    public static final int SHEET = 0xFF2D2D2D, ROW = 0xFF3A3A3A, CHIP = 0xFF424242, TEXT = 0xFFFFFFFF, QUIET = 0xFFB8BCC4, YELLOW = 0xFF15C8D4, ON_YELLOW = 0xFF0A1418;
    public static final int RAIL = 0xFF242424, RAIL_EDGE = 0xFF4C4C4C, PEANUT = 0xFF383C42, TAN = 0xFF56E2D8, BAD = 0xFFFF5A66, SCRIM = 0x80000000, HAIRLINE = 0xFF4C4C4C;

    // ---- Dynamic 1:1 Switch Home Palette ----

    public static boolean dark(Context c) { return OnyxTheme.dark(c); }
    public static boolean oled(Context c) { return OnyxTheme.style(c) == OnyxTheme.Style.OLED; }
    public static Typeface font(Context c) { return OnyxTheme.switchFont(c); }

    public static int sheet(Context c) {
        boolean d = dark(c);
        return oled(c) ? (d ? 0xFF000000 : 0xFFFFFFFF) : (d ? 0xFF2D2D2D : 0xFFEBEBEB);
    }

    public static int rail(Context c) {
        boolean d = dark(c);
        return oled(c) ? (d ? 0xFF0A0C10 : 0xFFF4F5F7) : (d ? 0xFF262626 : 0xFFE2E2E2);
    }

    public static int railEdge(Context c) {
        return dark(c) ? 0xFF535353 : 0xFFD0D0D0;
    }

    public static int rowFill(Context c) {
        boolean d = dark(c);
        return oled(c) ? (d ? 0xFF14161C : 0xFFF2F3F5) : (d ? 0xFF363636 : 0xFFFFFFFF);
    }

    public static int focusFill(Context c) {
        boolean d = dark(c);
        return oled(c) ? (d ? 0xFF1A1E26 : 0xFFFFFFFF) : (d ? 0xFF3E3E3E : 0xFFFFFFFF);
    }

    public static int chip(Context c) {
        boolean d = dark(c);
        return oled(c) ? (d ? 0xFF1C2028 : 0xFFE8EAEE) : (d ? 0xFF3B3C40 : 0xFFDFDFDF);
    }

    public static int text(Context c) { return dark(c) ? 0xFFF7F7F7 : 0xFF232323; }
    public static int quiet(Context c) { return dark(c) ? 0xFFBFBFBF : 0xFF616161; }
    public static int hairline(Context c) { return dark(c) ? 0xFF535353 : 0xFFD0D0D0; }
    public static int bad(Context c) { return dark(c) ? 0xFFFF5E6B : 0xFFE60012; }
    public static int scrim(Context c) { return dark(c) ? 0x8A000000 : 0x6E000000; }

    /** Switch active indicator & section ink (Switch Blue #3150F0 in Light, Aqua-Cyan #56E2D8 in Dark, or custom accent). */
    public static int ink(Context c) {
        boolean d = dark(c);
        OnyxTheme.Accent ac = OnyxTheme.accent(c);
        if (ac == OnyxTheme.Accent.CYAN) return d ? 0xFF56E2D8 : 0xFF3150F0;
        return OnyxTheme.accentColor(c);
    }

    /** Primary Switch breathing cursor color (exact match to QlaunchSettings / Switch Horizon OS). */
    public static int cursor(Context c) {
        OnyxTheme.Accent ac = OnyxTheme.accent(c);
        if (ac == OnyxTheme.Accent.CYAN) return 0xFF13B9CC;
        return OnyxTheme.accentColor(c);
    }

    /** Bright peak of the Switch breathing cursor pulse (exact match to QlaunchSettings). */
    public static int cursorBright(Context c) {
        boolean d = dark(c);
        OnyxTheme.Accent ac = OnyxTheme.accent(c);
        if (ac == OnyxTheme.Accent.CYAN) return 0xFF5AFEDC;
        if (ac == OnyxTheme.Accent.MONOCHROME) return d ? 0xFFB8C4D4 : 0xFF475569;
        int base = OnyxTheme.accentColor(c);
        return blend(base, d ? 0xFFFFFFFF : 0xFF000000, d ? 0.45f : 0.25f);
    }

    /** Active rail highlight fill behind the selected tab icon. */
    public static int railBlock(Context c) {
        return dark(c) ? 0x2256E2D8 : 0x1A3150F0;
    }

    /** The active accent colour from OnyxTheme */
    public static int accent(Context c) { return OnyxTheme.accentColor(c); }

    /** The solid icons' colours: REST (the rail, not selected), SELECTED (the selected tab), MENU (the game menu's rows, the back button) */
    public enum Ink {
        REST("PeanutsSolidRest", "OnyxSolidRest"), SELECTED("PeanutsSolidSelected", "OnyxSolidSelected"), MENU("PeanutsSolidMenu", "OnyxSolidMenu");
        final String style, onyx;
        Ink(String style, String onyx) { this.style = style; this.onyx = onyx; }
    }

    private static final Map<String, Integer> IDS = new HashMap<>();
    private static final Map<String, Resources.Theme> THEMES = new HashMap<>();

    private static int id(Context c, String name, String type) {
        String key = type + "/" + name;
        Integer v = IDS.get(key);
        if (v == null) { v = c.getResources().getIdentifier(name, type, c.getPackageName()); IDS.put(key, v); }
        return v;
    }

    /** The solid icon named (bolt, cheats, ...: pis_<name>) cleanly tinted for Light & Dark Switch themes; null when this build has none. */
    public static Drawable icon(Context c, String name, Ink ink) {
        int d = id(c, "pis_" + name.replace('-', '_'), "drawable");
        if (d == 0) return null;
        String aid = OnyxTheme.accent(c).key;
        String key = ink.onyx + "_" + aid;
        Resources.Theme t = THEMES.get(key);
        if (t == null) {
            int s = id(c, key, "style");
            if (s == 0) s = id(c, ink.style, "style");
            if (s == 0) return null;
            t = c.getResources().newTheme();
            t.setTo(c.getTheme());
            t.applyStyle(s, true);
            THEMES.put(key, t);
        }
        try {
            Drawable dr = c.getResources().getDrawable(d, t).mutate();
            // Ensure crisp contrast on both Switch Basic White and Basic Black
            int tint = ink == Ink.SELECTED ? ink(c)
                    : ink == Ink.REST ? quiet(c)
                    : text(c);
            dr.setTint(tint);
            return dr;
        } catch (Resources.NotFoundException e) {
            return null;
        }
    }

    /** Loads a solid icon with a specific explicit tint (e.g. coral red for Stop the game). */
    public static Drawable tintedIcon(Context c, String name, int tintColor) {
        Drawable d = icon(c, name, Ink.MENU);
        if (d != null) d.setTint(tintColor);
        return d;
    }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static GradientDrawable round(int fill, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable round(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0 && strokeColor != 0) d.setStroke(strokePx, strokeColor);
        return d;
    }

    /** Default crisp Nintendo Switch Horizon OS focus corner radius (1.5 dp: sharp architectural Switch frame). */
    public static final float SWITCH_RADIUS_DP = 1.5f;

    /** The controller's focus: 1:1 Nintendo Switch breathing aqua-cyan border. */
    public static Drawable focus(Context c, float radiusDp) {
        return switchFocus(c, Math.min(radiusDp, SWITCH_RADIUS_DP), true);
    }

    /**
     * Live breathing Nintendo Switch focus frame (exact Switch Horizon OS aqua-cyan 1000 ms sine pulse, crisp square corners).
     * When {@code fillRow} is true, draws the crisp Switch elevated row fill behind the border (for backgrounds);
     * when false, draws a clean hollow breathing border with subtle inner highlight (for foreground overlays).
     */
    public static SwitchBreathDrawable switchFocus(Context c, float radiusDp, boolean fillRow) {
        return new SwitchBreathDrawable(c, Math.min(radiusDp, SWITCH_RADIUS_DP), fillRow, false);
    }

    /** Active slider-editing Switch focus frame (brighter cyan fill + crisp left/right adjust chevrons). */
    public static SwitchBreathDrawable switchSliderEdit(Context c) {
        return new SwitchBreathDrawable(c, SWITCH_RADIUS_DP, false, true);
    }

    /** Stops the pulse animator on a SwitchBreathDrawable if one was attached as foreground/background. */
    public static void stopFocus(Drawable d) {
        if (d instanceof SwitchBreathDrawable) ((SwitchBreathDrawable) d).stop();
    }

    /**
     * 1:1 Nintendo Switch Horizon OS breathing aqua-cyan selection frame drawable.
     * Matches QlaunchSettings.RowSurface: crisp square-edged Switch cursor, 1000 ms sine pulse,
     * self-managed animator via setVisible().
     */
    public static final class SwitchBreathDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final float radiusPx, strokePx, density;
        private final int colA, colB, fillCol;
        private final boolean hasFill, editing;
        private ValueAnimator pulse;
        private float phase;

        SwitchBreathDrawable(Context c, float radiusDp, boolean fillRow, boolean editing) {
            density = c.getResources().getDisplayMetrics().density;
            radiusPx = radiusDp * density;
            strokePx = (editing ? 3.2f : 2.8f) * density;
            colA = cursor(c);
            colB = cursorBright(c);
            hasFill = fillRow;
            this.editing = editing;
            fillCol = editing ? (dark(c) ? 0x2E13B9CC : 0x22009DD9)
                    : fillRow ? focusFill(c)
                    : 0;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillCol);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokePx);
            strokePaint.setColor(colA);
            arrowPaint.setStyle(Paint.Style.STROKE);
            arrowPaint.setStrokeWidth(1.8f * density);
            arrowPaint.setStrokeCap(Paint.Cap.SQUARE);
            arrowPaint.setStrokeJoin(Paint.Join.MITER);
            arrowPaint.setColor(colB);
            start();
        }

        public void start() {
            if (pulse != null && pulse.isRunning()) return;
            pulse = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
            pulse.setDuration(1000);
            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.setRepeatMode(ValueAnimator.RESTART);
            pulse.setInterpolator(new LinearInterpolator());
            pulse.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                phase = 0.5f - 0.5f * (float) Math.cos(p);
                invalidateSelf();
            });
            pulse.start();
        }

        public void stop() {
            if (pulse != null) {
                pulse.cancel();
                pulse = null;
            }
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean ch = super.setVisible(visible, restart);
            if (visible) start(); else stop();
            return ch;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float ins = strokePx * 0.5f;
            rf.set(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins);
            if (hasFill || fillCol != 0) {
                if (radiusPx <= 1f) canvas.drawRect(rf, fillPaint);
                else canvas.drawRoundRect(rf, radiusPx, radiusPx, fillPaint);
            }
            int activeCol = blend(colA, colB, phase);
            strokePaint.setColor(activeCol);
            if (radiusPx <= 1f) canvas.drawRect(rf, strokePaint);
            else canvas.drawRoundRect(rf, radiusPx, radiusPx, strokePaint);
            if (editing && b.height() >= 14 * density && b.width() >= 48 * density) {
                // Subtle Switch left/right adjust chevrons at the inner edges of the editing slider frame
                arrowPaint.setColor(activeCol);
                float cy = b.exactCenterY();
                float s = 3.5f * density;
                float lx = b.left + strokePx + 5f * density;
                float rx = b.right - strokePx - 5f * density;
                canvas.drawLine(lx + s, cy - s, lx, cy, arrowPaint);
                canvas.drawLine(lx, cy, lx + s, cy + s, arrowPaint);
                canvas.drawLine(rx - s, cy - s, rx, cy, arrowPaint);
                canvas.drawLine(rx, cy, rx - s, cy + s, arrowPaint);
            }
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); strokePaint.setAlpha(alpha); arrowPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); strokePaint.setColorFilter(cf); arrowPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Builds the exact 1:1 Nintendo Switch bottom hairline + Pro Controller icon + circular keycap prompts.
     * Strictly non-focusable ({@code FOCUS_BLOCK_DESCENDANTS}) so controller navigation can NEVER highlight footer hints.
     */
    public static LinearLayout switchFooter(Context c, String[] keys, String[] labels, Runnable[] actions) {
        LinearLayout footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(sheet(c));
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        View rule = new View(c);
        rule.setBackgroundColor(hairline(c));
        footer.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        row.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));

        ImageView pad = new ImageView(c);
        pad.setImageResource(dark(c) ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(pad, new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)));

        View spacer = new View(c);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        int fg = text(c);
        int bg = sheet(c);
        Typeface tf = font(c);
        for (int i = 0; i < keys.length; i++) {
            final Runnable act = (actions != null && i < actions.length) ? actions[i] : null;
            LinearLayout chip = new LinearLayout(c);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(c, 6), dp(c, 2), dp(c, 4), dp(c, 2));
            boolean shoulder = "L".equals(keys[i]) || "R".equals(keys[i]);
            QlaunchHome.SwitchButtonGlyphView glyph = new QlaunchHome.SwitchButtonGlyphView(c, keys[i], fg, bg);
            chip.addView(glyph, new LinearLayout.LayoutParams(dp(c, shoulder ? 22 : 18), dp(c, 18)));
            TextView tv = new TextView(c);
            tv.setText(labels[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            tv.setTextColor(fg);
            tv.setTypeface(tf);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(c, 5);
            chip.addView(tv, tlp);
            if (act != null) {
                chip.setOnClickListener(v -> act.run());
            }
            chip.setFocusable(false);
            chip.setFocusableInTouchMode(false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.leftMargin = dp(c, 10);
            row.addView(chip, clp);
        }

        footer.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return footer;
    }

    public static int blend(int a, int b, float t) {
        float u = 1f - t;
        int al = Math.round(Color.alpha(a) * u + Color.alpha(b) * t);
        int r = Math.round(Color.red(a) * u + Color.red(b) * t);
        int g = Math.round(Color.green(a) * u + Color.green(b) * t);
        int bl = Math.round(Color.blue(a) * u + Color.blue(b) * t);
        return Color.argb(al, r, g, bl);
    }

    // ---- Motion: calm Nintendo Switch Horizon OS cubic-out / ease-in ----
    public static final int OPEN_MS = 225, CLOSE_MS = 180, TAB_OUT_MS = 55, TAB_IN_MS = 105, BLOCK_MS = 155;
    /** The bottom screen's menu: up from the bottom edge, back down */
    public static final int UP_MS = 280, DOWN_MS = 220;
    public static final Interpolator OUT = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f), IN = new PathInterpolator(0.3f, 0f, 1f, 1f);

    /**
     * A global focus listener that stays with v from window to window.
     */
    public static void focusListener(android.view.View v, android.view.ViewTreeObserver.OnGlobalFocusChangeListener l) {
        v.getViewTreeObserver().addOnGlobalFocusChangeListener(l);
        v.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(android.view.View x) {
                android.view.ViewTreeObserver o = x.getViewTreeObserver();
                o.removeOnGlobalFocusChangeListener(l);
                o.addOnGlobalFocusChangeListener(l);
            }

            @Override public void onViewDetachedFromWindow(android.view.View x) { x.getViewTreeObserver().removeOnGlobalFocusChangeListener(l); }
        });
    }
}

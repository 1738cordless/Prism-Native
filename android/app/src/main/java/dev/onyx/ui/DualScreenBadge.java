package dev.onyx.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.peanuts.ui.PUi;

/**
 * Crisp 1:1 Nintendo Switch Horizon OS Dual-Screen / Companion symbol and pill badge.
 * Used inside the Y Software Options menu (QlaunchGamePage) and the Supported Software catalog (QlaunchSupported).
 */
public final class DualScreenBadge {
    private DualScreenBadge() {}

    /** Vector icon of two stacked Switch screens (top main screen + bottom companion screen). */
    public static final class GlyphView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF topRect = new RectF();
        private final RectF botRect = new RectF();
        private final float radiusPx;

        public GlyphView(Context c, int color) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1.5f, PUi.dp(c, 1.5f)));
            stroke.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor((color & 0x00FFFFFF) | 0x33000000);
            radiusPx = PUi.dp(c, 2.2f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float sw = stroke.getStrokeWidth();
            float padX = sw * 0.8f;
            float padY = sw * 0.7f;
            float gap = Math.max(sw * 1.1f, h * 0.10f);
            float eachH = (h - 2f * padY - gap) * 0.5f;

            // Upper screen (full width)
            topRect.set(padX, padY, w - padX, padY + eachH);
            canvas.drawRoundRect(topRect, radiusPx, radiusPx, fill);
            canvas.drawRoundRect(topRect, radiusPx, radiusPx, stroke);

            // Lower companion screen (slightly inset horizontally like a clamshell/companion screen)
            float inset = w * 0.08f;
            botRect.set(padX + inset, padY + eachH + gap, w - padX - inset, h - padY);
            canvas.drawRoundRect(botRect, radiusPx, radiusPx, fill);
            canvas.drawRoundRect(botRect, radiusPx, radiusPx, stroke);
        }
    }

    /** Full Switch-themed pill ("[dual-screen glyph] Dual Screen") for the Y Game Options header. */
    public static LinearLayout pill(Context c, int accent, boolean dark, Typeface font, float scale) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = PUi.dp(c, 9 * scale);
        int pv = PUi.dp(c, 4 * scale);
        row.setPadding(ph, pv, ph, pv);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor((accent & 0x00FFFFFF) | (dark ? 0x26000000 : 0x18000000));
        bg.setStroke(Math.max(1, PUi.dp(c, 1)), (accent & 0x00FFFFFF) | (dark ? 0x70000000 : 0x55000000));
        bg.setCornerRadius(PUi.dp(c, 999));
        row.setBackground(bg);

        int iconW = PUi.dp(c, 15 * scale);
        int iconH = PUi.dp(c, 15 * scale);
        GlyphView glyph = new GlyphView(c, accent);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(iconW, iconH);
        glp.setMarginEnd(PUi.dp(c, 6 * scale));
        row.addView(glyph, glp);

        TextView tv = new TextView(c);
        tv.setText("Dual Screen");
        tv.setTextSize(11.5f * scale);
        tv.setTextColor(accent);
        tv.setTypeface(font);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        row.addView(tv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setContentDescription("Dual Screen companion compatible");
        return row;
    }

    /** Compact Switch-themed pill for Supported Software catalog cards. */
    public static LinearLayout compact(Context c, int accent, boolean dark, Typeface font) {
        return pill(c, accent, dark, font, 0.88f);
    }

    /** True for Switch 2 (04...) software title IDs. */
    public static boolean isSwitch2(String titleId) {
        return titleId != null && titleId.length() == 16
                && titleId.regionMatches(true, 0, "04", 0, 2);
    }

    /** Signature Switch 2 crimson accent pill ("Switch 2") for Software Options & Supported Software cards. */
    public static TextView s2Pill(Context c, Typeface font, float scale) {
        TextView tv = new TextView(c);
        tv.setText("Switch 2");
        tv.setTextSize(10.5f * scale);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTypeface(font != null ? Typeface.create(font, Typeface.BOLD) : Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        int ph = PUi.dp(c, 8 * scale);
        int pv = PUi.dp(c, 3.5f * scale);
        tv.setPadding(ph, pv, ph, pv);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFE60012);
        bg.setStroke(Math.max(1, PUi.dp(c, 1)), 0x44FFFFFF);
        bg.setCornerRadius(PUi.dp(c, 999));
        tv.setBackground(bg);
        tv.setContentDescription("Switch 2 title");
        return tv;
    }

    /** Crisp compact "SW2" crimson corner tag for Home and All Software game cover tiles. */
    public static TextView s2TileTag(Context c) {
        TextView tv = new TextView(c);
        tv.setText("SW2");
        tv.setTextSize(9.5f);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, 800, false));
        tv.setLetterSpacing(0.04f);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setPadding(PUi.dp(c, 5.5f), PUi.dp(c, 2f), PUi.dp(c, 5.5f), PUi.dp(c, 2f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE8E60012);
        bg.setStroke(Math.max(1, PUi.dp(c, 0.8f)), 0x55FFFFFF);
        bg.setCornerRadius(PUi.dp(c, 4f));
        tv.setBackground(bg);
        tv.setContentDescription("Switch 2");
        return tv;
    }
}

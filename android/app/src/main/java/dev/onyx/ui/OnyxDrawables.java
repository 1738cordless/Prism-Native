package dev.onyx.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/**
 * Clean procedural Drawables for Onyx Native (Switch OS Basic Black / Basic White and OLED Pure).
 */
public final class OnyxDrawables {
    private OnyxDrawables() {}

    private static float dp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    /** Primary card surface matching the selected Onyx theme style. */
    public static Drawable card(Context c, float radiusDp) {
        OnyxTheme.Style st = OnyxTheme.style(c);
        float r = dp(c, OnyxTheme.cornerRadiusDp(c, radiusDp));
        GradientDrawable g = new GradientDrawable();
        g.setColor(OnyxTheme.card(c));
        g.setCornerRadius(r);
        int sw = st == OnyxTheme.Style.OLED ? Math.max(1, Math.round(dp(c, 1.25f))) : Math.max(1, Math.round(dp(c, 1f)));
        g.setStroke(sw, OnyxTheme.stroke(c));
        return g;
    }

    /** Recessed track, icon badge socket, or controller bar matching the selected style. */
    public static Drawable well(Context c, float radiusDp) {
        OnyxTheme.Style st = OnyxTheme.style(c);
        float r = dp(c, OnyxTheme.cornerRadiusDp(c, radiusDp));
        GradientDrawable g = new GradientDrawable();
        g.setColor(OnyxTheme.tint(c));
        g.setCornerRadius(r);
        if (st == OnyxTheme.Style.OLED) {
            g.setStroke(Math.max(1, Math.round(dp(c, 1f))), OnyxTheme.stroke(c));
        }
        return g;
    }

    /** Touch ripple shaped cleanly to match radiusDp. */
    public static Drawable ripple(Context c, Drawable shape, float radiusDp) {
        float r = dp(c, OnyxTheme.cornerRadiusDp(c, radiusDp));
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.BLACK);
        mask.setCornerRadius(r);
        return new RippleDrawable(ColorStateList.valueOf(OnyxTheme.rippleColor(c)), shape, mask);
    }

    /** Dialog background surface matching active theme style and polarity. */
    public static Drawable dialogBg(Context c) {
        float r = dp(c, OnyxTheme.cornerRadiusDp(c, 16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(OnyxTheme.card(c));
        g.setCornerRadius(r);
        g.setStroke(Math.max(1, Math.round(dp(c, 1.25f))), OnyxTheme.stroke(c));
        return g;
    }

    /** Styled button background per Ui/PUi Kind ordinal (0=PRIMARY, 1=TONAL, 2=SOFT, 3=DANGER, 4=QUIET). */
    public static Drawable buttonSurface(Context c, int kindOrdinal, float radiusDp) {
        float r = dp(c, OnyxTheme.cornerRadiusDp(c, radiusDp));
        if (kindOrdinal == 4) {
            GradientDrawable q = new GradientDrawable();
            q.setColor(Color.TRANSPARENT);
            q.setCornerRadius(r);
            return ripple(c, q, radiusDp);
        }
        OnyxTheme.Style st = OnyxTheme.style(c);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(r);
        if (kindOrdinal == 0) {
            g.setColor(OnyxTheme.accentColor(c));
        } else if (kindOrdinal == 1) {
            g.setColor(OnyxTheme.tint(c));
            if (st == OnyxTheme.Style.OLED) g.setStroke(Math.max(1, Math.round(dp(c, 1))), OnyxTheme.stroke(c));
        } else if (kindOrdinal == 2) {
            g.setColor(Color.TRANSPARENT);
            g.setStroke(Math.max(1, Math.round(dp(c, 1.25f))), OnyxTheme.stroke(c));
        } else {
            g.setColor(OnyxTheme.dangerTint(c));
            g.setStroke(Math.max(1, Math.round(dp(c, 1))), (0x55 << 24) | (OnyxTheme.danger(c) & 0x00FFFFFF));
        }
        return ripple(c, g, radiusDp);
    }

    /** Crisp stateless controller focus indicator styled for the user's FocusLook and accent color. */
    public static Drawable focusFrame(Context c, float radiusDp) {
        return new FocusDrawable(c, radiusDp);
    }

    /** Clean stateless focus highlight painted strictly within the target's bounds. */
    private static final class FocusDrawable extends Drawable {
        private final int accent, brightAccent, darkOuter;
        private final OnyxTheme.FocusLook look;
        private final float radius, strokeW, d;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerWhite = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint contrast = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final RectF innerRf = new RectF();

        FocusDrawable(Context c, float radiusDp) {
            this.accent = OnyxTheme.focusBase(c);
            this.brightAccent = OnyxTheme.focusBright(c);
            this.look = OnyxTheme.focusLook(c);
            boolean isDark = OnyxTheme.dark(c);
            this.d = c.getResources().getDisplayMetrics().density;
            this.radius = OnyxTheme.cornerRadiusDp(c, radiusDp) * d;
            this.strokeW = Math.max(2.2f, 2.9f * d);
            double lum = (0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent)) / 255.0;
            // Adaptive high-contrast outer halo + pure-white inner separation ring so focus NEVER disappears
            // on buttons of the same accent color (e.g., blue outline on a blue primary button or blue color swatch).
            if (lum < 0.35) this.darkOuter = 0xEEFFFFFF;
            else if (lum > 0.72) this.darkOuter = 0xD8000000;
            else this.darkOuter = isDark ? 0xD8000000 : 0xB80F172A;

            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setStrokeWidth(strokeW);
            ring.setColor(accent);

            innerWhite.setStyle(Paint.Style.STROKE);
            innerWhite.setStrokeCap(Paint.Cap.ROUND);
            innerWhite.setStrokeWidth(Math.max(1.5f, 1.8f * d));
            innerWhite.setColor(0xF5FFFFFF);

            contrast.setStyle(Paint.Style.STROKE);
            contrast.setStrokeCap(Paint.Cap.ROUND);
            contrast.setStrokeWidth(strokeW + 2.6f * d);
            contrast.setColor(darkOuter);

            fill.setColor(lum < 0.35 && isDark ? 0xFFFFFFFF : accent);
            fill.setAlpha(look == OnyxTheme.FocusLook.HALO ? 36 : 20);

            if (look == OnyxTheme.FocusLook.HALO) {
                glow.setStyle(Paint.Style.STROKE);
                glow.setStrokeWidth(5f * d);
                glow.setColor(accent);
                glow.setAlpha(140);
                glow.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, 5f * d), BlurMaskFilter.Blur.NORMAL));
            }
        }

        private FocusDrawable(FocusDrawable src) {
            this.accent = src.accent; this.brightAccent = src.brightAccent; this.darkOuter = src.darkOuter;
            this.look = src.look; this.radius = src.radius; this.strokeW = src.strokeW; this.d = src.d;
            this.ring.set(src.ring); this.innerWhite.set(src.innerWhite); this.contrast.set(src.contrast);
            this.fill.set(src.fill); this.glow.set(src.glow);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;

            float pad = strokeW * 0.5f + 1.4f * d;
            rf.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
            float rr = Math.max(0f, Math.min(radius, Math.min(rf.width(), rf.height()) * 0.45f));

            float inOff = strokeW * 0.5f + innerWhite.getStrokeWidth() * 0.5f;
            innerRf.set(rf.left + inOff, rf.top + inOff, rf.right - inOff, rf.bottom - inOff);
            float inRr = Math.max(0f, rr - inOff);

            canvas.drawRoundRect(rf, rr, rr, fill);

            ring.setShader(new android.graphics.LinearGradient(
                    rf.left, rf.top, rf.left, rf.bottom,
                    accent, brightAccent, android.graphics.Shader.TileMode.CLAMP));

            if (look == OnyxTheme.FocusLook.HALO) {
                canvas.drawRoundRect(rf, rr, rr, glow);
                canvas.drawRoundRect(rf, rr, rr, contrast);
                if (innerRf.width() > 2f && innerRf.height() > 2f) canvas.drawRoundRect(innerRf, inRr, inRr, innerWhite);
                canvas.drawRoundRect(rf, rr, rr, ring);
            } else if (look == OnyxTheme.FocusLook.BRACKETS) {
                float arm = Math.max(7f * d, Math.min(18f * d, Math.min(rf.width(), rf.height()) * 0.28f));
                ring.setStrokeWidth(Math.max(strokeW, 3.0f * d));
                contrast.setStrokeWidth(ring.getStrokeWidth() + 2.4f * d);
                drawBrackets(canvas, rf, arm, contrast);
                if (innerRf.width() > 2f && innerRf.height() > 2f) drawBrackets(canvas, innerRf, Math.max(4f * d, arm - inOff), innerWhite);
                drawBrackets(canvas, rf, arm, ring);
            } else {
                canvas.drawRoundRect(rf, rr, rr, contrast);
                if (innerRf.width() > 2f && innerRf.height() > 2f) canvas.drawRoundRect(innerRf, inRr, inRr, innerWhite);
                canvas.drawRoundRect(rf, rr, rr, ring);
            }
            ring.setShader(null);
        }

        private static void drawBrackets(Canvas c, RectF r, float a, Paint p) {
            c.drawLine(r.left, r.top + a, r.left, r.top, p);
            c.drawLine(r.left, r.top, r.left + a, r.top, p);
            c.drawLine(r.right - a, r.top, r.right, r.top, p);
            c.drawLine(r.right, r.top, r.right, r.top + a, p);
            c.drawLine(r.left, r.bottom - a, r.left, r.bottom, p);
            c.drawLine(r.left, r.bottom, r.left + a, r.bottom, p);
            c.drawLine(r.right - a, r.bottom, r.right, r.bottom, p);
            c.drawLine(r.right, r.bottom - a, r.right, r.bottom, p);
        }

        @Override public boolean isStateful() { return false; }
        @Override public Drawable mutate() { return new FocusDrawable(this); }
        @Override public void setAlpha(int alpha) { ring.setAlpha(alpha); fill.setAlpha(alpha / 8); }
        @Override public void setColorFilter(ColorFilter cf) { ring.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

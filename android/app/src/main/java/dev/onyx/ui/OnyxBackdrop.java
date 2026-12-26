package dev.onyx.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Refined architectural background renderer for Onyx Native (Spatial Dots, Precision Grid,
 * Hardware Louvers, or Solid Clean) with soft dual-pole studio depth on non-OLED themes
 * and crisp double-ring accent tap ripples. OLED Pure dark stays pure #000000.
 */
public final class OnyxBackdrop {
    private static final long RIPPLE_MS = 640L;

    public static final class Ripple {
        final float x, y;
        final long startMs;
        Ripple(float x, float y, long startMs) { this.x = x; this.y = y; this.startMs = startMs; }
    }

    private final Paint ambientTopPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ambientBotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Ripple> ripples = new ArrayList<>();

    private int cachedW = -1, cachedH = -1, cachedAccent = 0;
    private boolean cachedDark;
    private Shader cachedTopGlow, cachedBotGlow;

    public OnyxBackdrop() {
        linePaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStyle(Paint.Style.STROKE);
    }

    /** Records a tap ripple at (x, y); returns true if the view should keep animating it. */
    public boolean tap(float x, float y) {
        ripples.add(new Ripple(x, y, SystemClock.uptimeMillis()));
        if (ripples.size() > 6) ripples.remove(0);
        return true;
    }

    public boolean hasActiveRipples() {
        if (ripples.isEmpty()) return false;
        long now = SystemClock.uptimeMillis();
        ripples.removeIf(r -> now - r.startMs >= RIPPLE_MS);
        return !ripples.isEmpty();
    }

    /** Renders the active Onyx background pattern and any active tap ripples onto canvas. */
    public void draw(View v, Canvas c, double phaseSec) {
        if (v == null || c == null) return;
        Context ctx = v.getContext();
        int w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return;

        int bg = OnyxTheme.bg(ctx);
        c.drawColor(bg);
        try {
            drawInner(ctx, c, w, h, phaseSec, bg);
        } catch (Throwable ignored) {
            c.drawColor(bg);
        }
    }

    private void drawInner(Context ctx, Canvas c, int w, int h, double phaseSec, int bg) {
        OnyxTheme.Style style = OnyxTheme.style(ctx);
        boolean dark = OnyxTheme.dark(ctx);
        int fg = OnyxTheme.text(ctx);
        int ac = OnyxTheme.accentColor(ctx);

        // Authentic Switch qlaunch uses a clean solid Basic Black (#2D2D2D) or Basic White (#EBEBEB) canvas with no pattern clutter
        if (OnyxTheme.isQlaunch(ctx) && style == OnyxTheme.Style.SWITCH_STUDIO) {
            drawRipples(c, ctx.getResources().getDisplayMetrics().density, ac);
            return;
        }

        // Soft dual-pole ambient studio wash on non-OLED modes (OLED Pure dark stays pure #000000)
        if (!(style == OnyxTheme.Style.OLED && dark)) {
            if (w != cachedW || h != cachedH || ac != cachedAccent || dark != cachedDark || cachedTopGlow == null) {
                cachedW = w; cachedH = h; cachedAccent = ac; cachedDark = dark;
                float radius = Math.max(1f, Math.max(w, h) * 0.82f);
                boolean sw = style == OnyxTheme.Style.SWITCH_STUDIO;
                int topAlpha = sw ? (dark ? 28 : 18) : (dark ? 20 : 14);
                int topTint = Color.argb(topAlpha, Color.red(ac), Color.green(ac), Color.blue(ac));
                cachedTopGlow = new RadialGradient(w * 0.18f, h * 0.02f, radius,
                        topTint, Color.TRANSPARENT, Shader.TileMode.CLAMP);
                ambientTopPaint.setShader(cachedTopGlow);

                int botAlpha = sw ? (dark ? 18 : 12) : (dark ? 14 : 10);
                int botTint = Color.argb(botAlpha, Color.red(fg), Color.green(fg), Color.blue(fg));
                cachedBotGlow = new RadialGradient(w * 0.86f, h * 0.98f, radius * 0.85f,
                        botTint, Color.TRANSPARENT, Shader.TileMode.CLAMP);
                ambientBotPaint.setShader(cachedBotGlow);
            }
            c.drawRect(0, 0, w, h, ambientTopPaint);
            c.drawRect(0, 0, w, h, ambientBotPaint);
        }

        OnyxTheme.Pattern pat = OnyxTheme.pattern(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        boolean anim = ValueAnimator.areAnimatorsEnabled();

        if (pat == OnyxTheme.Pattern.DOTS) {
            float step = 28f * d;
            float r = 1.05f * d;
            float driftY = anim ? (float) ((phaseSec * 3.5 * d) % step) : 0f;
            float driftX = anim ? (float) ((phaseSec * 1.8 * d) % step) : 0f;
            int baseA = dark ? (style == OnyxTheme.Style.OLED ? 18 : 22) : 20;
            int hiA = dark ? 42 : 34;
            int iy = 0;
            for (float y = -step + driftY; y < h + step; y += step, iy++) {
                int ix = 0;
                for (float x = -step + driftX; x < w + step; x += step, ix++) {
                    boolean keyNode = ((ix & 3) == 0) && ((iy & 3) == 0);
                    dotPaint.setColor(keyNode ? ac : fg);
                    dotPaint.setAlpha(keyNode ? hiA : baseA);
                    c.drawCircle(x, y, keyNode ? r * 1.35f : r, dotPaint);
                }
            }
        } else if (pat == OnyxTheme.Pattern.GRID) {
            float step = 36f * d;
            float driftY = anim ? (float) ((phaseSec * 3.0 * d) % step) : 0f;
            float driftX = anim ? (float) ((phaseSec * 1.5 * d) % step) : 0f;
            linePaint.setColor(fg);
            linePaint.setStrokeWidth(Math.max(1f, 0.7f * d));
            linePaint.setAlpha(dark ? 11 : 15);
            for (float x = -step + driftX; x < w + step; x += step) {
                c.drawLine(x, 0, x, h, linePaint);
            }
            for (float y = -step + driftY; y < h + step; y += step) {
                c.drawLine(0, y, w, y, linePaint);
            }
            // Crisp crosshair ticks at major 4x4 intersections
            accentPaint.setColor(ac);
            accentPaint.setStrokeWidth(Math.max(1f, 0.9f * d));
            accentPaint.setAlpha(dark ? 32 : 26);
            float arm = 3.2f * d;
            float major = step * 4f;
            float mOffX = anim ? (float) ((phaseSec * 1.5 * d) % major) : 0f;
            float mOffY = anim ? (float) ((phaseSec * 3.0 * d) % major) : 0f;
            for (float y = -major + mOffY; y < h + major; y += major) {
                for (float x = -major + mOffX; x < w + major; x += major) {
                    c.drawLine(x - arm, y, x + arm, y, accentPaint);
                    c.drawLine(x, y - arm, x, y + arm, accentPaint);
                }
            }
        } else if (pat == OnyxTheme.Pattern.LOUVERS) {
            float step = 22f * d;
            linePaint.setColor(fg);
            linePaint.setStrokeWidth(Math.max(1f, 0.85f * d));
            linePaint.setAlpha(dark ? 10 : 14);
            float offset = anim ? (float) ((phaseSec * 4.0 * d) % step) : 0f;
            for (float start = -h + offset; start < w + h; start += step) {
                c.drawLine(start, 0, start - h, h, linePaint);
            }
        }

        drawRipples(c, d, ac);
    }

    private void drawRipples(Canvas c, float d, int ac) {
        // Crisp double-ring interactive tap ripples in the accent color
        if (!ripples.isEmpty()) {
            long now = SystemClock.uptimeMillis();
            Iterator<Ripple> it = ripples.iterator();
            while (it.hasNext()) {
                Ripple rp = it.next();
                long age = now - rp.startMs;
                if (age >= RIPPLE_MS) { it.remove(); continue; }
                float t = age / (float) RIPPLE_MS;
                float ease = 1f - (1f - t) * (1f - t) * (1f - t);
                float rad = (8f + 72f * ease) * d;
                ripplePaint.setColor(ac);
                ripplePaint.setAlpha(Math.round(105 * (1f - t)));
                ripplePaint.setStrokeWidth(Math.max(1f, (2.0f - 1.1f * t) * d));
                c.drawCircle(rp.x, rp.y, rad, ripplePaint);
                if (t > 0.12f) {
                    float t2 = (t - 0.12f) / 0.88f;
                    float rad2 = (6f + 46f * (1f - (1f - t2) * (1f - t2))) * d;
                    ripplePaint.setAlpha(Math.round(55 * (1f - t2)));
                    ripplePaint.setStrokeWidth(Math.max(1f, 1.0f * d));
                    c.drawCircle(rp.x, rp.y, rad2, ripplePaint);
                }
            }
        }
    }
}

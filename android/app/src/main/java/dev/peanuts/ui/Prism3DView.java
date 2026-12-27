package dev.peanuts.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import dev.onyx.ui.OnyxTheme;

/**
 * Real-time 60 fps extruded 3D rotating Split Dual Prism logo for the second screen
 * (shown when hovering dock icons or standing by on Prism Home).
 *
 * Uses the exact rounded Split Dual Prism logo silhouette extruded into two solid
 * convex 3D slabs. Every face (front cap, back cap, and every curved side-wall quad)
 * is culled using exact 2D screen-space signed area, eliminating all edge-on cap
 * detachment or inside-out artifacts at every angle 0°–360°. Tinted with a live
 * prismatic breathing gradient derived from the user's selected Accent color.
 */
final class Prism3DView extends View {
    private static final int CORNER_STEPS = 7;
    private static final float HALF_DEPTH = 0.23f;
    private static final float CAM_DIST   = 4.8f;
    private static final float[] LIGHT_DIR = normalize(new float[]{0.40f, -0.56f, 0.72f});
    private static final float[] RIM_DIR   = normalize(new float[]{-0.64f, 0.26f, 0.72f});

    // Exact Split Dual Prism logo control points in 108x108 space (matching docs/assets/prism-icon.svg)
    private static final float[][] LEFT_LOGO_PTS = {
            {50.8f, 25.0f},  // top-inner apex
            {26.5f, 72.5f},  // bottom-left outer bevel
            {30.5f, 78.0f},  // bottom-left base
            {50.8f, 78.0f}   // bottom-inner corner
    };
    private static final float[] LEFT_LOGO_RAD = {2.8f, 8.5f, 5.5f, 2.8f};

    private static final float[][] RIGHT_LOGO_PTS = {
            {57.2f, 25.0f},  // top-inner apex
            {57.2f, 78.0f},  // bottom-inner corner
            {77.5f, 78.0f},  // bottom-right base
            {81.5f, 72.5f}   // bottom-right outer bevel
    };
    private static final float[] RIGHT_LOGO_RAD = {2.8f, 2.8f, 5.5f, 8.5f};

    /** One convex extruded 3D prism half (front contour, back contour, outward side-wall normals). */
    private static final class Half {
        final int n;
        final float[] bx, by;          // 2D contour points (CCW in Y-down screen space)
        final float[] nx2, ny2;        // outward 2D unit normals for each edge i -> (i+1)%n
        final float cx, cy;            // 2D centroid for half-to-half sorting
        final float[] fsx, fsy;        // projected front 2D
        final float[] ksx, ksy;        // projected back 2D

        Half(float[][] polyPts, float[] radii) {
            float[][] pts = sampleRoundedPoly(polyPts, radii, CORNER_STEPS);
            this.n = pts.length;
            this.bx = new float[n];
            this.by = new float[n];
            float sumX = 0f, sumY = 0f;
            for (int i = 0; i < n; i++) {
                bx[i] = pts[i][0];
                by[i] = pts[i][1];
                sumX += bx[i];
                sumY += by[i];
            }
            this.cx = sumX / n;
            this.cy = sumY / n;

            this.nx2 = new float[n];
            this.ny2 = new float[n];
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float ex = bx[j] - bx[i];
                float ey = by[j] - by[i];
                float len = (float) Math.hypot(ex, ey);
                float nx = len > 1e-5f ? ey / len : 0f;
                float ny = len > 1e-5f ? -ex / len : 0f;
                float mx = (bx[i] + bx[j]) * 0.5f - cx;
                float my = (by[i] + by[j]) * 0.5f - cy;
                if (nx * mx + ny * my < 0f) {
                    nx = -nx;
                    ny = -ny;
                }
                nx2[i] = nx;
                ny2[i] = ny;
            }

            fsx = new float[n]; fsy = new float[n];
            ksx = new float[n]; ksy = new float[n];
        }
    }

    private final SwitchBottomPalette pal;
    private final Half leftHalf = new Half(LEFT_LOGO_PTS, LEFT_LOGO_RAD);
    private final Half rightHalf = new Half(RIGHT_LOGO_PTS, RIGHT_LOGO_RAD);

    // Rich prismatic palette derived from the user's selected Accent color
    private final int accentBase, accentBright, accentDeep, accentCool, accentWarm, accentCrystal;
    private final Paint capPaint  = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;

    private boolean animating = false;
    private long startMs = SystemClock.uptimeMillis();
    private float baseAngleY = 0.30f;

    Prism3DView(Context c, SwitchBottomPalette pal) {
        super(c);
        this.pal = pal;
        this.density = c.getResources().getDisplayMetrics().density;
        this.accentBase = OnyxTheme.focusBase(c);
        this.accentBright = OnyxTheme.focusBright(c);
        this.accentDeep = darken(shiftHue(accentBase, -12f, 1.05f, 0.92f), pal.dark ? 0.34f : 0.48f);
        this.accentCool = shiftHue(accentBase, -16f, 1.06f, 0.96f);
        this.accentWarm = shiftHue(accentBright, 14f, 0.96f, 1.08f);
        this.accentCrystal = lerpColor(accentWarm, 0xFFFFFFFF, 0.42f);

        capPaint.setStyle(Paint.Style.FILL);
        sheenPaint.setStyle(Paint.Style.FILL);
        // FILL_AND_STROKE with a thin 0.75px stroke eliminates subpixel hairline cracks between adjacent side quads
        wallPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        wallPaint.setStrokeWidth(Math.max(0.75f, density * 0.55f));
        wallPaint.setStrokeJoin(Paint.Join.ROUND);

        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeJoin(Paint.Join.ROUND);
        edgePaint.setStrokeCap(Paint.Cap.ROUND);
        edgePaint.setStrokeWidth(Math.max(1.25f, density * 1.05f));

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setAnimating(boolean on) {
        boolean want = on && Motion.on();
        if (animating == want) return;
        animating = want;
        if (animating) {
            startMs = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        } else {
            invalidate();
        }
    }

    @Override protected void onDetachedFromWindow() {
        animating = false;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float t = animating ? (SystemClock.uptimeMillis() - startMs) * 0.001f : 0f;
        // Smooth organic breathing wave [0..1] (mirrors Switch breathing accent rhythm, ~3.4 s cycle)
        float breathe = animating ? 0.5f + 0.5f * (float) Math.sin(t * 1.85f) : 0.5f;
        float breathe2 = animating ? 0.5f + 0.5f * (float) Math.cos(t * 1.15f) : 0.5f;

        // Soft breathing ambient aura behind the floating 3D prism
        float glowR = Math.max(1f, Math.min(w, h) * (0.42f + breathe * 0.07f));
        int glowAlpha = Math.round((pal.dark ? 0x38 : 0x20) + breathe * (pal.dark ? 0x26 : 0x18));
        int glowCol = (glowAlpha << 24) | (lerpColor(accentCool, accentWarm, breathe) & 0x00FFFFFF);
        glowPaint.setShader(new RadialGradient(w * 0.5f, h * 0.51f, glowR, glowCol, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);

        // Smooth weighted turntable rotation + gentle vertical float + subtle X/Z tilt
        float angleY = baseAngleY + (animating ? t * 0.62f : 0f);
        float angleX = 0.20f + (animating ? (float) Math.sin(t * 0.78f) * 0.11f : 0f);
        float angleZ = animating ? (float) Math.sin(t * 0.52f) * 0.045f : 0f;
        float bobY   = animating ? (float) Math.sin(t * 1.25f) * Math.min(w, h) * 0.015f : 0f;

        float cy = (float) Math.cos(angleY), sy = (float) Math.sin(angleY);
        float cx = (float) Math.cos(angleX), sx = (float) Math.sin(angleX);
        float cz = (float) Math.cos(angleZ), sz = (float) Math.sin(angleZ);

        float scale = Math.min(w, h) * 0.27f;
        float midX = w * 0.5f;
        float midY = h * 0.5f + bobY;

        float leftZ  = projectHalf(leftHalf,  cy, sy, cx, sx, cz, sz, scale, midX, midY);
        float rightZ = projectHalf(rightHalf, cy, sy, cx, sx, cz, sz, scale, midX, midY);

        // Breathing prismatic gradient stops derived from the user's selected accent
        int gHighlight = lerpColor(accentWarm, accentCrystal, 0.25f + breathe * 0.55f);
        int gMid       = lerpColor(accentBase, accentBright, 0.20f + breathe * 0.60f);
        int gCool      = lerpColor(accentCool, accentBase, 0.25f + breathe2 * 0.45f);
        int gDeep      = lerpColor(accentDeep, accentCool, 0.18f + breathe * 0.30f);

        // Draw farther prism half first, closer prism half second (clean separation across x=0)
        if (leftZ <= rightZ) {
            drawHalf(canvas, leftHalf,  cy, sy, cx, sx, cz, sz, gHighlight, gMid, gCool, gDeep, breathe, t);
            drawHalf(canvas, rightHalf, cy, sy, cx, sx, cz, sz, gHighlight, gMid, gCool, gDeep, breathe, t);
        } else {
            drawHalf(canvas, rightHalf, cy, sy, cx, sx, cz, sz, gHighlight, gMid, gCool, gDeep, breathe, t);
            drawHalf(canvas, leftHalf,  cy, sy, cx, sx, cz, sz, gHighlight, gMid, gCool, gDeep, breathe, t);
        }

        if (animating && isAttachedToWindow() && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    private static float projectHalf(Half h, float cy, float sy, float cx, float sx, float cz, float sz,
                                     float scale, float midX, float midY) {
        for (int i = 0; i < h.n; i++) {
            float vx = h.bx[i], vy = h.by[i];

            // Front vertex (+HALF_DEPTH): Rz * Rx * Ry
            float x1 = vx * cy + HALF_DEPTH * sy;
            float z1 = -vx * sy + HALF_DEPTH * cy;
            float y2 = vy * cx - z1 * sx;
            float z2 = vy * sx + z1 * cx;
            float x3 = x1 * cz - y2 * sz;
            float y3 = x1 * sz + y2 * cz;
            float pf = CAM_DIST / (CAM_DIST - z2);
            h.fsx[i] = midX + x3 * scale * pf;
            h.fsy[i] = midY + y3 * scale * pf;

            // Back vertex (-HALF_DEPTH)
            float bx1 = vx * cy - HALF_DEPTH * sy;
            float bz1 = -vx * sy - HALF_DEPTH * cy;
            float by2 = vy * cx - bz1 * sx;
            float bz2 = vy * sx + bz1 * cx;
            float bx3 = bx1 * cz - by2 * sz;
            float by3 = bx1 * sz + by2 * cz;
            float pk = CAM_DIST / (CAM_DIST - bz2);
            h.ksx[i] = midX + bx3 * scale * pk;
            h.ksy[i] = midY + by3 * scale * pk;
        }

        float cz1 = -h.cx * sy;
        return h.cy * sx + cz1 * cx;
    }

    /**
     * Renders one convex extruded prism half.
     * Because each half is a convex 3D solid, culling EVERY face (all side walls, front cap,
     * and back cap) via exact 2D screen-space signed area guarantees zero overlap between
     * visible faces and zero cap detachment at every single rotation angle (including dead-on side views).
     */
    private void drawHalf(Canvas canvas, Half h, float cy, float sy, float cx, float sx, float cz, float sz,
                          int gHighlight, int gMid, int gCool, int gDeep, float breathe, float t) {
        // 1. Draw all viewer-facing side-wall quads (exact 2D signed-area culling)
        for (int i = 0; i < h.n; i++) {
            int j = (i + 1) % h.n;
            // Outward winding for wall quad: front[i] -> back[i] -> back[j] -> front[j]
            float ax = h.fsx[i], ay = h.fsy[i];
            float bx = h.ksx[i], by = h.ksy[i];
            float cx2 = h.ksx[j], cy2 = h.ksy[j];
            float dx = h.fsx[j], dy = h.fsy[j];

            float quadArea = (bx - ax) * (by + ay)
                    + (cx2 - bx) * (cy2 + by)
                    + (dx - cx2) * (dy + cy2)
                    + (ax - dx) * (ay + dy);
            // Positive signed area in Y-down screen space means this outward wall faces the viewer
            if (quadArea <= 0.05f) continue;

            // Rotate outward edge normal (nx2, ny2, 0) by Rz * Rx * Ry for smooth Phong shading
            float nx1 = h.nx2[i] * cy;
            float nz1 = -h.nx2[i] * sy;
            float ny2 = h.ny2[i] * cx - nz1 * sx;
            float nz2 = h.ny2[i] * sx + nz1 * cx;
            float nx3 = nx1 * cz - ny2 * sz;
            float ny3 = nx1 * sz + ny2 * cz;

            float diff = Math.max(0f, nx3 * LIGHT_DIR[0] + ny3 * LIGHT_DIR[1] + nz2 * LIGHT_DIR[2]);
            float rim  = Math.max(0f, nx3 * RIM_DIR[0] + ny3 * RIM_DIR[1] + nz2 * RIM_DIR[2]);
            float shade = Math.min(1f, 0.20f + diff * 0.64f + rim * 0.24f);

            float hx = LIGHT_DIR[0], hy = LIGHT_DIR[1], hz = LIGHT_DIR[2] + 1f;
            float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
            float spec = (float) Math.pow(Math.max(0f, (nx3 * hx + ny3 * hy + nz2 * hz) / hl), 18.0);

            int col = lerpColor(gDeep, gCool, Math.min(1f, shade * 1.15f));
            col = lerpColor(col, gMid, Math.max(0f, (shade - 0.35f) * 1.10f));
            col = lerpColor(col, gHighlight, Math.max(0f, (shade - 0.65f) * 1.25f));
            if (spec > 0.02f) col = lerpColor(col, 0xFFFFFFFF, Math.min(0.72f, spec * 0.80f));

            path.reset();
            path.moveTo(ax, ay);
            path.lineTo(bx, by);
            path.lineTo(cx2, cy2);
            path.lineTo(dx, dy);
            path.close();

            wallPaint.setColor(0xFF000000 | (col & 0x00FFFFFF));
            canvas.drawPath(path, wallPaint);
        }

        // 2. Draw ONLY the cap that truly faces the viewer (strictly positive frontArea OR strictly negative backArea).
        // When edge-on, BOTH can be near zero — neither cap is drawn, so the cap NEVER detaches over the side wall!
        float frontArea = signedArea2D(h.fsx, h.fsy, h.n);
        float backArea  = signedArea2D(h.ksx, h.ksy, h.n);
        boolean drawFront = frontArea > 1.5f;
        boolean drawBack  = !drawFront && backArea < -1.5f;
        if (!drawFront && !drawBack) return;

        float[] capX = drawFront ? h.fsx : h.ksx;
        float[] capY = drawFront ? h.fsy : h.ksy;

        // Rotate cap normal (0, 0, +1 for front, -1 for back) by Rz * Rx * Ry
        float sgn = drawFront ? 1f : -1f;
        float fnx1 = sgn * sy;
        float fnz1 = sgn * cy;
        float fny2 = -fnz1 * sx;
        float fnz2 = fnz1 * cx;
        float fnx3 = fnx1 * cz - fny2 * sz;
        float fny3 = fnx1 * sz + fny2 * cz;

        float minX = capX[0], maxX = capX[0], minY = capY[0], maxY = capY[0];
        path.reset();
        path.moveTo(capX[0], capY[0]);
        for (int i = 1; i < h.n; i++) {
            path.lineTo(capX[i], capY[i]);
            if (capX[i] < minX) minX = capX[i];
            if (capX[i] > maxX) maxX = capX[i];
            if (capY[i] < minY) minY = capY[i];
            if (capY[i] > maxY) maxY = capY[i];
        }
        path.close();

        float diff = Math.max(0f, fnx3 * LIGHT_DIR[0] + fny3 * LIGHT_DIR[1] + fnz2 * LIGHT_DIR[2]);
        float rim  = Math.max(0f, fnx3 * RIM_DIR[0] + fny3 * RIM_DIR[1] + fnz2 * RIM_DIR[2]);
        float lit  = Math.min(1f, 0.34f + diff * 0.56f + rim * 0.20f);

        float hx = LIGHT_DIR[0], hy = LIGHT_DIR[1], hz = LIGHT_DIR[2] + 1f;
        float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
        float spec = (float) Math.pow(Math.max(0f, (fnx3 * hx + fny3 * hy + fnz2 * hz) / hl), 14.0);

        int c0 = lerpColor(gMid, gHighlight, Math.min(1f, 0.30f + lit * 0.70f));
        int c1 = lerpColor(gCool, gMid, Math.min(1f, 0.25f + lit * 0.65f));
        int c2 = lerpColor(gDeep, gCool, Math.min(1f, 0.25f + lit * 0.60f));
        if (spec > 0.02f) {
            c0 = lerpColor(c0, 0xFFFFFFFF, Math.min(0.65f, spec * 0.78f));
            c1 = lerpColor(c1, 0xFFFFFFFF, Math.min(0.28f, spec * 0.35f));
        }

        if (maxX - minX < 1f) maxX = minX + 1f;
        if (maxY - minY < 1f) maxY = minY + 1f;

        // Slowly breathing diagonal gradient across the cap
        float shift = (breathe - 0.5f) * (maxX - minX) * 0.25f;
        capPaint.setShader(new LinearGradient(
                minX + shift, minY, maxX - shift, maxY,
                new int[]{0xFF000000 | (c0 & 0x00FFFFFF), 0xFF000000 | (c1 & 0x00FFFFFF), 0xFF000000 | (c2 & 0x00FFFFFF)},
                new float[]{0f, 0.50f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(path, capPaint);

        // Subtle crystalline specular sheen gliding smoothly across the cap as it turns
        float sweep = 0.5f + 0.45f * (float) Math.sin(t * 1.15f + (drawFront ? 0f : 1.57f));
        float sx0 = minX + (maxX - minX) * (sweep - 0.32f);
        float sx1 = minX + (maxX - minX) * (sweep + 0.32f);
        int sheenPeak = (Math.round(28 + breathe * 34 + spec * 50) << 24) | 0x00FFFFFF;
        sheenPaint.setShader(new LinearGradient(
                sx0, minY, sx1, maxY,
                new int[]{0x00FFFFFF, sheenPeak, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(path, sheenPaint);

        // Crisp breathing rim outline on the visible cap edge
        int edgeAlpha = Math.round((pal.dark ? 0x8C : 0x6C) + breathe * 0x48);
        edgePaint.setColor((edgeAlpha << 24) | (lerpColor(gHighlight, 0xFFFFFFFF, 0.35f + breathe * 0.35f) & 0x00FFFFFF));
        canvas.drawPath(path, edgePaint);
    }

    /** Samples the exact rounded-corner Split Dual Prism polygon normalized into [-1, 1]. */
    private static float[][] sampleRoundedPoly(float[][] pts, float[] radii, int steps) {
        int m = pts.length;
        float[][] starts = new float[m][2];
        float[][] ends = new float[m][2];
        for (int i = 0; i < m; i++) {
            float[] prev = pts[(i - 1 + m) % m];
            float[] cur  = pts[i];
            float[] next = pts[(i + 1) % m];
            float v1x = prev[0] - cur[0], v1y = prev[1] - cur[1];
            float v2x = next[0] - cur[0], v2y = next[1] - cur[1];
            float l1 = (float) Math.hypot(v1x, v1y);
            float l2 = (float) Math.hypot(v2x, v2y);
            float d = Math.min(radii[i], Math.min(l1, l2) * 0.45f);
            starts[i][0] = cur[0] + v1x / l1 * d;
            starts[i][1] = cur[1] + v1y / l1 * d;
            ends[i][0]   = cur[0] + v2x / l2 * d;
            ends[i][1]   = cur[1] + v2y / l2 * d;
        }
        float[][] out = new float[m * (steps + 1)][2];
        int k = 0;
        for (int i = 0; i < m; i++) {
            float p0x = starts[i][0], p0y = starts[i][1];
            float p1x = pts[i][0],    p1y = pts[i][1];
            float p2x = ends[i][0],   p2y = ends[i][1];
            for (int s = 0; s <= steps; s++) {
                float u = s / (float) steps;
                float inv = 1f - u;
                float qx = inv * inv * p0x + 2f * inv * u * p1x + u * u * p2x;
                float qy = inv * inv * p0y + 2f * inv * u * p1y + u * u * p2y;
                out[k][0] = (qx - 54.0f) / 27.5f;
                out[k][1] = (qy - 51.5f) / 27.5f;
                k++;
            }
        }
        return out;
    }

    /** Twice the signed area in Y-down 2D screen coordinates. Positive = front-facing CCW contour. */
    private static float signedArea2D(float[] x, float[] y, int n) {
        float sum = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            sum += (x[j] - x[i]) * (y[j] + y[i]);
        }
        return sum;
    }

    private static float[] normalize(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return l > 0f ? new float[]{v[0] / l, v[1] / l, v[2] / l} : v;
    }

    private static int shiftHue(int c, float deg, float satMul, float valMul) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[0] = (hsv[0] + deg + 360f) % 360f;
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * satMul));
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] * valMul));
        return Color.HSVToColor(hsv);
    }

    private static int darken(int c, float factor) {
        return Color.rgb(
                Math.max(0, Math.round(Color.red(c) * factor)),
                Math.max(0, Math.round(Color.green(c) * factor)),
                Math.max(0, Math.round(Color.blue(c) * factor)));
    }

    private static int lerpColor(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}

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

import java.util.Arrays;

import dev.onyx.ui.OnyxTheme;

/**
 * Real-time 60 fps extruded 3D rotating Split Dual Prism logo for the second screen
 * (shown when hovering dock icons or standing by on Prism Home).
 *
 * Uses the exact rounded Split Dual Prism logo silhouette (two symmetrical upright
 * prism halves separated by a clean vertical channel), extruded into solid 3D slabs
 * with mathematically verified outward normals, 2D screen-space signed-area culling,
 * per-half & per-wall depth sorting (zero side-view artifacts at any angle), and a
 * live breathing multi-stop gradient synced to the user's selected Accent color.
 */
final class Prism3DView extends View {
    private static final int CORNER_STEPS = 6;
    private static final float HALF_DEPTH = 0.24f;
    private static final float[] LIGHT_DIR = normalize(new float[]{0.42f, -0.55f, 0.72f});
    private static final float[] RIM_DIR   = normalize(new float[]{-0.62f, 0.28f, 0.73f});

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

    /** One extruded 3D prism half (front contour, back contour, side-wall quad normals). */
    private static final class Half {
        final int n;
        final float[] bx, by;          // 2D contour points (CCW in Y-down screen space)
        final float[] nx2, ny2;        // outward 2D unit normals for each side-wall edge i -> (i+1)%n
        final float cx, cy;            // 2D centroid for half-to-half depth sorting
        // Per-frame transformed & projected scratch arrays (zero allocations in onDraw)
        final float[] fx, fy, fz;      // front vertices in camera space
        final float[] kx, ky, kz;      // back vertices in camera space
        final float[] fsx, fsy;        // projected front 2D
        final float[] ksx, ksy;        // projected back 2D
        final float[] wallDepth;
        final Integer[] wallOrder;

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

            // Compute guaranteed outward 2D unit normal for each edge
            this.nx2 = new float[n];
            this.ny2 = new float[n];
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float ex = bx[j] - bx[i];
                float ey = by[j] - by[i];
                float len = (float) Math.hypot(ex, ey);
                float nx = len > 1e-5f ? ey / len : 0f;
                float ny = len > 1e-5f ? -ex / len : 0f;
                // Ensure normal points AWAY from the half's centroid
                float mx = (bx[i] + bx[j]) * 0.5f - cx;
                float my = (by[i] + by[j]) * 0.5f - cy;
                if (nx * mx + ny * my < 0f) {
                    nx = -nx;
                    ny = -ny;
                }
                nx2[i] = nx;
                ny2[i] = ny;
            }

            fx = new float[n]; fy = new float[n]; fz = new float[n];
            kx = new float[n]; ky = new float[n]; kz = new float[n];
            fsx = new float[n]; fsy = new float[n];
            ksx = new float[n]; ksy = new float[n];
            wallDepth = new float[n];
            wallOrder = new Integer[n];
            for (int i = 0; i < n; i++) wallOrder[i] = i;
        }
    }

    private final SwitchBottomPalette pal;
    private final Half leftHalf = new Half(LEFT_LOGO_PTS, LEFT_LOGO_RAD);
    private final Half rightHalf = new Half(RIGHT_LOGO_PTS, RIGHT_LOGO_RAD);

    private final int accentBase, accentBright, accentDeep, accentLight;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private boolean animating = false;
    private long startMs = SystemClock.uptimeMillis();
    private float baseAngleY = 0.32f;

    Prism3DView(Context c, SwitchBottomPalette pal) {
        super(c);
        this.pal = pal;
        this.accentBase = OnyxTheme.focusBase(c);
        this.accentBright = OnyxTheme.focusBright(c);
        this.accentDeep = darken(accentBase, pal.dark ? 0.38f : 0.52f);
        this.accentLight = lerpColor(accentBright, 0xFFFFFFFF, 0.35f);

        fillPaint.setStyle(Paint.Style.FILL);
        wallPaint.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeJoin(Paint.Join.ROUND);
        edgePaint.setStrokeCap(Paint.Cap.ROUND);
        edgePaint.setStrokeWidth(Math.max(1.4f, c.getResources().getDisplayMetrics().density * 1.15f));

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
        // Smooth breathing curve in [0..1]
        float breathe = animating ? 0.5f + 0.5f * (float) Math.sin(t * 2.1f) : 0.5f;

        // Breathing ambient radial aura behind the 3D prism
        float glowR = Math.max(1f, Math.min(w, h) * (0.42f + breathe * 0.06f));
        int glowAlpha = Math.round((pal.dark ? 0x36 : 0x22) + breathe * (pal.dark ? 0x22 : 0x16));
        int glowCol = (glowAlpha << 24) | (lerpColor(accentBase, accentBright, breathe) & 0x00FFFFFF);
        glowPaint.setShader(new RadialGradient(w * 0.5f, h * 0.52f, glowR, glowCol, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);

        float angleY = baseAngleY + (animating ? t * 0.72f : 0f);
        float angleX = 0.22f + (animating ? (float) Math.sin(t * 0.90f) * 0.13f : 0f);
        float bobY   = animating ? (float) Math.sin(t * 1.40f) * Math.min(w, h) * 0.016f : 0f;

        float cy = (float) Math.cos(angleY), sy = (float) Math.sin(angleY);
        float cx = (float) Math.cos(angleX), sx = (float) Math.sin(angleX);

        float scale = Math.min(w, h) * 0.265f;
        float camDist = 4.6f;
        float midX = w * 0.5f;
        float midY = h * 0.5f + bobY;

        // Transform & project both halves
        float leftZ  = projectHalf(leftHalf,  cy, sy, cx, sx, scale, camDist, midX, midY);
        float rightZ = projectHalf(rightHalf, cy, sy, cx, sx, scale, camDist, midX, midY);

        // Breathing gradient stops derived from the user's selected accent color
        int gTop = lerpColor(accentBright, accentLight, 0.25f + breathe * 0.55f);
        int gMid = lerpColor(accentBase, accentBright, breathe * 0.55f);
        int gBot = lerpColor(accentDeep, accentBase, 0.25f + breathe * 0.35f);

        // Draw farther prism half first, closer prism half second (zero overlap glitches on side views)
        if (leftZ <= rightZ) {
            drawHalf(canvas, leftHalf,  cy, sy, cx, sx, gTop, gMid, gBot, breathe);
            drawHalf(canvas, rightHalf, cy, sy, cx, sx, gTop, gMid, gBot, breathe);
        } else {
            drawHalf(canvas, rightHalf, cy, sy, cx, sx, gTop, gMid, gBot, breathe);
            drawHalf(canvas, leftHalf,  cy, sy, cx, sx, gTop, gMid, gBot, breathe);
        }

        if (animating && isAttachedToWindow() && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    private static float projectHalf(Half h, float cy, float sy, float cx, float sx,
                                     float scale, float camDist, float midX, float midY) {
        for (int i = 0; i < h.n; i++) {
            float vx = h.bx[i], vy = h.by[i];

            // Front face (+HALF_DEPTH)
            float x1 = vx * cy + HALF_DEPTH * sy;
            float z1 = -vx * sy + HALF_DEPTH * cy;
            float y2 = vy * cx - z1 * sx;
            float z2 = vy * sx + z1 * cx;
            h.fx[i] = x1; h.fy[i] = y2; h.fz[i] = z2;
            float pf = camDist / (camDist - z2);
            h.fsx[i] = midX + x1 * scale * pf;
            h.fsy[i] = midY + y2 * scale * pf;

            // Back face (-HALF_DEPTH)
            float bx1 = vx * cy - HALF_DEPTH * sy;
            float bz1 = -vx * sy - HALF_DEPTH * cy;
            float by2 = vy * cx - bz1 * sx;
            float bz2 = vy * sx + bz1 * cx;
            h.kx[i] = bx1; h.ky[i] = by2; h.kz[i] = bz2;
            float pk = camDist / (camDist - bz2);
            h.ksx[i] = midX + bx1 * scale * pk;
            h.ksy[i] = midY + by2 * scale * pk;
        }

        // Rotated center Z of this half for left-vs-right sorting
        float cz1 = -h.cx * sy;
        return h.cy * sx + cz1 * cx;
    }

    private void drawHalf(Canvas canvas, Half h, float cy, float sy, float cx, float sx,
                          int gTop, int gMid, int gBot, float breathe) {
        // Rotate front cap normal (0, 0, +1) into camera space
        float fnx = sy;
        float fny = -cy * sx;
        float fnz = cy * cx;

        // 2D screen-space signed area of the front cap determines exact perspective visibility
        float frontArea = signedArea2D(h.fsx, h.fsy, h.n);
        boolean frontVisible = frontArea > 0f;

        // 1. Compute depth & sort all side walls back-to-front
        for (int i = 0; i < h.n; i++) {
            int j = (i + 1) % h.n;
            h.wallDepth[i] = (h.fz[i] + h.fz[j] + h.kz[i] + h.kz[j]) * 0.25f;
        }
        Arrays.sort(h.wallOrder, (a, b) -> Float.compare(h.wallDepth[a], h.wallDepth[b]));

        // 2. Draw visible side-wall extrusion quads (culled by rotated outward normal & 2D quad area)
        for (int k = 0; k < h.n; k++) {
            int i = h.wallOrder[k];
            int j = (i + 1) % h.n;

            // Rotate outward 2D edge normal (nx2, ny2, 0) into camera space
            float wnx1 = h.nx2[i] * cy;
            float wnz1 = -h.nx2[i] * sy;
            float wny2 = h.ny2[i] * cx - wnz1 * sx;
            float wnz2 = h.ny2[i] * sx + wnz1 * cx;

            // Perspective-exact visibility: check view vector from quad center to camera (0, 0, camDist)
            float qx = (h.fx[i] + h.fx[j] + h.kx[i] + h.kx[j]) * 0.25f;
            float qy = (h.fy[i] + h.fy[j] + h.ky[i] + h.ky[j]) * 0.25f;
            float qz = h.wallDepth[i];
            float vx = -qx, vy = -qy, vz = 4.6f - qz;
            if (wnx1 * vx + wny2 * vy + wnz2 * vz <= 0f) continue;

            // Lighting on side wall
            float diff = Math.max(0f, wnx1 * LIGHT_DIR[0] + wny2 * LIGHT_DIR[1] + wnz2 * LIGHT_DIR[2]);
            float rim  = Math.max(0f, wnx1 * RIM_DIR[0] + wny2 * RIM_DIR[1] + wnz2 * RIM_DIR[2]);
            float shade = Math.min(1f, 0.22f + diff * 0.62f + rim * 0.24f);

            float hx = LIGHT_DIR[0], hy = LIGHT_DIR[1], hz = LIGHT_DIR[2] + 1f;
            float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
            float spec = (float) Math.pow(Math.max(0f, (wnx1 * hx + wny2 * hy + wnz2 * hz) / hl), 16.0);

            int col = lerpColor(gBot, gMid, Math.min(1f, shade * 1.15f));
            col = lerpColor(col, gTop, Math.max(0f, (shade - 0.50f) * 1.15f));
            if (spec > 0.02f) col = lerpColor(col, 0xFFFFFFFF, Math.min(0.65f, spec * 0.75f));

            path.reset();
            path.moveTo(h.fsx[i], h.fsy[i]);
            path.lineTo(h.fsx[j], h.fsy[j]);
            path.lineTo(h.ksx[j], h.ksy[j]);
            path.lineTo(h.ksx[i], h.ksy[i]);
            path.close();

            wallPaint.setColor(0xFF000000 | (col & 0x00FFFFFF));
            canvas.drawPath(path, wallPaint);
        }

        // 3. Draw the viewer-facing cap (front or back) with a live breathing diagonal gradient
        float[] capX = frontVisible ? h.fsx : h.ksx;
        float[] capY = frontVisible ? h.fsy : h.ksy;
        float cnx = frontVisible ? fnx : -fnx;
        float cny = frontVisible ? fny : -fny;
        float cnz = frontVisible ? fnz : -fnz;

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

        float diff = Math.max(0f, cnx * LIGHT_DIR[0] + cny * LIGHT_DIR[1] + cnz * LIGHT_DIR[2]);
        float rim  = Math.max(0f, cnx * RIM_DIR[0] + cny * RIM_DIR[1] + cnz * RIM_DIR[2]);
        float lit  = Math.min(1f, 0.36f + diff * 0.56f + rim * 0.18f);

        float hx = LIGHT_DIR[0], hy = LIGHT_DIR[1], hz = LIGHT_DIR[2] + 1f;
        float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
        float spec = (float) Math.pow(Math.max(0f, (cnx * hx + cny * hy + cnz * hz) / hl), 14.0);

        int c0 = lerpColor(gBot, gTop, Math.min(1f, lit + 0.18f));
        int c1 = lerpColor(gBot, gMid, Math.min(1f, lit + 0.05f));
        int c2 = lerpColor(accentDeep, gBot, Math.min(1f, 0.35f + lit * 0.55f));
        if (spec > 0.02f) {
            c0 = lerpColor(c0, 0xFFFFFFFF, Math.min(0.68f, spec * 0.80f));
            c1 = lerpColor(c1, 0xFFFFFFFF, Math.min(0.32f, spec * 0.40f));
        }

        if (maxX - minX < 1f) maxX = minX + 1f;
        if (maxY - minY < 1f) maxY = minY + 1f;
        fillPaint.setShader(new LinearGradient(
                minX, minY, maxX, maxY,
                new int[]{0xFF000000 | (c0 & 0x00FFFFFF), 0xFF000000 | (c1 & 0x00FFFFFF), 0xFF000000 | (c2 & 0x00FFFFFF)},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(path, fillPaint);

        // Crisp breathing luminous rim highlight on the visible cap edge
        int edgeAlpha = Math.round((pal.dark ? 0x98 : 0x78) + breathe * 0x44);
        edgePaint.setColor((edgeAlpha << 24) | (lerpColor(gTop, 0xFFFFFFFF, 0.35f + breathe * 0.35f) & 0x00FFFFFF));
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
        // Center of the 108x108 mark is (54.0, 51.5), half-extent ~27.5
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

    /** Twice the signed area in Y-down 2D screen coordinates. Positive = facing viewer. */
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

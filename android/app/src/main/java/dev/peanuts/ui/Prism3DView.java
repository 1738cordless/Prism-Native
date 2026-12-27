package dev.peanuts.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Arrays;

import dev.onyx.ui.OnyxTheme;

/**
 * Real-time 60 fps 3D rotating Split Dual Prism crystal model for the second screen
 * (shown when hovering dock icons or standing by on Prism Home).
 * Tinted dynamically in the user's selected Accent color with perspective projection,
 * per-facet diffuse + specular lighting, crisp crystal edge highlights, and a soft
 * ambient glow underneath — zero OpenGL overhead, automatically pauses when hidden.
 */
final class Prism3DView extends View {
    private static final float[][] BASE_VERTS;
    private static final int[][] FACES;
    private static final float[] LIGHT_DIR = normalize(new float[]{0.38f, -0.58f, 0.72f});
    private static final float[] RIM_DIR   = normalize(new float[]{-0.65f, 0.25f, 0.71f});

    static {
        // Two upright beveled triangular-trapezoid prism halves matching our Split Dual Prism mark:
        // Left half: x in [-0.95..-0.12], Right half: x in [0.12..0.95], y in [-0.95..0.95], z in [-0.36..0.36]
        float zf = 0.34f, zb = -0.34f;
        float[][] left2D = {
                {-0.12f, -0.96f}, // 0 top-inner
                {-0.96f,  0.76f}, // 1 bottom-outer-upper
                {-0.82f,  0.96f}, // 2 bottom-outer-lower
                {-0.12f,  0.96f}  // 3 bottom-inner
        };
        float[][] right2D = {
                { 0.12f, -0.96f}, // 0 top-inner
                { 0.12f,  0.96f}, // 1 bottom-inner
                { 0.82f,  0.96f}, // 2 bottom-outer-lower
                { 0.96f,  0.76f}  // 3 bottom-outer-upper
        };

        BASE_VERTS = new float[16][3];
        // Left half: 0..3 front, 4..7 back
        for (int i = 0; i < 4; i++) {
            BASE_VERTS[i]     = new float[]{left2D[i][0], left2D[i][1], zf};
            BASE_VERTS[4 + i] = new float[]{left2D[i][0], left2D[i][1], zb};
        }
        // Right half: 8..11 front, 12..15 back
        for (int i = 0; i < 4; i++) {
            BASE_VERTS[8 + i]  = new float[]{right2D[i][0], right2D[i][1], zf};
            BASE_VERTS[12 + i] = new float[]{right2D[i][0], right2D[i][1], zb};
        }

        // 12 outward-wound quad faces (6 per prism half: front, back, 4 side facets)
        FACES = new int[][] {
                // Left half
                {0, 1, 2, 3},       // front
                {7, 6, 5, 4},       // back
                {0, 4, 5, 1},       // outer slope
                {1, 5, 6, 2},       // outer bevel
                {2, 6, 7, 3},       // bottom
                {3, 7, 4, 0},       // inner split face
                // Right half
                {8, 9, 10, 11},     // front
                {15, 14, 13, 12},   // back
                {8, 12, 13, 9},     // inner split face
                {9, 13, 14, 10},    // bottom
                {10, 14, 15, 11},   // outer bevel
                {11, 15, 12, 8}     // outer slope
        };
    }

    private final SwitchBottomPalette pal;
    private final int baseCol, brightCol, deepCol;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[][] rot = new float[16][3];
    private final float[] sx = new float[16];
    private final float[] sy = new float[16];
    private final Integer[] order = new Integer[FACES.length];
    private final float[] faceDepth = new float[FACES.length];
    private final float[] faceDiffuse = new float[FACES.length];
    private final float[] faceSpec = new float[FACES.length];

    private boolean animating = false;
    private long startMs = SystemClock.uptimeMillis();
    private float lastAngleY = 0.35f;

    Prism3DView(Context c, SwitchBottomPalette pal) {
        super(c);
        this.pal = pal;
        this.baseCol = OnyxTheme.focusBase(c);
        this.brightCol = OnyxTheme.focusBright(c);
        this.deepCol = darken(baseCol, pal.dark ? 0.45f : 0.62f);

        fillPaint.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeJoin(Paint.Join.ROUND);
        edgePaint.setStrokeCap(Paint.Cap.ROUND);
        edgePaint.setStrokeWidth(Math.max(1.5f, c.getResources().getDisplayMetrics().density * 1.15f));

        for (int i = 0; i < FACES.length; i++) order[i] = i;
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

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        float r = Math.min(w, h) * 0.44f;
        int glowCenter = ( (pal.dark ? 0x44 : 0x2C) << 24 ) | (baseCol & 0x00FFFFFF);
        int glowEdge   = 0x00000000;
        glowPaint.setShader(new RadialGradient(w * 0.5f, h * 0.52f, Math.max(1f, r), glowCenter, glowEdge, Shader.TileMode.CLAMP));
    }

    @Override protected void onDetachedFromWindow() {
        animating = false;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Ambient radial accent aura behind the 3D crystal
        canvas.drawRect(0, 0, w, h, glowPaint);

        float t = animating ? (SystemClock.uptimeMillis() - startMs) * 0.001f : 0f;
        float angleY = lastAngleY + (animating ? t * 0.72f : 0f);
        float angleX = 0.24f + (animating ? (float) Math.sin(t * 0.95f) * 0.14f : 0f);
        float bobY   = animating ? (float) Math.sin(t * 1.45f) * Math.min(w, h) * 0.018f : 0f;

        float cy = (float) Math.cos(angleY), syA = (float) Math.sin(angleY);
        float cx = (float) Math.cos(angleX), sxA = (float) Math.sin(angleX);

        float scale = Math.min(w, h) * 0.245f;
        float camDist = 4.2f;
        float midX = w * 0.5f;
        float midY = h * 0.5f + bobY;

        // Rotate and project all 16 vertices
        for (int i = 0; i < BASE_VERTS.length; i++) {
            float vx = BASE_VERTS[i][0];
            float vy = BASE_VERTS[i][1];
            float vz = BASE_VERTS[i][2];
            // Rotate around Y
            float x1 = vx * cy + vz * syA;
            float z1 = -vx * syA + vz * cy;
            // Rotate around X
            float y2 = vy * cx - z1 * sxA;
            float z2 = vy * sxA + z1 * cx;

            rot[i][0] = x1;
            rot[i][1] = y2;
            rot[i][2] = z2;

            float persp = camDist / (camDist - z2);
            sx[i] = midX + x1 * scale * persp;
            sy[i] = midY + y2 * scale * persp;
        }

        // Compute depth and lighting for each face
        for (int f = 0; f < FACES.length; f++) {
            int[] idx = FACES[f];
            float[] v0 = rot[idx[0]], v1 = rot[idx[1]], v2 = rot[idx[2]], v3 = rot[idx[3]];
            faceDepth[f] = (v0[2] + v1[2] + v2[2] + v3[2]) * 0.25f;

            float ax = v1[0] - v0[0], ay = v1[1] - v0[1], az = v1[2] - v0[2];
            float bx = v2[0] - v0[0], by = v2[1] - v0[1], bz = v2[2] - v0[2];
            float nx = ay * bz - az * by;
            float ny = az * bx - ax * bz;
            float nz = ax * by - ay * bx;
            float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nl > 1e-5f) { nx /= nl; ny /= nl; nz /= nl; }

            // Back-face cull in camera space (viewer sits along +Z)
            if (nz < -0.15f) {
                faceDiffuse[f] = -1f;
                faceSpec[f] = 0f;
            } else {
                float diff = Math.max(0f, nx * LIGHT_DIR[0] + ny * LIGHT_DIR[1] + nz * LIGHT_DIR[2]);
                float rim  = Math.max(0f, nx * RIM_DIR[0] + ny * RIM_DIR[1] + nz * RIM_DIR[2]);
                faceDiffuse[f] = Math.min(1f, 0.28f + diff * 0.62f + rim * 0.22f);
                // Half-vector specular highlight for glass/crystal sheen
                float hx = LIGHT_DIR[0], hy = LIGHT_DIR[1], hz = LIGHT_DIR[2] + 1f;
                float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
                float ndh = Math.max(0f, (nx * hx + ny * hy + nz * hz) / hl);
                faceSpec[f] = (float) Math.pow(ndh, 14.0);
            }
        }

        // Painter's sort back-to-front
        Arrays.sort(order, (a, b) -> Float.compare(faceDepth[a], faceDepth[b]));

        int edgeCol = ( (pal.dark ? 0xAA : 0x88) << 24 ) | (brightCol & 0x00FFFFFF);
        edgePaint.setColor(edgeCol);

        for (int k = 0; k < order.length; k++) {
            int f = order[k];
            if (faceDiffuse[f] < 0f) continue;
            int[] idx = FACES[f];
            path.reset();
            path.moveTo(sx[idx[0]], sy[idx[0]]);
            path.lineTo(sx[idx[1]], sy[idx[1]]);
            path.lineTo(sx[idx[2]], sy[idx[2]]);
            path.lineTo(sx[idx[3]], sy[idx[3]]);
            path.close();

            int shaded = lerpColor(deepCol, baseCol, Math.min(1f, faceDiffuse[f] * 1.15f));
            shaded = lerpColor(shaded, brightCol, Math.max(0f, (faceDiffuse[f] - 0.55f) * 1.1f));
            if (faceSpec[f] > 0.02f) {
                shaded = lerpColor(shaded, 0xFFFFFFFF, Math.min(0.75f, faceSpec[f] * 0.85f));
            }
            fillPaint.setColor(0xF0000000 | (shaded & 0x00FFFFFF));
            canvas.drawPath(path, fillPaint);
            canvas.drawPath(path, edgePaint);
        }

        if (animating && isAttachedToWindow() && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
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

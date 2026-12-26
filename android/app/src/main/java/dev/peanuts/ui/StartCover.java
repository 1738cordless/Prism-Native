package dev.peanuts.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxTheme;
import dev.peanuts.smooth.Smooth;
import dev.peanuts.smooth.SmoothItems;

/**
 * Smooth Experience's per-game launch splash & transition screen (SmoothItems.START_LOG):
 * - Full-bleed blurred ambient backdrop generated directly from the launching game's own cover art (no bananas)
 * - Crisp centered square game cover art with subtle breathing motion & Morisawa Switch title
 * - Minimal bottom-right Switch cyan arc loading indicator
 * - Silky cross-fade + gentle zoom reveal transition when the game presents its first frame, then cleanly removed
 *   from the window so zero view overhead remains during gameplay.
 * - On startup failure ("CRASH sig=" or "FATAL"), displays a clean error card with Share log and Close.
 */
public final class StartCover extends FrameLayout implements Choreographer.FrameCallback {
    private static final PathInterpolator EASE = new PathInterpolator(0.45f, 0f, 0.55f, 1f);
    private static final PathInterpolator REVEAL_EASE = new PathInterpolator(0.22f, 0.85f, 0.30f, 1f);
    private static final long BREATH_MS = 1450;
    private static final float BREATH = 0.018f;
    private static final int FADE_MS = 480, FAST_POLL_MS = 220;

    private static StartCover shown;   // this process's (one game screen at a time)
    private static FrameLayout root;
    private static int rootAt;
    private static Runnable close;
    private static boolean leaving;

    private final Activity a;
    private final ImageView backdropView;
    private final ImageView logoView;
    private final LinearLayout fallbackCenter;
    private final View heroArt;
    private final LinearLayout col;
    private final LinearLayout loadingRow;
    private final SwitchCyanLoopView loadingLoop;
    private LinearLayout card;
    private View first;   // the card's Share log
    private boolean posted;

    /** Where the start's cover came from and when (LaunchLift), and where it rests here, measured once laid out */
    static final class Lift {
        final long at;
        final LaunchPose.From from;
        final int screenW, screenH;
        float restX, restY, restSize, restRadius;
        boolean measured;

        Lift(long at, LaunchPose.From from, int screenW, int screenH) { this.at = at; this.from = from; this.screenW = screenW; this.screenH = screenH; }
    }

    /**
     * GameActivity.start: the per-game cover over the game, at index at of root (under the paused view and the in-game menu, which stay reachable), with the
     * log's view gone; nothing while Smooth Experience's start screen is off, for a preparation boot (ShaderCapture has its own cover), or when it is up already.
     */
    public static void add(Activity act, FrameLayout into, int at, View log, Runnable end) {
        if (shown != null && shown.a == act) return;
        if (!Smooth.hides(act, SmoothItems.START_LOG) || dev.peanuts.build.ShaderCapture.active(act)) return;
        root = into; rootAt = at; close = end; leaving = false;
        Motion.refresh(act);
        shown = new StartCover(act, act.getIntent().getStringExtra("title_id"), act.getIntent().getStringExtra("name"), Motion.on() ? LaunchLift.from(act.getIntent()) : null, false, true);
        into.addView(shown, Math.min(at, into.getChildCount()), new FrameLayout.LayoutParams(-1, -1));
        log.setVisibility(View.GONE);
        GameScreen.refresh();
    }

    /** LaunchLift: the start screen as Home's layer, the cover coming out of Home's grid by LaunchPose from the time at; marks: Smooth Experience's start screen comes after it (else only the cover moves) */
    static StartCover layer(Activity home, String titleId, String name, Lift lift, boolean marks) {
        return new StartCover(home, titleId, name, lift, true, marks);
    }

    /**
     * GameActivity.tail: keeps the log view hidden (unless Show the log over the game is on); smoothly transitions out on the first rendered frame;
     * shows the failure card if the game crashes or stops.
     */
    public static void tail(Activity act, View log, boolean drawing, boolean failed, boolean showLog) {
        if (root == null || !Smooth.hides(act, SmoothItems.START_LOG)) return;
        if (!showLog) log.setVisibility(View.GONE);
        if (failed) {
            if (shown == null || shown.a != act) {   // after the first frame: the card over the game's last picture
                shown = new StartCover(act, act.getIntent().getStringExtra("title_id"), act.getIntent().getStringExtra("name"), null, false, true);
                root.addView(shown, Math.min(rootAt, root.getChildCount()), new FrameLayout.LayoutParams(-1, -1));
            }
            shown.animate().cancel();
            shown.setAlpha(1f);
            shown.setScaleX(1f);
            shown.setScaleY(1f);
            leaving = false;
            shown.failed(drawing);
        } else if (drawing && shown != null && !leaving) {
            leaving = true;
            StartCover s = shown;
            s.setAnimating(false);
            long dur = Motion.on() ? FADE_MS : 0;
            if (dur > 0) {
                s.col.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(dur * 3 / 4).setInterpolator(REVEAL_EASE).start();
                s.loadingRow.animate().alpha(0f).setDuration(dur / 2).setInterpolator(REVEAL_EASE).start();
                s.backdropView.animate().scaleX(1.08f).scaleY(1.08f).setDuration(dur).setInterpolator(REVEAL_EASE).start();
            }
            s.animate().alpha(0f).setDuration(dur).setInterpolator(REVEAL_EASE).withEndAction(() -> {
                s.setVisibility(View.GONE);
                if (s.getParent() == root) root.removeView(s);
                if (shown == s) shown = null;
                GameScreen.refresh();
            }).start();
        }
    }

    /** Polls faster while the launch splash waits for the first frame so the transition starts right away. */
    public static int next(int ms) { return shown != null && !leaving && shown.card == null ? FAST_POLL_MS : ms; }

    /** The cover waits for the game's first frame (the bottom screen shows its start page meanwhile). */
    static boolean waiting() { return shown != null && !leaving && shown.card == null; }

    /** Controller focus routing when the error card is visible. */
    public static boolean takesPad() {
        if (shown == null || shown.card == null) return false;
        if (shown.first != null && !shown.card.hasFocus()) shown.first.requestFocus();
        return true;
    }

    private StartCover(Activity act, String titleId, String name, Lift lift, boolean home, boolean marks) {
        super(act);
        a = act;
        Motion.refresh(act);
        setClickable(true);
        setFocusable(NOT_FOCUSABLE);
        setDefaultFocusHighlightEnabled(false);
        setBackgroundColor(0xFF0A0C10);

        Bitmap icon = cover(act, titleId);
        Bitmap cachedHero = LaunchArt.loadCachedHero(act, titleId);
        Bitmap cachedLogo = LaunchArt.loadCachedLogo(act, titleId);
        Typeface swFont = OnyxTheme.switchFont(act);

        // Extract rich, vibrant per-game adaptive colors from hero or cover art
        int[] pal = extractVibrantPalette(cachedHero != null ? cachedHero : icon);
        int topCol = pal[0], midCol = pal[1], botCol = pal[2], glowCol = pal[3], barCol = pal[4];
        setBackgroundColor(botCol);

        // 1. Adaptive chromatic gradient base (shows instantly even before any image loads)
        View colorBase = new View(act);
        colorBase.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{topCol, midCol, botCol}));
        addView(colorBase, new LayoutParams(-1, -1));

        // 2. Full-bleed game wallpaper (slightly blurred) — uses scraped HD hero if available, else blurred game cover
        backdropView = new ImageView(act);
        backdropView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (cachedHero != null) {
            applyBlurredHero(backdropView, cachedHero);
            backdropView.setAlpha(0.88f);
            backdropView.setScaleX(1.06f);
            backdropView.setScaleY(1.06f);
        } else if (icon != null) {
            Bitmap blurred = makeAmbientBackdrop(icon);
            backdropView.setImageBitmap(blurred != null ? blurred : icon);
            backdropView.setAlpha(0.72f);
            backdropView.setScaleX(1.08f);
            backdropView.setScaleY(1.08f);
        } else {
            backdropView.setAlpha(0f);
        }
        addView(backdropView, new LayoutParams(-1, -1));

        // 3. Soft radial center glow + cinematic vignette scrim so logo & bottom-right loading bar pop cleanly
        View glowView = new View(act);
        GradientDrawable glow = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{glowCol, glowCol & 0x00FFFFFF});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0.5f, 0.46f);
        glow.setGradientRadius(PUi.dp(act, 360));
        glowView.setBackground(glow);
        addView(glowView, new LayoutParams(-1, -1));

        View scrim = new View(act);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x48080A10, 0x38080A10, 0xA8080A10}));
        addView(scrim, new LayoutParams(-1, -1));

        // 4. Centered game logo / marquee art (or clean Switch typographic wordmark when no transparent logo exists)
        col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        int pad = PUi.dp(act, 24);
        col.setPadding(pad, pad, pad, pad);

        FrameLayout centerWrap = new FrameLayout(act);
        centerWrap.setClipChildren(false);

        logoView = new ImageView(act);
        logoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoView.setAdjustViewBounds(true);
        logoView.setMaxWidth(PUi.dp(act, 420));
        logoView.setMaxHeight(PUi.dp(act, 175));
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(
                PUi.dp(act, 400), PUi.dp(act, 168), Gravity.CENTER);
        centerWrap.addView(logoView, logoLp);

        fallbackCenter = new LinearLayout(act);
        fallbackCenter.setOrientation(LinearLayout.VERTICAL);
        fallbackCenter.setGravity(Gravity.CENTER_HORIZONTAL);
        fallbackCenter.setClipChildren(false);
        fallbackCenter.setClipToPadding(false);

        // Clean borderless typographic marquee while transparent logo.png is being fetched (no square cover box, no underline)
        String cleanTitle = (name != null && !name.isEmpty() && !"null".equals(name)) ? name : "Prism Native";
        TextView titleTv = new TextView(act);
        titleTv.setText(cleanTitle);
        titleTv.setTextSize(32);
        titleTv.setTextColor(0xFFFFFFFF);
        titleTv.setTypeface(Typeface.create(swFont, Typeface.BOLD));
        titleTv.setGravity(Gravity.CENTER);
        titleTv.setMaxLines(2);
        titleTv.setShadowLayer(PUi.dp(act, 14), 0, PUi.dp(act, 3), 0xCC000000);
        fallbackCenter.addView(titleTv, new LinearLayout.LayoutParams(PUi.dp(act, 520), -2));
        centerWrap.addView(fallbackCenter, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        if (cachedLogo != null) {
            logoView.setImageBitmap(cachedLogo);
            logoView.setVisibility(View.VISIBLE);
            fallbackCenter.setVisibility(View.GONE);
        } else {
            logoView.setVisibility(View.GONE);
            fallbackCenter.setVisibility(View.VISIBLE);
        }

        heroArt = centerWrap;
        col.addView(centerWrap, new LinearLayout.LayoutParams(-2, -2));

        // Live background scrape if hero or logo is not cached yet — seamlessly cross-fades in if ready before first frame!
        if (cachedHero == null || cachedLogo == null) {
            LaunchArt.fetch(act, titleId, name, (fetchedHero, fetchedLogo) -> post(() -> {
                if (leaving || card != null || !isAttachedToWindow()) return;
                if (fetchedHero != null && cachedHero == null) {
                    applyBlurredHero(backdropView, fetchedHero);
                    backdropView.animate().alpha(0.88f).setDuration(320).setInterpolator(REVEAL_EASE).start();
                }
                if (fetchedLogo != null && cachedLogo == null) {
                    logoView.setImageBitmap(fetchedLogo);
                    logoView.setAlpha(0f);
                    logoView.setVisibility(View.VISIBLE);
                    logoView.animate().alpha(1f).setDuration(260).setInterpolator(REVEAL_EASE).start();
                    fallbackCenter.animate().alpha(0f).setDuration(200)
                            .withEndAction(() -> fallbackCenter.setVisibility(View.GONE)).start();
                }
            }));
        }

        setContentDescription((name != null ? name + ": " : "") + "starting");
        if (home) setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);   // Home's layer is only the picture; the game's start screen says it
        addView(col, new LayoutParams(-2, -2, Gravity.CENTER));

        // 5. Simple Switch breathing-cyan cyclic loop spinner in the bottom-right corner
        loadingRow = new LinearLayout(act);
        loadingRow.setOrientation(LinearLayout.HORIZONTAL);
        loadingRow.setGravity(Gravity.CENTER_VERTICAL);

        loadingLoop = new SwitchCyanLoopView(act);
        loadingRow.addView(loadingLoop, new LinearLayout.LayoutParams(PUi.dp(act, 28), PUi.dp(act, 28)));

        LayoutParams llp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        llp.setMargins(PUi.dp(act, 24), PUi.dp(act, 24), PUi.dp(act, 30), PUi.dp(act, 26));
        addView(loadingRow, llp);

        setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            LayoutParams lp = (LayoutParams) loadingRow.getLayoutParams();
            lp.rightMargin = Math.max(PUi.dp(act, 30), cut.right + PUi.dp(act, 24));
            lp.bottomMargin = Math.max(PUi.dp(act, 24), cut.bottom + PUi.dp(act, 18));
            loadingRow.setLayoutParams(lp);
            return in;
        });

        // Smooth entrance settle
        if (Motion.on()) {
            setAlpha(0f);
            animate().alpha(1f).setDuration(240).setInterpolator(REVEAL_EASE).start();
            backdropView.animate().scaleX(1.02f).scaleY(1.02f).setDuration(520).setInterpolator(REVEAL_EASE).start();
        }
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (card == null && !leaving) setAnimating(true); }
    @Override protected void onDetachedFromWindow() { setAnimating(false); super.onDetachedFromWindow(); }

    private void setAnimating(boolean on) {
        boolean run = on && Motion.on() && isAttachedToWindow();
        if (run && !posted) { posted = true; Choreographer.getInstance().postFrameCallback(this); }
        else if (!run && posted) { posted = false; Choreographer.getInstance().removeFrameCallback(this); }
        if (!run) { heroArt.setScaleX(1f); heroArt.setScaleY(1f); }
    }

    /** Gentle breathing pulse on the centerpiece + smooth breathing-cyan cyclic loop in the bottom-right. */
    @Override public void doFrame(long nowNs) {
        posted = false;
        if (card != null || leaving) return;
        long now = SystemClock.uptimeMillis();
        float p = now % (2 * BREATH_MS) / (float) BREATH_MS;
        float breath = EASE.getInterpolation(p <= 1f ? p : 2f - p);
        float s = 1f + BREATH * breath;
        heroArt.setScaleX(s);
        heroArt.setScaleY(s);
        loadingLoop.tick((now % 850L) * (360f / 850f), breath);
        posted = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** Applies a subtle, GPU-accelerated blur to the HD game wallpaper (with software fallback on Android <12). */
    private static void applyBlurredHero(ImageView iv, Bitmap hero) {
        if (Build.VERSION.SDK_INT >= 31) {
            iv.setImageBitmap(hero);
            iv.setRenderEffect(RenderEffect.createBlurEffect(10f, 10f, Shader.TileMode.CLAMP));
        } else {
            Bitmap soft = makeAmbientBackdrop(hero);
            iv.setImageBitmap(soft != null ? soft : hero);
        }
    }

    /** The start stopped: hides loading indicator and shows the calm error card with Share log and Close. */
    private void failed(boolean afterFirstFrame) {
        setAnimating(false);
        loadingRow.setVisibility(View.GONE);
        if (card != null) return;
        card = PUi.card(a);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = PUi.text(a, afterFirstFrame ? "The game stopped" : "The game stopped while starting", 18, R.color.bn_text, 700);
        t.setGravity(Gravity.CENTER);
        card.addView(t, PUi.wrap());
        TextView l = PUi.small(a, "Share log sends what happened, so it can be looked into.");
        l.setGravity(Gravity.CENTER);
        PUi.add(card, l, 6, PUi.wrap());
        View share = PUi.button(a, "Share log", PUi.Kind.PRIMARY, Feel.button(v -> share(a)));
        View shut = PUi.button(a, "Close", PUi.Kind.TONAL, Feel.button(v -> { if (close != null) close.run(); }));
        focusLook(share);
        focusLook(shut);
        LinearLayout row = PUi.pair(a, share, shut);
        PUi.add(card, row, 14);
        card.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(PUi.dp(a, 420), -2);
        cp.topMargin = PUi.dp(a, 18);
        col.addView(card, cp);
        first = share;
        share.requestFocus();
    }

    /** Controller focus ring for error card buttons. */
    private static void focusLook(View b) {
        Context c = b.getContext();
        GradientDrawable outer = new GradientDrawable();
        outer.setColor((c.getColor(R.color.bn_accent) & 0x00FFFFFF) | 0x26000000);
        outer.setStroke(PUi.dp(c, 3), 0xFFFFFFFF);
        outer.setCornerRadius(PUi.dp(c, 14));
        GradientDrawable inner = new GradientDrawable();
        inner.setStroke(PUi.dp(c, 2), 0xFF1B1208);
        inner.setCornerRadius(PUi.dp(c, 12));
        android.graphics.drawable.LayerDrawable frame = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {outer, inner});
        frame.setLayerInset(1, PUi.dp(c, 3), PUi.dp(c, 3), PUi.dp(c, 3), PUi.dp(c, 3));
        b.setDefaultFocusHighlightEnabled(false);
        b.setOnFocusChangeListener((v, has) -> v.setForeground(has ? FocusFrame.at(v, frame) : null));
    }

    private static void share(Activity a) {
        File log = BuildLogUi.newestRunLog(a, a.getIntent().getStringExtra("title_id"));
        if (log == null) { android.widget.Toast.makeText(a, "No log of this game yet.", android.widget.Toast.LENGTH_SHORT).show(); return; }
        Uri uri = Uri.parse("content://" + a.getPackageName() + ".logs/" + Uri.encode(log.getName()));
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "nxnative log " + log.getName());
        send.setClipData(ClipData.newRawUri(log.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { a.startActivity(Intent.createChooser(send, "Share " + log.getName())); }
        catch (RuntimeException e) { android.widget.Toast.makeText(a, "The log could not be shared from here. Settings › Help › Share log sends it.", android.widget.Toast.LENGTH_LONG).show(); }
    }

    private static Bitmap cover(Context c, String titleId) {
        if (titleId == null || titleId.isEmpty() || "null".equals(titleId)) return null;
        File f = new File(c.getFilesDir(), "icons/" + titleId + ".png");
        if (!f.isFile()) return null;
        int target = Math.round(352 * c.getResources().getDisplayMetrics().density);
        BitmapFactory.Options b = new BitmapFactory.Options(); b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), b);
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 1;
        while (o.inSampleSize < 16 && b.outWidth / (o.inSampleSize * 2) >= target && b.outHeight / (o.inSampleSize * 2) >= target) o.inSampleSize *= 2;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /**
     * Extracts a rich 5-color adaptive palette {top, mid, bottom, radialGlow, spinnerAccent} from the game's cover art
     * using 18-bucket HSV hue voting so vibrant signature colors pop cleanly instead of averaging into muddy gray.
     */
    private static int[] extractVibrantPalette(Bitmap src) {
        // Fallback: luminous Switch sapphire-cyan palette when a game has no cover art yet
        int[] fallback = { 0xFF12365E, 0xFF0E2344, 0xFF081426, 0x6600C8E8, 0xFF00D8F0 };
        if (src == null) return fallback;
        try {
            Bitmap small = Bitmap.createScaledBitmap(src, 32, 32, true);
            int[] pix = new int[32 * 32];
            small.getPixels(pix, 0, 32, 0, 0, 32, 32);
            if (small != src) small.recycle();

            final int B = 18;
            float[] score = new float[B], hueSum = new float[B], satSum = new float[B], valSum = new float[B];
            float[] hsv = new float[3];
            for (int c : pix) {
                Color.colorToHSV(c, hsv);
                float h = hsv[0], s = hsv[1], v = hsv[2];
                if (s < 0.20f || v < 0.16f) continue;
                int bi = ((int) (h / 20f)) % B;
                float w = s * s * (0.35f + 0.65f * v);
                score[bi] += w;
                hueSum[bi] += h * w;
                satSum[bi] += s * w;
                valSum[bi] += v * w;
            }
            int best = -1;
            for (int i = 0; i < B; i++) if (score[i] > 0.5f && (best < 0 || score[i] > score[best])) best = i;
            if (best < 0) return fallback;

            float h1 = hueSum[best] / score[best];
            float s1 = Math.max(0.56f, Math.min(0.84f, (satSum[best] / score[best]) * 1.15f));

            // Pick a distinct secondary hue at least 35 degrees away for a lush dual-tone ambient gradient
            int second = -1;
            for (int i = 0; i < B; i++) {
                if (score[i] <= 0.3f) continue;
                float h = hueSum[i] / score[i];
                float diff = Math.abs(h - h1);
                if (diff > 180f) diff = 360f - diff;
                if (diff >= 35f && (second < 0 || score[i] > score[second])) second = i;
            }
            float h2 = second >= 0 ? (hueSum[second] / score[second]) : ((h1 + 32f) % 360f);
            float s2 = second >= 0 ? Math.max(0.50f, Math.min(0.78f, satSum[second] / score[second])) : Math.max(0.48f, s1 * 0.88f);

            int top = Color.HSVToColor(new float[]{ h1, Math.min(0.76f, s1), 0.42f });
            int mid = Color.HSVToColor(new float[]{ h2, Math.min(0.72f, s2), 0.27f });
            int bot = Color.HSVToColor(new float[]{ h1, Math.min(0.72f, s1 * 0.90f), 0.13f });
            int glow = Color.HSVToColor(0x6E, new float[]{ h1, Math.min(0.86f, s1 + 0.08f), 0.88f });
            int spin = Color.HSVToColor(new float[]{ h1, Math.min(0.82f, s1), 1.0f });
            return new int[]{ top, mid, bot, glow, spin };
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    /** Fast 3-pass separable box blur on a 36x36 downscale of the game's cover art (<2 ms) for a lush, completely textless ambient backdrop. */
    private static Bitmap makeAmbientBackdrop(Bitmap src) {
        try {
            final int w = 36, h = 36, rad = 5;
            Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
            int[] pix = new int[w * h];
            int[] tmp = new int[w * h];
            small.getPixels(pix, 0, w, 0, 0, w, h);
            int span = rad * 2 + 1;
            for (int pass = 0; pass < 3; pass++) {
                // Horizontal pass
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        int r = 0, g = 0, b = 0;
                        for (int k = -rad; k <= rad; k++) {
                            int cx = Math.max(0, Math.min(w - 1, x + k));
                            int c = pix[row + cx];
                            r += (c >> 16) & 0xFF;
                            g += (c >> 8) & 0xFF;
                            b += c & 0xFF;
                        }
                        tmp[row + x] = Color.rgb(r / span, g / span, b / span);
                    }
                }
                // Vertical pass
                for (int x = 0; x < w; x++) {
                    for (int y = 0; y < h; y++) {
                        int r = 0, g = 0, b = 0;
                        for (int k = -rad; k <= rad; k++) {
                            int cy = Math.max(0, Math.min(h - 1, y + k));
                            int c = tmp[cy * w + x];
                            r += (c >> 16) & 0xFF;
                            g += (c >> 8) & 0xFF;
                            b += c & 0xFF;
                        }
                        pix[y * w + x] = Color.rgb(r / span, g / span, b / span);
                    }
                }
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPixels(pix, 0, w, 0, 0, w, h);
            if (small != src) small.recycle();
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Clean Switch breathing-cyan (#13B9CC <-> #5AFEDC) cyclic loop spinner for the bottom-right corner. */
    private static final class SwitchCyanLoopView extends View {
        private static final int CYAN_BASE = dev.onyx.ui.SwitchMotion.SWITCH_CYAN_BASE;
        private static final int CYAN_BRIGHT = dev.onyx.ui.SwitchMotion.SWITCH_CYAN_BRIGHT;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private float angle;

        SwitchCyanLoopView(Context c) {
            super(c);
            float sw = PUi.dp(c, 3f);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(sw);
            track.setColor(0x2EFFFFFF);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(sw);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(CYAN_BASE);
        }

        void tick(float deg, float breath) {
            angle = deg;
            arc.setColor(blendColor(CYAN_BASE, CYAN_BRIGHT, breath));
            invalidate();
        }

        private static int blendColor(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return Color.rgb(
                    Math.round(ar + (br - ar) * t),
                    Math.round(ag + (bg - ag) * t),
                    Math.round(ab + (bb - ab) * t));
        }

        @Override protected void onDraw(Canvas canvas) {
            float pad = arc.getStrokeWidth();
            rf.set(pad, pad, getWidth() - pad, getHeight() - pad);
            canvas.drawOval(rf, track);
            canvas.drawArc(rf, angle, 110f, false, arc);
        }
    }
}

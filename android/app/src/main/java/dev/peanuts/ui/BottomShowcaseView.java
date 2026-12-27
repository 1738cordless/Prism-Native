package dev.peanuts.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.onyx.ui.CatalogArt;

/**
 * Pure full-bleed dual-screen Home Game Hover Showcase for the second display:
 * - Renders ONLY the hovered game's scraped wide background artwork (LaunchArt textless HD fanart/hero
 *   or CatalogArt banner, with soft cover-art / adaptive palette fallback until ready) plus its centered
 *   marquee logo (transparent PNG with M PLUS 2 fallback) — zero bottom bar or clutter.
 * - Custom Canvas {@link CroppedArtView} draws directly from an aspect-matched source rect to the exact
 *   full view bounds {@code (0, 0, vw, vh)} so secondary-display DPI differences can never leave an
 *   unclipped strip along the right or bottom edge.
 * - Dual-layer background crossfade + dual-layer marquee slide/scale/fade when switching titles,
 *   cancelling stale animations and async loads cleanly on rapid D-pad scrolling.
 */
final class BottomShowcaseView extends FrameLayout {
    private static final PathInterpolator SWITCH_EASE = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f);
    private static final long BG_FADE_MS = 260L;
    private static final long MARQUEE_OUT_MS = 135L;
    private static final long MARQUEE_IN_MS = 230L;

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService DECODE_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "prism-bottom-showcase");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 2);
        return t;
    });

    // Bounded KB-based in-memory caches so rapid D-pad navigation is instant with zero OOM.
    private static final LruCache<String, Bitmap> BG_CACHE = new LruCache<String, Bitmap>(16 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };
    private static final LruCache<String, Bitmap> LOGO_CACHE = new LruCache<String, Bitmap>(6 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private static final int ART_NONE = 0;
    private static final int ART_BLUR_COVER = 1;
    private static final int ART_CATALOG_BANNER = 2;
    private static final int ART_HERO = 3;

    private final SwitchBottomPalette pal;
    private final int targetW, targetH;

    private final View fallbackGradient;
    private final CroppedArtView bgBack;
    private final CroppedArtView bgFront;
    private final View scrimVignette;
    private final View logoHalo;

    private final MarqueeSlot[] marqueeSlots = new MarqueeSlot[2];
    private int activeMarqueeSlot = 0;

    private BottomScreen.Hover current;
    private volatile int activeGen = 0;
    private int currentArtRank = ART_NONE;
    private boolean currentHasLogo = false;
    private boolean darkOverArt = false;
    private boolean stopped = false;

    BottomShowcaseView(Context c, SwitchBottomPalette pal) {
        super(c);
        this.pal = pal;
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        this.targetW = Math.max(320, Math.min(1600, dm.widthPixels));
        this.targetH = Math.max(240, Math.min(1600, dm.heightPixels));
        setClipChildren(true);
        setClipToPadding(true);
        setBackgroundColor(pal.bg);

        // 1. Sleek adaptive theme gradient base (visible immediately when no art is cached yet)
        fallbackGradient = new View(c);
        applyThemeFallbackGradient(null);
        addView(fallbackGradient, fill());

        // 2. Dual-layer full-bleed center-cropped background artwork (exact second-screen bounds, zero gaps)
        bgBack = new CroppedArtView(c);
        bgBack.setAlpha(0f);
        addView(bgBack, fill());

        bgFront = new CroppedArtView(c);
        bgFront.setAlpha(0f);
        addView(bgFront, fill());

        // 3. Subtle balanced top/bottom vignette (keeps full-bleed artwork rich without a heavy bottom bar)
        scrimVignette = new View(c);
        scrimVignette.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x40080A0E, 0x10080A0E, 0x14080A0E, 0x52080A0E}));
        scrimVignette.setAlpha(0f);
        addView(scrimVignette, fill());

        // Soft radial center cushion behind marquee logos so bright & dark transparent logos stay crisp
        logoHalo = new View(c);
        GradientDrawable halo = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x64080A0E, 0x24080A0E, 0x00080A0E});
        halo.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        halo.setGradientCenter(0.5f, 0.5f);
        halo.setGradientRadius(Math.max(PUi.dp(c, 180), Math.min(targetW, targetH) * 0.56f));
        logoHalo.setBackground(halo);
        logoHalo.setAlpha(0f);
        addView(logoHalo, fill());

        // 4. Centered dual-layer Marquee Logo / M PLUS 2 Fallback Title stage (full-screen balanced margins)
        FrameLayout marqueeStage = new FrameLayout(c);
        marqueeStage.setClipChildren(false);
        marqueeStage.setClipToPadding(false);
        int sidePad = Math.max(PUi.dp(c, 28), Math.round(targetW * 0.08f));
        int vertPad = Math.max(PUi.dp(c, 24), Math.round(targetH * 0.08f));
        marqueeStage.setPadding(sidePad, vertPad, sidePad, vertPad);
        for (int i = 0; i < 2; i++) {
            marqueeSlots[i] = new MarqueeSlot(c, pal, targetW, targetH);
            marqueeSlots[i].root.setAlpha(0f);
            marqueeSlots[i].root.setVisibility(View.GONE);
            marqueeStage.addView(marqueeSlots[i].root, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        addView(marqueeStage, fill());
    }

    /** Shows or transitions smoothly to the newly hovered game title. */
    void bind(BottomScreen.Hover h, boolean animate) {
        if (h == null || h.titleId == null || h.titleId.isEmpty()) return;
        boolean sameTitle = current != null && h.titleId.equalsIgnoreCase(current.titleId);
        current = h;
        if (sameTitle) {
            boolean wasStopped = stopped;
            stopped = false;
            if (wasStopped) settleLayers();
            if (wasStopped || currentArtRank < ART_HERO || !currentHasLogo) {
                loadAsyncFor(h, ++activeGen, true);
            }
            return;
        }

        stopped = false;
        final int gen = ++activeGen;
        currentArtRank = ART_NONE;
        currentHasLogo = false;
        boolean anim = animate && Motion.on() && isShown();

        // Check fast in-memory cache first for 0 ms instant crossfade on previously visited titles
        String tid = h.titleId.trim().toUpperCase(Locale.ROOT);
        Bitmap memHero = BG_CACHE.get(bgKey(tid, ART_HERO));
        Bitmap memBanner = memHero == null ? BG_CACHE.get(bgKey(tid, ART_CATALOG_BANNER)) : null;
        Bitmap memBlur = (memHero == null && memBanner == null) ? BG_CACHE.get(bgKey(tid, ART_BLUR_COVER)) : null;
        Bitmap memLogo = LOGO_CACHE.get(logoKey(tid));

        Bitmap immediateBg = memHero != null ? memHero : memBanner != null ? memBanner : memBlur;
        int immediateRank = memHero != null ? ART_HERO : memBanner != null ? ART_CATALOG_BANNER : memBlur != null ? ART_BLUR_COVER : ART_NONE;

        if (immediateBg != null && !immediateBg.isRecycled()) {
            currentArtRank = immediateRank;
            crossfadeBackground(immediateBg, true, anim);
        } else {
            // Prepare tailored fallback gradient underneath, keeping previous art visible during <10 ms local decode
            applyThemeFallbackGradient(h.icon);
            if (!darkOverArt) {
                crossfadeBackground(null, false, anim);
            }
        }

        boolean hasLogo = memLogo != null && !memLogo.isRecycled();
        currentHasLogo = hasLogo;
        crossfadeMarquee(hasLogo ? memLogo : null, h.name, darkOverArt, anim);

        // Kick off disk decode + async scrape for missing hero / banner / marquee logo
        if (immediateRank < ART_HERO || !hasLogo) {
            loadAsyncFor(h, gen, true);
        }
    }

    /** Kept for caller compatibility; showcase intentionally shows only full-bleed art and marquee. */
    void updateBuildProgress(String titleId, int percent) {
        if (current == null || titleId == null || !titleId.equalsIgnoreCase(current.titleId)) return;
        current.building = true;
        current.buildPercent = percent;
    }

    /** Cancels all in-flight animations, settles visual layers cleanly, and invalidates pending async callbacks. */
    void stopAnimations() {
        stopped = true;
        activeGen++;
        bgFront.animate().cancel();
        bgBack.animate().cancel();
        scrimVignette.animate().cancel();
        logoHalo.animate().cancel();
        for (MarqueeSlot s : marqueeSlots) {
            s.root.animate().cancel();
            s.logoView.animate().cancel();
            s.titleView.animate().cancel();
        }
        settleLayers();
    }

    /** Snaps active showcase layers to their clean resting transforms and hides inactive crossfade layers. */
    private void settleLayers() {
        float artAlpha = darkOverArt ? 1f : 0f;
        bgFront.setAlpha(artAlpha);
        bgFront.setScaleX(1f);
        bgFront.setScaleY(1f);
        bgBack.setAlpha(0f);
        bgBack.setBitmap(null);
        scrimVignette.setAlpha(artAlpha);
        logoHalo.setAlpha(artAlpha);

        MarqueeSlot in = marqueeSlots[activeMarqueeSlot];
        MarqueeSlot out = marqueeSlots[1 - activeMarqueeSlot];
        out.root.setAlpha(0f);
        out.root.setTranslationY(0f);
        out.root.setScaleX(1f);
        out.root.setScaleY(1f);
        out.root.setVisibility(View.GONE);
        out.clearLogo();

        if (current != null) {
            in.root.setVisibility(View.VISIBLE);
            in.root.setAlpha(1f);
            in.root.setTranslationY(0f);
            in.root.setScaleX(1f);
            in.root.setScaleY(1f);
            if (currentHasLogo && in.logoView.getDrawable() != null) {
                in.logoView.setVisibility(View.VISIBLE);
                in.logoView.setAlpha(1f);
                in.logoView.setScaleX(1f);
                in.logoView.setScaleY(1f);
                in.titleView.setVisibility(View.GONE);
                in.titleView.setAlpha(0f);
            } else {
                in.logoView.setVisibility(View.GONE);
                in.titleView.setVisibility(View.VISIBLE);
                in.titleView.setAlpha(1f);
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        stopAnimations();
        super.onDetachedFromWindow();
    }

    private String bgKey(String tid, int rank) {
        return "v4|" + tid + "|" + rank + "|" + targetW + "x" + targetH;
    }

    private static String logoKey(String tid) {
        return "v4|" + tid;
    }

    private void loadAsyncFor(BottomScreen.Hover h, int gen, boolean allowNetwork) {
        final Context app = getContext().getApplicationContext();
        final String tid = h.titleId.trim().toUpperCase(Locale.ROOT);
        final String gameName = h.name == null ? "" : h.name;
        final Bitmap fallbackCover = h.icon;

        DECODE_IO.execute(() -> {
            if (gen != activeGen) return;

            // 1. Check local disk for LaunchArt hero (includes custom user banner), CatalogArt banner, and LaunchArt logo
            File heroFile = LaunchArt.heroFile(app, tid);
            boolean hasHeroFile = heroFile != null && heroFile.isFile() && heroFile.length() > 1024;
            File bannerFile = CatalogArt.bannerFile(app, tid);
            boolean hasBannerFile = bannerFile != null && bannerFile.isFile() && bannerFile.length() > 128;
            File logoFile = LaunchArt.logoFile(app, tid);
            boolean hasLogoFile = logoFile != null && logoFile.isFile() && logoFile.length() > 512;

            Bitmap diskBg = null;
            int diskRank = ART_NONE;
            if (hasHeroFile) {
                diskBg = decodeForDisplay(heroFile, targetW, targetH);
                if (diskBg != null) {
                    diskRank = ART_HERO;
                    BG_CACHE.put(bgKey(tid, ART_HERO), diskBg);
                }
            }
            if (diskBg == null && hasBannerFile) {
                diskBg = decodeForDisplay(bannerFile, targetW, targetH);
                if (diskBg != null) {
                    diskRank = ART_CATALOG_BANNER;
                    BG_CACHE.put(bgKey(tid, ART_CATALOG_BANNER), diskBg);
                }
            }
            if (diskBg == null) {
                Bitmap coverSrc = fallbackCover != null && !fallbackCover.isRecycled()
                        ? fallbackCover : CatalogArt.loadCoverSync(app, tid);
                if (coverSrc != null && !coverSrc.isRecycled()) {
                    Bitmap blurred = makeSoftCoverBackdrop(coverSrc);
                    if (blurred != null) {
                        diskBg = blurred;
                        diskRank = ART_BLUR_COVER;
                        BG_CACHE.put(bgKey(tid, ART_BLUR_COVER), diskBg);
                    }
                }
            }

            Bitmap diskLogo = null;
            if (hasLogoFile) {
                diskLogo = decodeForDisplay(logoFile, Math.min(1024, targetW), Math.min(480, targetH));
                if (diskLogo != null) {
                    LOGO_CACHE.put(logoKey(tid), diskLogo);
                }
            }

            final Bitmap readyBg = diskBg;
            final int readyRank = diskRank;
            final Bitmap readyLogo = diskLogo;
            if (gen == activeGen) {
                UI.post(() -> {
                    if (gen != activeGen || !isAttachedToWindow()) return;
                    if (readyBg != null && readyRank > currentArtRank) {
                        currentArtRank = readyRank;
                        crossfadeBackground(readyBg, true, Motion.on() && isShown());
                        updateMarqueeInk(darkOverArt);
                    } else if (readyBg == null && currentArtRank == ART_NONE && darkOverArt) {
                        crossfadeBackground(null, false, Motion.on() && isShown());
                        updateMarqueeInk(false);
                    }
                    if (readyLogo != null && !currentHasLogo) {
                        currentHasLogo = true;
                        upgradeMarqueeToLogo(readyLogo, Motion.on() && isShown());
                    }
                });
            }

            if (!allowNetwork || gen != activeGen) return;

            // 2. Kick off async CatalogArt wide banner fetch if missing (fast fallback while HD textless fanart scrapes)
            if (!hasHeroFile && !hasBannerFile) {
                CatalogArt.prefetchBanner(app, tid, () -> {
                    if (gen != activeGen || !isAttachedToWindow()) return;
                    DECODE_IO.execute(() -> {
                        if (gen != activeGen) return;
                        File bf = CatalogArt.bannerFile(app, tid);
                        if (bf == null || !bf.isFile() || bf.length() <= 128) return;
                        Bitmap bm = decodeForDisplay(bf, targetW, targetH);
                        if (bm == null) return;
                        BG_CACHE.put(bgKey(tid, ART_CATALOG_BANNER), bm);
                        UI.post(() -> {
                            if (gen != activeGen || !isAttachedToWindow()) return;
                            if (currentArtRank < ART_CATALOG_BANNER) {
                                currentArtRank = ART_CATALOG_BANNER;
                                crossfadeBackground(bm, true, Motion.on() && isShown());
                                updateMarqueeInk(darkOverArt);
                            }
                        });
                    });
                });
            }

            // 3. Kick off async LaunchArt multi-source scrape for HD textless background & trimmed transparent marquee
            if (!hasHeroFile || !hasLogoFile) {
                LaunchArt.fetch(app, tid, gameName, (fetchedHero, fetchedLogo) -> {
                    if (gen != activeGen) return;
                    if (fetchedHero != null && !fetchedHero.isRecycled()) {
                        fetchedHero.setDensity(Bitmap.DENSITY_NONE);
                        BG_CACHE.put(bgKey(tid, ART_HERO), fetchedHero);
                    }
                    if (fetchedLogo != null && !fetchedLogo.isRecycled()) {
                        fetchedLogo.setDensity(Bitmap.DENSITY_NONE);
                        LOGO_CACHE.put(logoKey(tid), fetchedLogo);
                    }
                    UI.post(() -> {
                        if (gen != activeGen || !isAttachedToWindow()) return;
                        if (fetchedHero != null && !fetchedHero.isRecycled() && currentArtRank < ART_HERO) {
                            currentArtRank = ART_HERO;
                            crossfadeBackground(fetchedHero, true, Motion.on() && isShown());
                            updateMarqueeInk(darkOverArt);
                        }
                        if (fetchedLogo != null && !fetchedLogo.isRecycled() && !currentHasLogo) {
                            currentHasLogo = true;
                            upgradeMarqueeToLogo(fetchedLogo, Motion.on() && isShown());
                        }
                    });
                });
            }
        });
    }

    /** Dual-layer background crossfade with gentle center-pivoted scale settle (cancels stale animators cleanly). */
    private void crossfadeBackground(Bitmap next, boolean hasArt, boolean animate) {
        bgFront.animate().cancel();
        bgBack.animate().cancel();
        scrimVignette.animate().cancel();
        logoHalo.animate().cancel();

        darkOverArt = hasArt;

        float targetScrim = hasArt ? 1f : 0f;
        if (animate) {
            scrimVignette.animate().alpha(targetScrim).setDuration(BG_FADE_MS).setInterpolator(SWITCH_EASE).start();
            logoHalo.animate().alpha(targetScrim).setDuration(BG_FADE_MS).setInterpolator(SWITCH_EASE).start();
        } else {
            scrimVignette.setAlpha(targetScrim);
            logoHalo.setAlpha(targetScrim);
        }

        if (next == null || next.isRecycled()) {
            bgBack.setBitmap(null);
            bgBack.setAlpha(0f);
            if (animate && bgFront.getAlpha() > 0.01f) {
                bgFront.animate().alpha(0f).setDuration(BG_FADE_MS).setInterpolator(SWITCH_EASE)
                        .withEndAction(() -> { if (!darkOverArt) bgFront.setBitmap(null); }).start();
            } else {
                bgFront.setAlpha(0f);
                bgFront.setBitmap(null);
            }
            return;
        }

        Bitmap prev = bgFront.bitmap();
        if (animate && prev != null && !prev.isRecycled() && bgFront.getAlpha() > 0.1f) {
            bgBack.setBitmap(prev);
            bgBack.setAlpha(1f);
            bgBack.setScaleX(1f);
            bgBack.setScaleY(1f);
        } else {
            bgBack.setBitmap(null);
            bgBack.setAlpha(0f);
        }

        bgFront.setBitmap(next);
        if (animate) {
            final int gen = activeGen;
            bgFront.setAlpha(0f);
            bgFront.setScaleX(1.032f);
            bgFront.setScaleY(1.032f);
            bgFront.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(BG_FADE_MS)
                    .setInterpolator(SWITCH_EASE)
                    .withEndAction(() -> {
                        if (gen == activeGen) {
                            bgBack.setAlpha(0f);
                            bgBack.setBitmap(null);
                        }
                    })
                    .start();
        } else {
            bgFront.setAlpha(1f);
            bgFront.setScaleX(1f);
            bgFront.setScaleY(1f);
            bgBack.setAlpha(0f);
            bgBack.setBitmap(null);
        }
    }

    /** Dual-layer marquee transition (outgoing fades/rises out, incoming glides/fades cleanly in). */
    private void crossfadeMarquee(Bitmap logo, String name, boolean overArt, boolean animate) {
        MarqueeSlot out = marqueeSlots[activeMarqueeSlot];
        activeMarqueeSlot = 1 - activeMarqueeSlot;
        MarqueeSlot in = marqueeSlots[activeMarqueeSlot];

        out.root.animate().cancel();
        in.root.animate().cancel();
        out.logoView.animate().cancel();
        out.titleView.animate().cancel();
        in.logoView.animate().cancel();
        in.titleView.animate().cancel();

        in.bind(logo, name, overArt, pal);
        in.root.setVisibility(View.VISIBLE);

        if (animate) {
            float risePx = PUi.dp(getContext(), 9);
            if (out.root.getVisibility() == View.VISIBLE && out.root.getAlpha() > 0.02f) {
                out.root.animate()
                        .alpha(0f).translationY(-risePx * 0.55f).scaleX(0.97f).scaleY(0.97f)
                        .setDuration(MARQUEE_OUT_MS)
                        .setInterpolator(SWITCH_EASE)
                        .withEndAction(() -> {
                            out.root.setVisibility(View.GONE);
                            out.clearLogo();
                        }).start();
            } else {
                out.root.setVisibility(View.GONE);
                out.clearLogo();
            }
            in.root.setAlpha(0f);
            in.root.setTranslationY(risePx);
            in.root.setScaleX(0.97f);
            in.root.setScaleY(0.97f);
            in.root.animate()
                    .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setDuration(MARQUEE_IN_MS)
                    .setInterpolator(SWITCH_EASE)
                    .start();
        } else {
            out.root.setAlpha(0f);
            out.root.setVisibility(View.GONE);
            out.clearLogo();
            in.root.setAlpha(1f);
            in.root.setTranslationY(0f);
            in.root.setScaleX(1f);
            in.root.setScaleY(1f);
        }
    }

    /** Smoothly upgrades the active slot from M PLUS 2 fallback text to the newly fetched transparent logo. */
    private void upgradeMarqueeToLogo(Bitmap logo, boolean animate) {
        MarqueeSlot cur = marqueeSlots[activeMarqueeSlot];
        cur.logoView.animate().cancel();
        cur.titleView.animate().cancel();
        cur.logoView.setImageBitmap(logo);
        cur.logoView.setVisibility(View.VISIBLE);
        if (animate) {
            cur.logoView.setAlpha(0f);
            cur.logoView.setScaleX(0.96f);
            cur.logoView.setScaleY(0.96f);
            cur.logoView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(220L).setInterpolator(SWITCH_EASE).start();
            if (cur.titleView.getVisibility() == View.VISIBLE) {
                cur.titleView.animate().alpha(0f).setDuration(150L).setInterpolator(SWITCH_EASE)
                        .withEndAction(() -> cur.titleView.setVisibility(View.GONE)).start();
            }
        } else {
            cur.logoView.setAlpha(1f);
            cur.logoView.setScaleX(1f);
            cur.logoView.setScaleY(1f);
            cur.titleView.setVisibility(View.GONE);
            cur.titleView.setAlpha(0f);
        }
    }

    private void updateMarqueeInk(boolean overArt) {
        marqueeSlots[activeMarqueeSlot].applyTitleInk(overArt, pal);
    }

    private void applyThemeFallbackGradient(Bitmap cover) {
        if (cover != null && !cover.isRecycled()) {
            int[] cols = extractPalette(cover, pal.dark);
            fallbackGradient.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols));
        } else {
            int top = pal.dark ? (pal.oled ? 0xFF0A0C10 : 0xFF33363C) : 0xFFF2F3F5;
            int bot = pal.dark ? (pal.oled ? 0xFF000000 : 0xFF23252A) : 0xFFE2E4E8;
            fallbackGradient.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bot}));
        }
    }

    /** Extracts a sleek 2-stop Switch-toned gradient from a cover thumbnail so fallback feels tailored per title. */
    private static int[] extractPalette(Bitmap src, boolean dark) {
        int[] def = dark ? new int[]{0xFF2D313A, 0xFF1A1D24} : new int[]{0xFFECEEF2, 0xFFDCE0E8};
        try {
            Bitmap s = Bitmap.createScaledBitmap(src, 24, 24, true);
            int[] px = new int[24 * 24];
            s.getPixels(px, 0, 24, 0, 0, 24, 24);
            if (s != src) s.recycle();
            float[] hsv = new float[3];
            float bestW = 0f, bestH = 200f, bestS = 0.45f;
            for (int c : px) {
                Color.colorToHSV(c, hsv);
                if (hsv[1] < 0.22f || hsv[2] < 0.18f) continue;
                float w = hsv[1] * hsv[1] * hsv[2];
                if (w > bestW) { bestW = w; bestH = hsv[0]; bestS = hsv[1]; }
            }
            if (bestW <= 0.01f) return def;
            if (dark) {
                int c1 = Color.HSVToColor(new float[]{bestH, Math.min(0.55f, bestS * 0.75f), 0.28f});
                int c2 = Color.HSVToColor(new float[]{(bestH + 22f) % 360f, Math.min(0.45f, bestS * 0.6f), 0.12f});
                return new int[]{c1, c2};
            } else {
                int c1 = Color.HSVToColor(new float[]{bestH, Math.min(0.14f, bestS * 0.22f), 0.94f});
                int c2 = Color.HSVToColor(new float[]{(bestH + 18f) % 360f, Math.min(0.20f, bestS * 0.30f), 0.86f});
                return new int[]{c1, c2};
            }
        } catch (Throwable ignored) {
            return def;
        }
    }

    /** Fast 3-pass separable box blur on a 48x48 downscale (<2 ms) for soft cover art fallback while wide art loads. */
    private static Bitmap makeSoftCoverBackdrop(Bitmap src) {
        try {
            final int w = 48, h = 48, rad = 4;
            Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
            int[] pix = new int[w * h];
            int[] tmp = new int[w * h];
            small.getPixels(pix, 0, w, 0, 0, w, h);
            if (small != src) small.recycle();
            int span = rad * 2 + 1;
            for (int pass = 0; pass < 3; pass++) {
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        int r = 0, g = 0, b = 0;
                        for (int k = -rad; k <= rad; k++) {
                            int cx = Math.max(0, Math.min(w - 1, x + k));
                            int c = pix[row + cx];
                            r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF;
                        }
                        tmp[row + x] = Color.rgb(r / span, g / span, b / span);
                    }
                }
                for (int x = 0; x < w; x++) {
                    for (int y = 0; y < h; y++) {
                        int r = 0, g = 0, b = 0;
                        for (int k = -rad; k <= rad; k++) {
                            int cy = Math.max(0, Math.min(h - 1, y + k));
                            int c = tmp[cy * w + x];
                            r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF;
                        }
                        pix[y * w + x] = Color.rgb(r / span, g / span, b / span);
                    }
                }
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setDensity(Bitmap.DENSITY_NONE);
            out.setPixels(pix, 0, w, 0, 0, w, h);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Sampled decode sized specifically for the second screen's exact dimensions with zero DPI scaling distortion. */
    private static Bitmap decodeForDisplay(File f, int maxW, int maxH) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int s = 1;
            while (s < 16 && (o.outWidth / (s * 2) >= maxW && o.outHeight / (s * 2) >= maxH)) {
                s *= 2;
            }
            o.inSampleSize = s;
            o.inScaled = false;
            o.inJustDecodeBounds = false;
            Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
            if (bm != null) bm.setDensity(Bitmap.DENSITY_NONE);
            return bm;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static LayoutParams fill() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /**
     * Exact pixel-flush full-bleed center-crop view drawn directly on Canvas (bypassing ImageView/BitmapDrawable
     * secondary-display density scaling). Always fills {@code (0, 0, vw, vh)} edge-to-edge with zero right/bottom gap.
     */
    private static final class CroppedArtView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Rect src = new Rect();
        private final Rect dst = new Rect();
        private Bitmap bmp;

        CroppedArtView(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        Bitmap bitmap() { return bmp; }

        void setBitmap(Bitmap b) {
            bmp = b;
            updateRects(getWidth(), getHeight());
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            setPivotX(w * 0.5f);
            setPivotY(h * 0.5f);
            updateRects(w, h);
        }

        private void updateRects(int vw, int vh) {
            dst.set(0, 0, vw, vh);
            if (bmp == null || bmp.isRecycled() || vw <= 0 || vh <= 0) {
                src.setEmpty();
                return;
            }
            int bw = bmp.getWidth();
            int bh = bmp.getHeight();
            if (bw <= 0 || bh <= 0) {
                src.setEmpty();
                return;
            }
            float viewAspect = vw / (float) vh;
            float bmpAspect = bw / (float) bh;
            if (bmpAspect > viewAspect) {
                // Source is wider than second screen: crop left & right symmetrically, keep full height
                int cropW = Math.max(1, Math.min(bw, Math.round(bh * viewAspect)));
                int left = (bw - cropW) / 2;
                src.set(left, 0, left + cropW, bh);
            } else {
                // Source is taller than second screen: crop top & bottom symmetrically, keep full width
                int cropH = Math.max(1, Math.min(bh, Math.round(bw / viewAspect)));
                int top = (bh - cropH) / 2;
                src.set(0, top, bw, top + cropH);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            if (bmp == null || bmp.isRecycled() || src.isEmpty() || dst.isEmpty()) return;
            canvas.drawBitmap(bmp, src, dst, paint);
        }
    }

    /** One slot in the dual-layer marquee crossfade stage (transparent logo ImageView + M PLUS 2 typographic fallback). */
    private static final class MarqueeSlot {
        final FrameLayout root;
        final ImageView logoView;
        final TextView titleView;

        MarqueeSlot(Context c, SwitchBottomPalette pal, int targetW, int targetH) {
            root = new FrameLayout(c);
            root.setClipChildren(false);
            root.setClipToPadding(false);

            int maxLogoW = Math.max(PUi.dp(c, 220), Math.round(targetW * 0.76f));
            int maxLogoH = Math.max(PUi.dp(c, 110), Math.round(targetH * 0.44f));
            logoView = new ImageView(c);
            logoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logoView.setAdjustViewBounds(true);
            logoView.setMaxWidth(maxLogoW);
            logoView.setMaxHeight(maxLogoH);
            logoView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            root.addView(logoView, new LayoutParams(maxLogoW, maxLogoH, Gravity.CENTER));

            float sp = targetH >= 720 ? 32f : targetH >= 520 ? 27f : 23f;
            titleView = pal.text(c, "", sp, 0xFFFFFFFF, true);
            titleView.setGravity(Gravity.CENTER);
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setLineSpacing(0f, 1.12f);
            root.addView(titleView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }

        void bind(Bitmap logo, String name, boolean overArt, SwitchBottomPalette pal) {
            titleView.setText(name == null ? "" : name);
            applyTitleInk(overArt, pal);
            if (logo != null && !logo.isRecycled()) {
                logoView.setImageBitmap(logo);
                logoView.setAlpha(1f);
                logoView.setScaleX(1f);
                logoView.setScaleY(1f);
                logoView.setVisibility(View.VISIBLE);
                titleView.setVisibility(View.GONE);
                titleView.setAlpha(0f);
            } else {
                logoView.setImageDrawable(null);
                logoView.setVisibility(View.GONE);
                titleView.setAlpha(1f);
                titleView.setVisibility(View.VISIBLE);
            }
        }

        void applyTitleInk(boolean overArt, SwitchBottomPalette pal) {
            Context c = titleView.getContext();
            if (overArt) {
                titleView.setTextColor(0xFFFFFFFF);
                titleView.setShadowLayer(PUi.dp(c, 12), 0, PUi.dp(c, 2.5f), 0xCC000000);
            } else {
                titleView.setTextColor(pal.ink);
                titleView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
            }
        }

        void clearLogo() {
            logoView.setImageDrawable(null);
        }
    }
}

package dev.peanuts.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.nxnative.android.R;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;

/**
 * Shared Nintendo Switch Horizon OS / Prism Native palette and monochrome UI primitives
 * for all dual-screen bottom views (Light #EBEBEB/#FFFFFF and Dark #2D2D2D/#383838 / OLED #000000).
 * Guarantees M PLUS 2 typography, crisp 1 dp hairlines, Switch cyan accent bars, Split Dual Prism
 * branding (never the old Switch logo), and strictly monochrome black/white icons (zero blue icons).
 */
final class SwitchBottomPalette {
    final boolean dark;
    final boolean oled;
    final int bg;
    final int surface;
    final int sideSurface;
    final int well;
    final int ink;
    final int iconInk;
    final int ink2;
    final int hairline;
    final int strongRule;
    final int cyan;
    final int onCyan;
    final int danger;
    final int dangerTint;
    final int leaf;
    final Typeface font;
    final Typeface fontBold;

    SwitchBottomPalette(Context c) {
        dark = OnyxTheme.dark(c);
        oled = OnyxTheme.style(c) == OnyxTheme.Style.OLED;
        bg = oled ? (dark ? 0xFF000000 : 0xFFFFFFFF) : (dark ? 0xFF2D2D2D : 0xFFEBEBEB);
        surface = oled ? (dark ? 0xFF101216 : 0xFFFFFFFF) : (dark ? 0xFF383838 : 0xFFFFFFFF);
        sideSurface = oled ? (dark ? 0xFF161920 : 0xFFF4F5F7) : (dark ? 0xFF323232 : 0xFFF2F2F2);
        well = oled ? (dark ? 0xFF1B202A : 0xFFE6E9EF) : (dark ? 0xFF454545 : 0xFFE0E0E2);
        ink = dark ? 0xFFFFFFFF : 0xFF222428;
        iconInk = dark ? 0xFFFFFFFF : 0xFF1A1C20;
        ink2 = dark ? 0xFFB8BCC4 : 0xFF5A5E66;
        hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        strongRule = dark ? 0xFFAEAEAE : 0xFF3E3E3E;
        OnyxTheme.Accent ac = OnyxTheme.accent(c);
        cyan = ac == OnyxTheme.Accent.CYAN
                ? (dark ? 0xFF00C2D1 : 0xFF00A89D)
                : OnyxTheme.accentColor(c);
        onCyan = OnyxTheme.onAccent(c);
        danger = OnyxTheme.danger(c);
        dangerTint = OnyxTheme.dangerTint(c);
        leaf = dark ? 0xFF2DD4BF : 0xFF0D9488;
        font = OnyxTheme.switchFont(c);
        fontBold = Typeface.create(font, Typeface.BOLD);
    }

    /** Theme signature to detect Light/Dark, Style, or Accent switches cleanly. */
    static String signature(Context c) {
        return (OnyxTheme.dark(c) ? "D" : "L") + ":"
                + OnyxTheme.style(c).key + ":"
                + OnyxTheme.accent(c).key + ":"
                + (OnyxTheme.isQlaunch(c) ? "Q" : "G");
    }

    /** Primary monochrome ink for icons on the bottom screen: black in Light mode, white in Dark mode. */
    static int monoIconColor(Context c) {
        return OnyxTheme.dark(c) ? 0xFFFFFFFF : 0xFF1A1C20;
    }

    /** Primary monochrome text ink for bottom-screen controls: dark charcoal in Light mode, white in Dark mode. */
    static int monoTextColor(Context c) {
        return OnyxTheme.dark(c) ? 0xFFFFFFFF : 0xFF222428;
    }

    /** Applies M PLUS 2 font, size, and color cleanly to a TextView. */
    TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? fontBold : font);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Crisp 1 dp Switch architectural rule (strong for header/footer, subtle for inner dividers). */
    View rule(Context c, boolean strong) {
        View v = new View(c);
        v.setBackgroundColor(strong ? strongRule : hairline);
        int h = strong ? Math.max(2, Math.round(c.getResources().getDisplayMetrics().density * 0.85f)) : Math.max(1, PUi.dp(c, 1));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        return v;
    }

    /** Signature Switch vertical cyan accent indicator bar (3.5 dp wide). */
    View accentBar(Context c, int heightDp) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(cyan);
        g.setCornerRadius(PUi.dp(c, 1.5f));
        v.setBackground(g);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(Math.max(3, PUi.dp(c, 3.5f)), PUi.dp(c, heightDp)));
        return v;
    }

    /**
     * Upright two-half white Split Dual Prism emblem on a crisp Prism Crimson (#E0281E) rounded tile.
     * Uses ic_launcher_foreground directly so the old Switch logo can never appear on the bottom screen.
     */
    View prismBadge(Context c, int sizeDp) {
        int px = PUi.dp(c, sizeDp);
        FrameLayout tile = new FrameLayout(c);
        GradientDrawable tileBg = new GradientDrawable();
        tileBg.setColor(0xFFE0281E);
        tileBg.setCornerRadius(px * 0.24f);
        tileBg.setStroke(Math.max(1, PUi.dp(c, 1)), dark ? 0x38FFFFFF : 0x22000000);
        tile.setBackground(tileBg);
        tile.setElevation(PUi.dp(c, dark ? 3f : 4f));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        ImageView fg = new ImageView(c);
        fg.setImageResource(R.drawable.ic_launcher_foreground);
        fg.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        fg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        fg.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int inset = Math.round(px * 0.04f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        lp.setMargins(inset, inset, inset, inset);
        tile.addView(fg, lp);
        tile.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return tile;
    }

    /** Monochrome Split Dual Prism vector mark tinted black in Light mode and white in Dark mode. */
    ImageView prismMark(Context c, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.ic_launcher_monochrome);
        iv.setColorFilter(iconInk, PorterDuff.Mode.SRC_IN);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int px = PUi.dp(c, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return iv;
    }

    /** Loads a Peanuts icon (pi_<name>) forced strictly monochrome (black in Light, white in Dark — zero blue kernel). */
    Drawable monoPeanutsIcon(Context c, String name) {
        if (name == null || name.isEmpty()) return null;
        Drawable d = Icons.get(c, name, Icons.Ink.NORMAL);
        if (d == null) return null;
        Drawable m = d.mutate();
        m.setTint(iconInk);
        m.setTintMode(PorterDuff.Mode.SRC_IN);
        return m;
    }

    /** Loads any drawable resource tinted strictly monochrome (black in Light, white in Dark). */
    Drawable monoDrawable(Context c, int drawableRes) {
        Drawable d = c.getDrawable(drawableRes);
        if (d == null) return null;
        Drawable m = d.mutate();
        m.setTint(iconInk);
        m.setTintMode(PorterDuff.Mode.SRC_IN);
        return m;
    }

    /** Flat architectural Switch surface (surface fill + crisp 1 dp hairline stroke). */
    GradientDrawable panelSurface(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(surface);
        g.setCornerRadius(PUi.dp(c, radiusDp));
        g.setStroke(Math.max(1, PUi.dp(c, 1)), hairline);
        return g;
    }

    /** Subtle flat Switch well (well fill + crisp 1 dp hairline stroke). */
    GradientDrawable wellSurface(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(well);
        g.setCornerRadius(PUi.dp(c, radiusDp));
        g.setStroke(Math.max(1, PUi.dp(c, 1)), hairline);
        return g;
    }

    /** Switch-style monochrome controller button prompt ([glyph] Label) matching QlaunchHome/QlaunchSettings. */
    LinearLayout keyPrompt(Context c, String key, String label, int glyphFg, int glyphBg, Runnable onClick) {
        LinearLayout row = PUi.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(PUi.dp(c, 6), PUi.dp(c, 4), PUi.dp(c, 6), PUi.dp(c, 4));
        if (onClick != null) {
            row.setClickable(true);
            row.setOnClickListener(v -> { Haptics.play(v, Haptics.Word.TICK); onClick.run(); });
        }

        boolean isShoulder = "L".equals(key) || "R".equals(key);
        QlaunchHome.SwitchButtonGlyphView cap = new QlaunchHome.SwitchButtonGlyphView(c, key, glyphFg, glyphBg);
        int w = PUi.dp(c, isShoulder ? 25f : 20f);
        int h = PUi.dp(c, isShoulder ? 20f : 20f);
        row.addView(cap, new LinearLayout.LayoutParams(w, h));

        if (label != null && !label.isEmpty()) {
            TextView tv = text(c, label, 14.5f, glyphFg, false);
            tv.setSingleLine(true);
            LinearLayout.LayoutParams lp = PUi.wrap();
            lp.setMarginStart(PUi.dp(c, 7));
            row.addView(tv, lp);
        }
        return row;
    }

    /** Switch-style bottom footer bar with crisp 1 dp strong rule, Pro Controller glyph, and right-aligned prompts. */
    LinearLayout buildFooter(Context c, String leftCaption, LinearLayout promptsOut, int sidePadPx) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(bg);
        wrap.setPadding(sidePadPx, 0, sidePadPx, PUi.dp(c, 6));

        wrap.addView(rule(c, true));

        LinearLayout row = PUi.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(PUi.dp(c, 8), PUi.dp(c, 8), PUi.dp(c, 8), PUi.dp(c, 4));

        ImageView procon = new ImageView(c);
        procon.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        procon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        procon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(procon, new LinearLayout.LayoutParams(PUi.dp(c, 26), PUi.dp(c, 26)));

        if (leftCaption != null && !leftCaption.isEmpty()) {
            TextView cap = text(c, leftCaption, 13f, ink2, false);
            cap.setSingleLine(true);
            LinearLayout.LayoutParams clp = PUi.wrap();
            clp.setMarginStart(PUi.dp(c, 10));
            row.addView(cap, clp);
        }

        row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        row.addView(promptsOut, PUi.wrap());
        wrap.addView(row, PUi.fill());
        return wrap;
    }

    /** Recursively enforces monochrome black/white icon tint on any ImageView inside a bottom-screen card (e.g. PcBar). */
    void tintIconsMonochrome(View v) {
        if (v == null) return;
        if (v instanceof ImageView) {
            ((ImageView) v).setColorFilter(iconInk, PorterDuff.Mode.SRC_IN);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tintIconsMonochrome(g.getChildAt(i));
        }
    }
}

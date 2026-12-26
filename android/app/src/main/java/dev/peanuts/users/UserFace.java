package dev.peanuts.users;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

import dev.nxnative.android.R;
import dev.peanuts.mii.MiiGl;
import dev.peanuts.mii.MiiStore;
import dev.peanuts.ui.PUi;

/**
 * Renders a user's layered Nintendo Switch profile icon anywhere in the app:
 * 1. Bottom layer: solid Switch color OR patterned Switch Online Background image
 * 2. Middle layer: Custom Mii, Switch Firmware icon, bundled Switch Online Player Icon, Xbox 360 HD gamerpic, or initial letter
 * 3. Top layer: optional Switch Online Frame border overlay
 *
 * Uses memory caches so Switch Home and profile views never double-flash on startup.
 */
public final class UserFace {
    private UserFace() {}

    private static final java.util.Map<String, Bitmap> CACHE = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> eldest) {
                    return size() > 64;
                }
            });

    /** Drops cached rendered avatars (e.g. after a user edits their icon or Mii) so Home & Profile immediately show the latest art. */
    public static void clearCache() { CACHE.clear(); }

    private static String cacheKey(UserPictures.Picture p, int px) {
        String mii = p.mii();
        if (mii != null) return "mii:" + mii + "@" + px;
        String fw = p.firmware();
        if (fw != null) return "fw:" + fw;
        return null;
    }

    /** A layered square box of the user's picture, rounded by radiusDp. */
    public static FrameLayout box(Context c, String name, UserPictures.Picture p, int sizeDp, int radiusDp, boolean wide) {
        FrameLayout f = new FrameLayout(c);
        int baseCol = 0xff000000 | p.color();
        f.setBackground(PUi.round(baseCol, PUi.dp(c, radiusDp), 0, 0));
        int r = PUi.dp(c, radiusDp);
        f.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); } });
        f.setClipToOutline(true);
        int px = PUi.dp(c, sizeDp);
        f.setLayoutParams(new ViewGroup.LayoutParams(wide ? ViewGroup.LayoutParams.MATCH_PARENT : px, px));

        // Layer 1: Contrast-adaptive initial letter fallback
        String n = name == null ? "" : name.trim();
        TextView letter = PUi.text(c, n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT), sizeDp * 0.42f, R.color.bn_text, 800);
        int bg = p.color();
        double lum = 0.299 * ((bg >> 16) & 0xFF) + 0.587 * ((bg >> 8) & 0xFF) + 0.114 * (bg & 0xFF);
        letter.setTextColor(lum > 180 ? 0xFF1A1C20 : 0xFFFFFFFF);
        letter.setGravity(Gravity.CENTER);
        letter.setIncludeFontPadding(false);
        letter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        f.addView(letter, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 2: Character / Subject image (Custom Mii or Switch Firmware icon)
        ImageView img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        f.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        String key = cacheKey(p, px);
        Bitmap cached = key != null ? CACHE.get(key) : null;
        if (cached != null && !cached.isRecycled()) {
            letter.setVisibility(View.GONE);
            img.setImageBitmap(cached);
            img.setAlpha(1f);
        } else {
            if (key != null) letter.setVisibility(View.INVISIBLE);
            picture(c, p, px, b -> {
                if (b == null) {
                    letter.setVisibility(View.VISIBLE);
                    return;
                }
                if (key != null) CACHE.put(key, b);
                letter.setVisibility(View.GONE);
                img.setImageBitmap(b);
                img.setAlpha(1f);
            });
        }

        return f;
    }

    /** The foreground character/subject bitmap of about px pixels, or null when none. */
    public static void picture(Context c, UserPictures.Picture p, int px, Consumer<Bitmap> done) {
        String mii = p.mii();
        if (mii != null && MiiGl.available(c)) {
            MiiStore.Mii m = find(MiiStore.load(c.getFilesDir()), mii);
            if (m != null) { MiiGl.get(c).picture(m, px, 0, done); return; }
        }
        String fw = p.firmware();
        if (fw != null) { FirmwarePictures.bitmap(c, fw, done); return; }
        done.accept(null);
    }

    /** A settings row's tile (PUi.Setting) with one of the Peanuts icons (dev.peanuts.ui.Icons, pi_<name>) in place of its text. */
    public static void rowIcon(Context c, View settingRow, String name) {
        View tile = ((ViewGroup) settingRow).getChildAt(0);
        if (tile instanceof TextView) dev.peanuts.ui.Icons.tile((TextView) tile, name);
    }

    static MiiStore.Mii find(List<MiiStore.Mii> all, String createId) {
        for (MiiStore.Mii m : all) if (createId.equals(MiiStore.hex(m.createId))) return m;
        return null;
    }
}

package dev.onyx.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import dev.nxnative.android.R;

/**
 * Dynamic visual styling engine for Onyx Native.
 * Holds four genuinely distinct design languages (OLED Pure, Neumorphism,
 * Skeuomorphism, Switch Studio), AMOLED-ready dark/light polarity, 8 accent
 * palettes, focus styles, cover framing, and layout density.
 */
public final class OnyxTheme {
    private OnyxTheme() {}

    public static final String APP_NAME = "Prism Native";

    private static final java.util.WeakHashMap<Window, Boolean> KEYS_INSTALLED = new java.util.WeakHashMap<>();

    /** Returns true when "Use Switch layout app-wide" (East = Confirm, South = Back) is enabled. */
    public static boolean switchMenus(Context c) {
        return c != null && c.getApplicationContext()
                .getSharedPreferences("onyx_device_pad_maps", Context.MODE_PRIVATE)
                .getBoolean("switch_host_menus", false);
    }

    /**
     * Rewrites face buttons when "Use Switch layout app-wide" is enabled:
     * physical East (BUTTON_B) -> DPAD_CENTER (Confirm) and physical South (BUTTON_A) -> BACK (Cancel/Back).
     * Idempotent: calling it twice on the same event produces the exact same result, and mapping directly
     * to DPAD_CENTER / BACK ensures Android views and dialogs handle them natively instead of letting
     * ViewRootImpl's fallback translate raw BUTTON_B -> BACK and raw BUTTON_A -> DPAD_CENTER.
     */
    public static android.view.KeyEvent appKeyEvent(Context c, android.view.KeyEvent e) {
        if (c == null || e == null || !switchMenus(c)) return e;
        int k = e.getKeyCode();
        int nk = k == android.view.KeyEvent.KEYCODE_BUTTON_B ? android.view.KeyEvent.KEYCODE_DPAD_CENTER
                : k == android.view.KeyEvent.KEYCODE_BUTTON_A ? android.view.KeyEvent.KEYCODE_BACK : k;
        if (nk == k) return e;
        return new android.view.KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), nk,
                e.getRepeatCount(), e.getMetaState(), e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
    }

    /**
     * Wraps a Window's Callback so Switch-layout face buttons are rewritten before Activity/Dialog dispatch
     * and raw rewritten events are ALWAYS marked consumed (preventing ViewRootImpl's raw BUTTON_A/B fallback).
     */
    public static void installAppKeys(Window w, Context c) {
        if (w == null || c == null) return;
        if (Boolean.TRUE.equals(KEYS_INSTALLED.get(w))) return;
        final Window.Callback delegate = w.getCallback();
        if (delegate == null) return;
        final Context appCtx = c.getApplicationContext();
        Window.Callback wrapped = (Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                Window.Callback.class.getClassLoader(),
                new Class<?>[] { Window.Callback.class },
                (proxy, method, args) -> {
                    try {
                        if ("dispatchKeyEvent".equals(method.getName())
                                && args != null && args.length == 1 && args[0] instanceof android.view.KeyEvent) {
                            android.view.KeyEvent raw = (android.view.KeyEvent) args[0];
                            boolean rawController = delegate instanceof dev.peanuts.controllers.ControllersActivity
                                    && ((dev.peanuts.controllers.ControllersActivity) delegate).isRawInputMode();
                            android.view.KeyEvent mapped = rawController ? raw : appKeyEvent(appCtx, raw);
                            if (mapped.getAction() == android.view.KeyEvent.ACTION_UP) {
                                int mk = mapped.getKeyCode();
                                if (mk == android.view.KeyEvent.KEYCODE_BUTTON_A
                                        || mk == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                                        || mk == android.view.KeyEvent.KEYCODE_ENTER) {
                                    View focused = w.getCurrentFocus();
                                    if (focused instanceof android.widget.EditText) {
                                        showKeyboardNow((android.widget.EditText) focused);
                                    }
                                }
                            }
                            Object res = method.invoke(delegate, mapped);
                            return Boolean.TRUE.equals(res) || mapped != raw;
                        }
                        return method.invoke(delegate, args);
                    } catch (java.lang.reflect.InvocationTargetException ite) {
                        Throwable cause = ite.getCause();
                        if (cause != null) throw cause;
                        throw ite;
                    }
                });
        KEYS_INSTALLED.put(w, Boolean.TRUE);
        w.setCallback(wrapped);
    }

    private static boolean isGameActivityContext(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if ("GameActivity".equals(c.getClass().getSimpleName())) return true;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return c != null && "GameActivity".equals(c.getClass().getSimpleName());
    }

    private static android.graphics.Typeface cachedSwitchFont;

    /** Loads and caches the Prism Native UI font (assets/fonts/prism_ui.ttf, M PLUS 2 Medium, SIL OFL). */
    public static android.graphics.Typeface switchFont(Context c) {
        if (cachedSwitchFont != null) return cachedSwitchFont;
        try {
            cachedSwitchFont = android.graphics.Typeface.createFromAsset(c.getAssets(), "fonts/prism_ui.ttf");
        } catch (RuntimeException e) {
            cachedSwitchFont = android.graphics.Typeface.SANS_SERIF;
        }
        return cachedSwitchFont;
    }
    private static final String PREFS = "onyx_ui_prefs";

    private static final String KEY_STYLE = "style";
    private static final String KEY_ACCENT = "accent";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PATTERN = "pattern";
    private static final String KEY_COVER = "cover_look";
    private static final String KEY_FOCUS = "focus_look";
    private static final String KEY_DENSITY = "density";
    private static final String KEY_HINTS = "controller_hints";
    private static final String KEY_HOME_LAYOUT = "home_layout";

    public enum HomeLayout {
        QLAUNCH("qlaunch", "Prism Home", "Clean full-screen console Home Menu experience"),
        CLASSIC_GRID("grid", "Classic Grid", "Grid layout with filter tabs and Onyx appearance options");

        public final String key, label, summary;
        HomeLayout(String key, String label, String summary) { this.key = key; this.label = label; this.summary = summary; }
        public static HomeLayout of(String k) {
            if (k != null) for (HomeLayout h : values()) if (h.key.equals(k)) return h;
            return QLAUNCH;
        }
    }

    public enum Style {
        SWITCH_STUDIO("studio", "Switch OS", "Official Basic Black (#2D2D2D) & Basic White (#EBEBEB) palette"),
        OLED("oled", "OLED Pure", "True #000000 black canvas · razor hairline borders");

        public final String key, label, summary;
        Style(String key, String label, String summary) { this.key = key; this.label = label; this.summary = summary; }
        public static Style of(String k) {
            if (k != null) for (Style s : values()) if (s.key.equals(k)) return s;
            return SWITCH_STUDIO;
        }
    }

    public enum Accent {
        CYAN("cyan", "Switch Cyan", 0xFF19D4DC, 0xFF00A8B8, 0xFF009DD9, 0xFF007EB2),
        MONOCHROME("mono", "White / Black (Adaptive)", 0xFFFFFFFF, 0xFFD4D8E0, 0xFF181B22, 0xFF000000),
        CORAL("coral", "Neon Red", 0xFFFF5A5F, 0xFFE1323A, 0xFFD92D3A, 0xFFB01E2B),
        COBALT("cobalt", "Neon Blue", 0xFF38A1FF, 0xFF1D74E8, 0xFF1D4ED8, 0xFF1E3A8A),
        EMERALD("emerald", "Neon Green", 0xFF2EE59D, 0xFF059669, 0xFF047857, 0xFF065F46),
        VIOLET("violet", "Hyper Violet", 0xFFA78BFA, 0xFF7C3AED, 0xFF6D28D9, 0xFF5B21B6),
        AMBER("amber", "Solar Amber", 0xFFFBBF24, 0xFFD97706, 0xFFB45309, 0xFF92400E);

        public final String key, label;
        public final int darkColor, darkDeep, lightColor, lightDeep;
        Accent(String key, String label, int dc, int dd, int lc, int ld) {
            this.key = key; this.label = label;
            this.darkColor = dc; this.darkDeep = dd;
            this.lightColor = lc; this.lightDeep = ld;
        }
        public static Accent of(String k) {
            if (k != null) for (Accent a : values()) if (a.key.equals(k)) return a;
            return CYAN;
        }
    }

    public enum Mode {
        LIGHT("light", "Basic White (Light)"),
        DARK("dark", "Basic Black (Dark)"),
        SYSTEM("system", "Follow system");

        public final String key, label;
        Mode(String key, String label) { this.key = key; this.label = label; }
        public static Mode of(String k) {
            if (k != null) for (Mode m : values()) if (m.key.equals(k)) return m;
            return LIGHT;
        }
    }

    public enum Pattern {
        DOTS("dots", "Spatial dots"),
        GRID("grid", "Precision grid"),
        LOUVERS("louvers", "Hardware louvers"),
        OFF("off", "Solid clean");

        public final String key, label;
        Pattern(String key, String label) { this.key = key; this.label = label; }
        public static Pattern of(String k) {
            if (k != null) for (Pattern p : values()) if (p.key.equals(k)) return p;
            return DOTS;
        }
    }

    public enum CoverLook {
        BORDERLESS("borderless", "Borderless covers"),
        FRAMED("framed", "Framed game cards");

        public final String key, label;
        CoverLook(String key, String label) { this.key = key; this.label = label; }
        public static CoverLook of(String k) {
            if (k != null) for (CoverLook c : values()) if (c.key.equals(k)) return c;
            return FRAMED;
        }
    }

    public enum FocusLook {
        RING("ring", "Precision accent ring"),
        HALO("halo", "Soft diffused glow"),
        BRACKETS("brackets", "Corner brackets");

        public final String key, label;
        FocusLook(String key, String label) { this.key = key; this.label = label; }
        public static FocusLook of(String k) {
            if (k != null) for (FocusLook f : values()) if (f.key.equals(k)) return f;
            return RING;
        }
    }

    public enum Density {
        AUTO("auto", "Balanced grid"),
        COMFORT("comfort", "Large covers"),
        COMPACT("compact", "Compact grid");

        public final String key, label;
        Density(String key, String label) { this.key = key; this.label = label; }
        public static Density of(String k) {
            if (k != null) for (Density d : values()) if (d.key.equals(k)) return d;
            return AUTO;
        }
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS);
    }

    public static HomeLayout homeLayout(Context c) { return HomeLayout.of(prefs(c).getString(KEY_HOME_LAYOUT, HomeLayout.QLAUNCH.key)); }
    public static void homeLayout(Context c, HomeLayout h) { prefs(c).edit().putString(KEY_HOME_LAYOUT, h.key).commit(); }
    public static boolean isQlaunch(Context c) { return homeLayout(c) == HomeLayout.QLAUNCH; }

    public static Style style(Context c) { return Style.of(prefs(c).getString(KEY_STYLE, Style.SWITCH_STUDIO.key)); }
    public static void style(Context c, Style s) { prefs(c).edit().putString(KEY_STYLE, s.key).commit(); }
    public static boolean isSwitchHome(Context c) { return style(c) == Style.SWITCH_STUDIO || isQlaunch(c); }

    public static Accent accent(Context c) { return Accent.of(prefs(c).getString(KEY_ACCENT, Accent.CYAN.key)); }
    public static void accent(Context c, Accent a) { prefs(c).edit().putString(KEY_ACCENT, a.key).commit(); }

    public static Mode mode(Context c) { return Mode.of(prefs(c).getString(KEY_MODE, Mode.LIGHT.key)); }
    public static void mode(Context c, Mode m) { prefs(c).edit().putString(KEY_MODE, m.key).commit(); }

    public static Pattern pattern(Context c) { return Pattern.of(prefs(c).getString(KEY_PATTERN, Pattern.DOTS.key)); }
    public static void pattern(Context c, Pattern p) { prefs(c).edit().putString(KEY_PATTERN, p.key).apply(); }

    public static CoverLook coverLook(Context c) { return CoverLook.of(prefs(c).getString(KEY_COVER, CoverLook.FRAMED.key)); }
    public static void coverLook(Context c, CoverLook l) { prefs(c).edit().putString(KEY_COVER, l.key).apply(); }

    public static FocusLook focusLook(Context c) { return FocusLook.of(prefs(c).getString(KEY_FOCUS, FocusLook.RING.key)); }
    public static void focusLook(Context c, FocusLook f) { prefs(c).edit().putString(KEY_FOCUS, f.key).apply(); }

    public static Density density(Context c) { return Density.of(prefs(c).getString(KEY_DENSITY, Density.AUTO.key)); }
    public static void density(Context c, Density d) { prefs(c).edit().putString(KEY_DENSITY, d.key).apply(); }

    public static boolean controllerHints(Context c) { return prefs(c).getBoolean(KEY_HINTS, true); }
    public static void controllerHints(Context c, boolean on) { prefs(c).edit().putBoolean(KEY_HINTS, on).apply(); }

    public static boolean muteUiSounds(Context c) { return prefs(c).getBoolean("mute_ui_sounds", false); }
    public static void muteUiSounds(Context c, boolean on) { prefs(c).edit().putBoolean("mute_ui_sounds", on).apply(); }

    public static int uiSoundVolume(Context c) { return Math.max(0, Math.min(100, prefs(c).getInt("ui_sound_volume", 60))); }
    public static void uiSoundVolume(Context c, int pct) { prefs(c).edit().putInt("ui_sound_volume", Math.max(0, Math.min(100, pct))).apply(); }

    public static boolean showBatteryPct(Context c) { return prefs(c).getBoolean("show_battery_pct", true); }
    public static void showBatteryPct(Context c, boolean on) { prefs(c).edit().putBoolean("show_battery_pct", on).apply(); }

    public static boolean clock24Hour(Context c) { return prefs(c).getBoolean("clock_24h", false); }
    public static void clock24Hour(Context c, boolean on) { prefs(c).edit().putBoolean("clock_24h", on).apply(); }

    /** Breathing focus outline base color app-wide — curated dual-color Switch-style lower stop for every Accent. */
    public static int focusBase(Context c) {
        if (c == null) return SwitchMotion.SWITCH_CYAN_BASE;
        switch (accent(c)) {
            case CYAN:       return SwitchMotion.SWITCH_CYAN_BASE;             // #13B9CC cyan-teal
            case CORAL:      return 0xFFE82D42;                                // crimson-red
            case COBALT:     return 0xFF2472FF;                                // electric cobalt
            case EMERALD:    return 0xFF0FBF7A;                                // emerald-jade
            case VIOLET:     return 0xFF7E4BFF;                                // deep indigo-violet
            case AMBER:      return 0xFFF08A00;                                // warm tangerine-amber
            case MONOCHROME: return dark(c) ? 0xFFB8C4D8 : 0xFF242B38;         // cool silver-ice / deep slate
            default:         return accentColor(c);
        }
    }

    /** Breathing focus outline bright peak — curated hue-shifted dual-color upper stop (matching Switch Cyan's cyan-to-mint breath). */
    public static int focusBright(Context c) {
        if (c == null) return SwitchMotion.SWITCH_CYAN_BRIGHT;
        switch (accent(c)) {
            case CYAN:       return SwitchMotion.SWITCH_CYAN_BRIGHT;           // #5AFEDC electric aqua-mint
            case CORAL:      return 0xFFFF8866;                                // luminous coral-peach
            case COBALT:     return 0xFF5CE1FF;                                // luminous sky-cyan
            case EMERALD:    return 0xFF6BFFB8;                                // luminous mint-lime
            case VIOLET:     return 0xFFE08CFF;                                // luminous orchid-magenta
            case AMBER:      return 0xFFFFE05C;                                // luminous solar gold
            case MONOCHROME: return dark(c) ? 0xFFFFFFFF : 0xFF5E7294;         // pure white / cool steel-blue
            default:         return accentColor(c);
        }
    }

    /** Active sidebar bar & selected text ink app-wide — follows the user's selected Accent color. */
    public static int focusInk(Context c) {
        if (c == null) return 0xFF56E2D8;
        Accent a = accent(c);
        boolean d = dark(c);
        if (a == Accent.CYAN) return d ? 0xFF56E2D8 : 0xFF3150F0;
        return accentColor(c);
    }

    public static boolean dark(Context c) {
        Mode m = mode(c);
        if (m == Mode.DARK) return true;
        if (m == Mode.LIGHT) return false;
        int night = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private static final java.util.WeakHashMap<View, Boolean> FULLSCREEN_WATCHED = new java.util.WeakHashMap<>();

    /** Applies the user's selected light/dark polarity, true immersive fullscreen (hides Android status & nav bars), and background safely. */
    public static void applyWindow(Activity a) {
        if (a == null) return;
        applyWindow(a.getWindow(), a);
    }

    /** Enforces exclusive immersive fullscreen (no Android status/nav bar) on any Activity or Dialog window, persisting across focus changes. */
    public static void applyWindow(Window w, Context c) {
        if (w == null || c == null) return;
        if (!isGameActivityContext(c)) installAppKeys(w, c);
        try {
            boolean d = dark(c);
            int bgCol = bg(c);
            w.setBackgroundDrawable(new ColorDrawable(bgCol));
            android.view.WindowManager.LayoutParams attrs = w.getAttributes();
            if (attrs != null) {
                attrs.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(attrs);
            }
            w.setDecorFitsSystemWindows(false);
            View decor = w.getDecorView();
            if (decor != null) {
                Runnable hideBars = () -> hideSystemBars(w, d);
                hideBars.run();
                decor.post(hideBars);
                if (!Boolean.TRUE.equals(FULLSCREEN_WATCHED.get(decor))) {
                    FULLSCREEN_WATCHED.put(decor, Boolean.TRUE);
                    decor.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
                        if (hasFocus) hideSystemBars(w, dark(c));
                    });
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void hideSystemBars(Window w, boolean d) {
        try {
            WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(d ? 0 : mask, mask);
                ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                ctrl.hide(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
            }
        } catch (Throwable ignored) {}
    }

    /** Styles a shown AlertDialog to match the active Onyx theme, light/dark polarity, and accent color (fixes light-mode white-on-white text!). */
    public static void styleDialog(AlertDialog d) {
        if (d == null) return;
        Context c = d.getContext();
        float den = c.getResources().getDisplayMetrics().density;
        int primary = text(c);
        int secondary = text2(c);
        int ac = accentColor(c);
        Window w = d.getWindow();
        if (w != null) {
            if (!isGameActivityContext(c)) installAppKeys(w, c);
            int hPad = Math.round(20 * den), vPad = Math.round(24 * den);
            w.setBackgroundDrawable(new InsetDrawable(OnyxDrawables.dialogBg(c), hPad, vPad, hPad, vPad));
            View decor = w.getDecorView();
            if (decor != null) tintDialogTree(decor, c, primary, secondary, ac);
        }
        int[] btns = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
        for (int id : btns) {
            Button b = d.getButton(id);
            if (b != null) b.setTextColor(ac);
        }
        ListView lv = d.getListView();
        if (lv != null) {
            lv.setDivider(new ColorDrawable(stroke(c)));
            lv.setDividerHeight(Math.max(1, Math.round(0.75f * den)));
            lv.setSelector(OnyxDrawables.focusFrame(c, cornerRadiusDp(c, 12)));
            lv.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override public void onChildViewAdded(View parent, View child) { tintDialogTree(child, c, primary, secondary, ac); }
                @Override public void onChildViewRemoved(View parent, View child) {}
            });
            for (int i = 0; i < lv.getChildCount(); i++) tintDialogTree(lv.getChildAt(i), c, primary, secondary, ac);
        }
    }

    private static void tintDialogTree(View v, Context c, int primary, int secondary, int accent) {
        if (v == null) return;
        // CompoundButton (RadioButton, CheckBox, Switch) extends Button: handle BEFORE skipping Button!
        if (v instanceof android.widget.CompoundButton) {
            android.widget.CompoundButton cb = (android.widget.CompoundButton) v;
            cb.setTextColor(primary);
            if (v instanceof android.widget.Switch) {
                android.widget.Switch sw = (android.widget.Switch) v;
                sw.setThumbTintList(switchThumbTint(c));
                sw.setTrackTintList(switchTrackTint(c));
            } else {
                cb.setButtonTintList(new ColorStateList(
                        new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{accent, secondary}));
            }
            return;
        }
        if (v instanceof Button) return;
        if (v instanceof android.widget.CheckedTextView) {
            android.widget.CheckedTextView ctv = (android.widget.CheckedTextView) v;
            ctv.setTextColor(primary);
            ctv.setCheckMarkTintList(ColorStateList.valueOf(accent));
            ctv.setCompoundDrawableTintList(ColorStateList.valueOf(accent));
        } else if (v instanceof android.widget.EditText) {
            android.widget.EditText et = (android.widget.EditText) v;
            et.setTextColor(primary);
            et.setHintTextColor(secondary);
            et.setBackgroundTintList(ColorStateList.valueOf(accent));
            bindControllerKeyboard(et);
        } else if (v instanceof TextView) {
            TextView tv = (TextView) v;
            int id = tv.getId();
            if (id == android.R.id.message || id == android.R.id.text2) tv.setTextColor(secondary);
            else if (id == android.R.id.text1 || id == android.R.id.title || "alertTitle".equals(resName(tv))) tv.setTextColor(primary);
            else if (tv.getBackground() == null) {
                // Guarantee contrast on custom dialog body/list TextViews (e.g. SaveUi, CompanionImport, Sheet.Body)
                // so white text NEVER blends into a light/white popup (or dark text into a dark popup).
                int cur = tv.getCurrentTextColor();
                float lum = Color.luminance(cur);
                boolean isDarkDialog = dark(c);
                if (!isDarkDialog && lum > 0.50f) tv.setTextColor(primary);
                else if (isDarkDialog && lum < 0.28f) tv.setTextColor(primary);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) tintDialogTree(vg.getChildAt(i), c, primary, secondary, accent);
        }
    }

    private static String resName(View v) {
        int id = v.getId();
        if (id == View.NO_ID) return "";
        try { return v.getResources().getResourceEntryName(id); } catch (Exception e) { return ""; }
    }

    /** Corner radius scaled distinctly per Style so each design language keeps its own silhouette. */
    public static float cornerRadiusDp(Context c, float baseDp) {
        if (style(c) == Style.OLED) return Math.max(8f, Math.min(14f, baseDp * 0.78f));
        return Math.max(8f, Math.min(16f, baseDp * 0.88f));
    }

    public static int bg(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFF000000 : 0xFFFAFAFC;
        return d ? 0xFF2D2D2D : 0xFFEBEBEB;
    }

    public static int card(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFF0B0D12 : 0xFFFFFFFF;
        return d ? 0xFF383838 : 0xFFFFFFFF;
    }

    public static int cardTop(Context c) { return card(c); }
    public static int cardBottom(Context c) { return card(c); }

    public static int tint(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFF131720 : 0xFFF0F3F8;
        return d ? 0xFF454545 : 0xFFDFDFDF;
    }

    public static int stroke(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFF232A38 : 0xFFD5DDE8;
        return d ? 0xFF555555 : 0xFFC8C8C8;
    }

    public static int text(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFFF4F7FC : 0xFF0F172A;
        return d ? 0xFFFFFFFF : 0xFF2D2D2D;
    }

    public static int text2(Context c) {
        boolean d = dark(c);
        if (style(c) == Style.OLED) return d ? 0xFF939EB3 : 0xFF526075;
        return d ? 0xFFB8BCC4 : 0xFF666666;
    }

    public static int accentColor(Context c) {
        Accent a = accent(c);
        return dark(c) ? a.darkColor : a.lightColor;
    }

    public static int accentDeep(Context c) {
        Accent a = accent(c);
        return dark(c) ? a.darkDeep : a.lightDeep;
    }

    public static int onAccent(Context c) {
        int ac = accentColor(c);
        double lum = (0.299 * Color.red(ac) + 0.587 * Color.green(ac) + 0.114 * Color.blue(ac)) / 255.0;
        return lum > 0.62 ? 0xFF090B0F : 0xFFFFFFFF;
    }

    public static int leaf(Context c) { return dark(c) ? 0xFF2DD4BF : 0xFF0D9488; }
    public static int onLeaf(Context c) { return dark(c) ? 0xFF042F2E : 0xFFFFFFFF; }
    public static int danger(Context c) { return dark(c) ? 0xFFFB7185 : 0xFFDC2626; }
    public static int dangerTint(Context c) { return dark(c) ? 0xFF2B1218 : 0xFFFEE2E2; }
    public static int warnTint(Context c) { return dark(c) ? 0xFF2B2210 : 0xFFFEF3C7; }

    public static int neuLightShadow(Context c) { return dark(c) ? 0xFF3A4358 : 0xFFFFFFFF; }
    public static int neuDarkShadow(Context c) { return dark(c) ? 0xFF0E1118 : 0xFFA5B2C6; }

    public static int rippleColor(Context c) {
        int ac = accentColor(c);
        return (0x36 << 24) | (ac & 0x00FFFFFF);
    }

    /** Dynamic replacement for Context.getColor(R.color.bn_*) across all UI builders. */
    public static int color(Context c, int resId) {
        if (resId == R.color.bn_bg) return bg(c);
        if (resId == R.color.bn_card) return card(c);
        if (resId == R.color.bn_card_stroke) return stroke(c);
        if (resId == R.color.bn_tint) return tint(c);
        if (resId == R.color.bn_banana) return accentColor(c);
        if (resId == R.color.bn_banana_deep) return accentDeep(c);
        if (resId == R.color.bn_on_banana) return onAccent(c);
        if (resId == R.color.bn_text) return text(c);
        if (resId == R.color.bn_text_2) return text2(c);
        if (resId == R.color.bn_accent) return accentColor(c);
        if (resId == R.color.bn_leaf) return leaf(c);
        if (resId == R.color.bn_on_leaf) return onLeaf(c);
        if (resId == R.color.bn_danger) return danger(c);
        if (resId == R.color.bn_danger_tint) return dangerTint(c);
        if (resId == R.color.bn_warn_tint) return warnTint(c);
        return c.getColor(resId);
    }

    public static ColorStateList switchThumbTint(Context c) {
        int on = onAccent(c);
        int off = dark(c) ? 0xFFAEB7C7 : 0xFFFFFFFF;
        return new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{on, off});
    }

    /** Reliably raises the Android on-screen keyboard (IME) for an EditText even when activated via controller/DPAD. */
    @SuppressWarnings("deprecation")
    public static void showKeyboardNow(android.widget.EditText et) {
        if (et == null) return;
        et.post(() -> {
            if (!et.isAttachedToWindow()) return;
            et.requestFocusFromTouch();
            et.requestFocus();
            try {
                et.setSelection(et.getText() != null ? et.getText().length() : 0);
            } catch (Throwable ignored) {}
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) et.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                if (!imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)) {
                    imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_FORCED);
                }
            }
        });
    }

    private static final java.util.WeakHashMap<android.widget.EditText, Boolean> IME_BOUND = new java.util.WeakHashMap<>();

    /** Ensures clicking or pressing controller Confirm on an EditText always raises the on-screen keyboard. */
    public static void bindControllerKeyboard(android.widget.EditText et) {
        if (et == null) return;
        if (Boolean.TRUE.equals(IME_BOUND.get(et))) return;
        IME_BOUND.put(et, Boolean.TRUE);
        et.setShowSoftInputOnFocus(true);
        et.setOnClickListener(v -> showKeyboardNow(et));
    }

    public static ColorStateList switchTrackTint(Context c) {
        int on = accentColor(c);
        int off = dark(c) ? 0xFF363E4F : 0xFFCBD5E1;
        return new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{on, off});
    }
}

package dev.nxnative.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Per-controller button mapping profiles (e.g. Nintendo Switch Pro Controller vs Xbox Wireless Controller vs
 * PlayStation DualSense vs built-in handheld controls).
 * <p>
 * Each physical controller model is keyed stably by vendorId:productId:name so reconnecting the same controller
 * automatically restores its layout — even live mid-game in GameActivity without restarting, and with multiple
 * different controllers active simultaneously (e.g. Player 1 Switch Pro + Player 2 Xbox).
 */
public final class DevicePadMap {
    private DevicePadMap() {}

    private static final String PREFS = "onyx_device_pad_maps";
    private static final String P_MAP = "map:";
    private static final String P_NAME = "name:";
    private static final String P_EXT = "ext:";
    private static final String P_SWITCH_MENUS = "switch_host_menus";
    private static final String P_GEN = "pad_map_gen";

    private static volatile int generation = 1;

    static int generation() { return generation; }

    /** Cross-process generation counter so changes made in MainActivity or GameActivity (:game) always invalidate cached maps. */
    static int generation(Context c) {
        return c == null ? generation : prefs(c).getInt(P_GEN, 1) + generation;
    }

    static void bumpGeneration(Context c) {
        generation++;
        if (c == null) return;
        SharedPreferences p = prefs(c);
        p.edit().putInt(P_GEN, p.getInt(P_GEN, 1) + 1).commit();
    }

    static final class Entry {
        final String key;
        final String name;
        final boolean external;
        final boolean connected;
        final String spec;

        Entry(String key, String name, boolean external, boolean connected, String spec) {
            this.key = key;
            this.name = name;
            this.external = external;
            this.connected = connected;
            this.spec = spec == null ? "" : spec;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return Prefs.open(c.getApplicationContext(), PREFS);
    }

    /** Stable model identifier for a physical gamepad (survives Bluetooth/USB reconnects). */
    static String key(InputDevice d) {
        if (d == null) return "";
        String n = d.getName();
        if (n == null) n = "Controller";
        n = n.trim().replaceAll("\\s+", " ");
        return String.format(Locale.ROOT, "%04x:%04x:%s", d.getVendorId() & 0xFFFF, d.getProductId() & 0xFFFF, n);
    }

    static boolean isGamepad(InputDevice d) {
        if (d == null || d.isVirtual()) return false;
        int src = d.getSources();
        boolean gp = (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        if (!gp) return false;
        boolean[] keys = d.hasKeys(android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_BUTTON_B);
        return keys[0] || keys[1] || (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
    }

    static String getSpec(Context c, String deviceKey) {
        if (deviceKey == null || deviceKey.isEmpty()) return "";
        String s = prefs(c).getString(P_MAP + deviceKey, "");
        return s == null ? "" : s;
    }

    static boolean switchMenus(Context c) { return prefs(c).getBoolean(P_SWITCH_MENUS, false); }

    static void switchMenus(Context c, boolean on) { prefs(c).edit().putBoolean(P_SWITCH_MENUS, on).commit(); }

    /** A device's profile wins for its layout; unconfigured devices follow the game's default layout. */
    static PadMap layout(Context c, InputDevice d, PadMap fallback) {
        String spec = d == null ? "" : getSpec(c, key(d));
        return spec.isEmpty() ? fallback : PadMap.parse(spec, 0);
    }

    static void save(Context c, String deviceKey, String name, boolean external, String spec) {
        if (deviceKey == null || deviceKey.isEmpty()) return;
        SharedPreferences.Editor e = prefs(c).edit();
        if (spec == null || spec.isEmpty()) {
            e.remove(P_MAP + deviceKey).remove(P_NAME + deviceKey).remove(P_EXT + deviceKey);
        } else {
            e.putString(P_MAP + deviceKey, spec)
             .putString(P_NAME + deviceKey, name == null || name.isEmpty() ? "Controller" : name)
             .putBoolean(P_EXT + deviceKey, external);
        }
        e.putInt(P_GEN, prefs(c).getInt(P_GEN, 1) + 1);
        e.commit();
        generation++;
    }

    static void clear(Context c, String deviceKey) {
        save(c, deviceKey, null, false, "");
    }

    static int savedCount(Context c) {
        int n = 0;
        for (String k : prefs(c).getAll().keySet()) if (k.startsWith(P_MAP)) n++;
        return n;
    }

    /** Connected physical gamepads first (external first), followed by any saved-but-currently-disconnected profiles. */
    static List<Entry> list(Context c) {
        Map<String, Entry> byKey = new LinkedHashMap<>();
        SharedPreferences p = prefs(c);
        // 1. Currently connected gamepads
        List<InputDevice> connected = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (isGamepad(d)) connected.add(d);
        }
        Collections.sort(connected, (a, b) -> {
            if (a.isExternal() != b.isExternal()) return a.isExternal() ? -1 : 1;
            String na = a.getName() == null ? "" : a.getName();
            String nb = b.getName() == null ? "" : b.getName();
            return na.compareToIgnoreCase(nb);
        });
        for (InputDevice d : connected) {
            String k = key(d);
            if (byKey.containsKey(k)) continue;
            String nm = d.getName() == null ? "Controller" : d.getName().trim();
            byKey.put(k, new Entry(k, nm, d.isExternal(), true, getSpec(c, k)));
        }
        // 2. Saved profiles for disconnected controllers
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!e.getKey().startsWith(P_MAP)) continue;
            String k = e.getKey().substring(P_MAP.length());
            if (byKey.containsKey(k)) continue;
            String sp = e.getValue() instanceof String ? (String) e.getValue() : "";
            if (sp.isEmpty()) continue;
            String nm = p.getString(P_NAME + k, k);
            boolean ext = p.getBoolean(P_EXT + k, true);
            byKey.put(k, new Entry(k, nm, ext, false, sp));
        }
        return new ArrayList<>(byKey.values());
    }

    // ---- Instant Layout Presets ----

    /** Standard Nintendo Switch physical layout (East=A, South=B, North=X, West=Y). */
    static String presetNintendo() {
        PadMap m = PadMap.defaults(0);
        for (int i = 0; i < PadMap.STANDARD; i++) m.set[i] = true;
        return m.spec();
    }

    /** Xbox physical label layout (Xbox A->Switch A, B->B, X->X, Y->Y). */
    static String presetXbox() {
        PadMap m = PadMap.defaults(1);
        for (int i = 0; i < PadMap.STANDARD; i++) m.set[i] = true;
        return m.spec();
    }

    /** PlayStation / South-Confirm layout (South Cross->Switch A, East Circle->Switch B; X/Y by position). */
    static String presetSouthConfirm() {
        PadMap m = PadMap.defaults(2);
        for (int i = 0; i < PadMap.STANDARD; i++) m.set[i] = true;
        return m.spec();
    }

    /** Friendly summary for a controller profile row. */
    static String summary(String spec) {
        if (spec == null || spec.isEmpty()) return "Follows Default mapping";
        if (sameTargets(spec, presetXbox())) return "Xbox layout (A/B & X/Y by label)";
        if (sameTargets(spec, presetSouthConfirm())) return "South-confirm (A/B swapped)";
        if (sameTargets(spec, presetNintendo())) return "Nintendo / Switch layout";
        return PadMap.summary(spec);
    }

    private static boolean sameTargets(String a, String b) {
        PadMap ma = PadMap.parse(a, 0), mb = PadMap.parse(b, 0);
        for (int i = 0; i < PadMap.SOURCES.length; i++) if (ma.target[i] != mb.target[i]) return false;
        return true;
    }

    /**
     * Builds a fast translation table (indexed by PadMap.SOURCES) that maps each physical controller key to the
     * Android KEYCODE_* the host's active DM_PAD_MAP expects for the desired Switch button.
     * Uses the controller's own profile if saved, otherwise activeFallback (allowing live mid-game changes to
     * Default/Game mappings too). Returns null when the desired layout already matches hostMap identically.
     */
    static int[] buildKeyTable(Context c, InputDevice d, PadMap hostMap, PadMap activeFallback) {
        PadMap devMap = layout(c, d, activeFallback);
        if (devMap == null) return null;
        boolean identical = true;
        for (int s = 0; s < PadMap.SOURCES.length; s++) {
            if (devMap.target[s] != hostMap.target[s]) { identical = false; break; }
        }
        if (identical) return null;
        // Invert hostMap: switchBtn -> Android KEYCODE_* that produces switchBtn in native host
        int[] swToHostKey = new int[PadMap.SWITCH.length];
        for (int i = 0; i < swToHostKey.length; i++) swToHostKey[i] = -1;
        for (int s = 0; s < PadMap.SOURCES.length; s++) {
            int sw = hostMap.target[s];
            if (sw >= 0 && sw < swToHostKey.length && swToHostKey[sw] < 0) {
                swToHostKey[sw] = PadMap.KEYCODES[s];
            }
        }
        int[] table = new int[PadMap.SOURCES.length];
        for (int s = 0; s < PadMap.SOURCES.length; s++) {
            int wantSw = devMap.target[s];
            table[s] = (wantSw >= 0 && wantSw < swToHostKey.length) ? swToHostKey[wantSw] : -1;
        }
        return table;
    }

    static int[] buildKeyTable(Context c, InputDevice d, PadMap hostMap) {
        return buildKeyTable(c, d, hostMap, null);
    }

    /** Rewrites A/B face buttons when "Use Switch layout app-wide" is enabled (East = Confirm, South = Back). */
    public static KeyEvent appKeyEvent(Context c, KeyEvent e) {
        return dev.onyx.ui.OnyxTheme.appKeyEvent(c, e);
    }
}

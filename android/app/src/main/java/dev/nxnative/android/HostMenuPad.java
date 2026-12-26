package dev.nxnative.android;

import java.util.HashMap;

/** Host-menu face buttons are independent of the codes sent to the game's input service. */
final class HostMenuPad {
    private HostMenuPad() {}

    static final int SOUTH = 96, EAST = 97;   // Android KEYCODE_BUTTON_A / B (physical positions)

    /** Normalize physical buttons to host confirm (A) and cancel (B), not to guest Switch buttons. */
    static int menuKey(int key, boolean switchMenus, PadMap layout) {
        if (!switchMenus || !face(key) || layout == null) return key;
        if (layout.target[PadMap.sourceOfKey(SOUTH)] != PadMap.switchButton("B")
                || layout.target[PadMap.sourceOfKey(EAST)] != PadMap.switchButton("A")) return key;
        return key == SOUTH ? EAST : SOUTH;
    }

    static boolean face(int key) { return key == SOUTH || key == EAST; }

    static final int GAME = -1, EAT = -2;

    /** A host press (including repeats and UP) belongs to its original surface, never a subsequent one or the guest. */
    static final class Presses {
        private static final Object BLOCKED = new Object();
        private static final class Press {
            final Object owner;
            final int key;
            Press(Object owner, int key) { this.owner = owner; this.key = key; }
        }
        private final HashMap<Integer, HashMap<Integer, Press>> held = new HashMap<>();

        int route(int device, int raw, boolean down, boolean up, int repeat, Object owner, int menuKey) {
            if (down && repeat == 0) {
                // A fresh DOWN also recovers if Android gave the previous UP to a different activity.
                if (owner == null) { forget(device, raw); return GAME; }
                held.computeIfAbsent(device, id -> new HashMap<>()).put(raw, new Press(owner, menuKey));
                return menuKey;
            }
            HashMap<Integer, Press> keys = held.get(device);
            Press press = keys != null ? keys.get(raw) : null;
            if (up) forget(device, raw);
            if (press != null) return press.owner == owner ? press.key : EAT;
            return owner == null ? GAME : EAT;
        }

        void block(int device, int raw) { held.computeIfAbsent(device, id -> new HashMap<>()).put(raw, new Press(BLOCKED, raw)); }

        void forget(int device, int raw) {
            HashMap<Integer, Press> keys = held.get(device);
            if (keys != null) {
                keys.remove(raw);
                if (keys.isEmpty()) held.remove(device);
            }
        }

        void removeDevice(int device) { held.remove(device); }
    }
}

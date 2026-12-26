package dev.nxnative.android;

/** Android uses BUTTON_A (96) for physical south and BUTTON_B (97) for physical east. */
public final class HostMenuPadJvmTest {
    private static final int SOUTH = 96, EAST = 97;

    private static void eq(Object actual, Object expected) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        PadMap nintendo = PadMap.defaults(0), xbox = PadMap.defaults(1), playstation = PadMap.defaults(2);
        for (PadMap map : new PadMap[] {nintendo, xbox, playstation}) {
            eq(HostMenuPad.menuKey(SOUTH, false, map), SOUTH);
            eq(HostMenuPad.menuKey(EAST, false, map), EAST);
        }
        eq(HostMenuPad.menuKey(SOUTH, true, nintendo), EAST);
        eq(HostMenuPad.menuKey(EAST, true, nintendo), SOUTH);
        for (PadMap map : new PadMap[] {xbox, playstation, PadMap.parse("BUTTON_A=Y,BUTTON_Y=B", 0)}) {
            eq(HostMenuPad.menuKey(SOUTH, true, map), SOUTH);
            eq(HostMenuPad.menuKey(EAST, true, map), EAST);
        }
        eq(HostMenuPad.menuKey(19, true, nintendo), 19);
        eq(HostMenuPad.menuKey(99, true, nintendo), 99);
        // Menu routing never alters the map used by gameplay.
        eq(nintendo.target[PadMap.sourceOfKey(SOUTH)], PadMap.switchButton("B"));
        eq(nintendo.target[PadMap.sourceOfKey(EAST)], PadMap.switchButton("A"));
        eq(xbox.target[PadMap.sourceOfKey(SOUTH)], PadMap.switchButton("A"));
        eq(playstation.target[PadMap.sourceOfKey(EAST)], PadMap.switchButton("B"));
        pressLifetime();
        System.out.println("ok");
    }

    private static void pressLifetime() {
        Object menu = new Object(), dialog = new Object(), quick = new Object();
        HostMenuPad.Presses p = new HostMenuPad.Presses();
        final int GAME = HostMenuPad.GAME, EAT = HostMenuPad.EAT;
        eq(p.route(1, SOUTH, true, false, 0, null, EAST), GAME);
        eq(p.route(1, SOUTH, false, true, 0, null, EAST), GAME);

        // Cancel or confirm closes an overlay on DOWN; repeat and UP cannot reach gameplay.
        for (int key : new int[] {SOUTH, EAST}) {
            eq(p.route(1, key, true, false, 0, menu, key), key);
            eq(p.route(1, key, true, false, 1, null, key), EAT);
            eq(p.route(2, key, true, false, 0, null, key), GAME);
            eq(p.route(2, key, false, true, 0, null, key), GAME);
            eq(p.route(1, key, false, true, 0, null, key), EAT);
            eq(p.route(1, key, true, false, 0, null, key), GAME);
            eq(p.route(1, key, false, true, 0, null, key), GAME);
        }

        // Opening a submenu or dialog cannot replay the initiating press or activate it on release.
        eq(p.route(1, EAST, true, false, 0, menu, SOUTH), SOUTH);
        eq(p.route(1, EAST, false, true, 0, dialog, EAST), EAT);
        eq(p.route(1, EAST, true, false, 0, dialog, SOUTH), SOUTH);
        eq(p.route(1, EAST, false, true, 0, dialog, EAST), SOUTH); // same role even if the setting changes mid-press
        eq(p.route(1, SOUTH, false, true, 0, quick, SOUTH), EAT);

        // A held gameplay button is released in Native when the host overlay appears; no new gameplay press.
        eq(p.route(1, SOUTH, true, false, 0, null, SOUTH), GAME);
        p.block(1, SOUTH);
        eq(p.route(1, SOUTH, true, false, 1, menu, SOUTH), EAT);
        eq(p.route(1, SOUTH, false, true, 0, null, SOUTH), EAT);

        // A missed release or disconnected pad does not poison a fresh press or reused device ID.
        eq(p.route(1, SOUTH, true, false, 0, menu, SOUTH), SOUTH);
        eq(p.route(1, SOUTH, true, false, 0, null, SOUTH), GAME);
        eq(p.route(1, SOUTH, true, false, 0, menu, SOUTH), SOUTH);
        p.removeDevice(1);
        eq(p.route(1, SOUTH, false, true, 0, null, SOUTH), GAME);
    }
}

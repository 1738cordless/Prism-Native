package dev.nxnative.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * The Button mapping editor (PadMap): a row per Switch button with the controller button that presses it; a tap waits for a press on the controller ("press a
 * button") and puts that button there, swapping with the one it replaces. Save stores the map (DM_PAD_MAP for the next start), Reset to default drops it.
 * Settings has the default for every game; a game's own (Game settings) wins. The on-screen controls are not changed.
 */
final class PadMapUi {
    private PadMapUi() {}

    /** Settings › Button mapping: Default mapping + per-controller profiles (Switch vs Xbox vs PlayStation / external pads). */
    static void forDefault(Activity a, Runnable done) {
        java.util.List<DevicePadMap.Entry> pads = DevicePadMap.list(a);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(Ui.small(a, "Map the global default, or give each connected / external controller its own layout (e.g. Switch vs Xbox). Per-controller profiles apply automatically whenever that controller is used."));

        Ui.Setting defRow = new Ui.Setting(a, "🎮", "Default mapping (all controllers)", null)
                .value(PadMap.summary(Prefs.padMap(a)))
                .chevron(a);
        Ui.add(box, defRow.view, 10);
        menuLayout(a, box);

        if (!pads.isEmpty()) Ui.add(box, Ui.small(a, "Controllers"), 12);
        AlertDialog[] dlgRef = {null};
        defRow.view.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            editDefault(a, done);
        });
        for (DevicePadMap.Entry p : pads) {
            String kind = (p.external ? "External" : "Built-in") + (p.connected ? " · Connected" : " · Saved");
            Ui.Setting row = new Ui.Setting(a, p.external ? "🕹️" : "📱", p.name, v -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                editDevice(a, p, () -> { done.run(); forDefault(a, done); });
            }).value(kind + "\n" + DevicePadMap.summary(p.spec)).chevron(a);
            Ui.add(box, row.view, 2);
        }
        dlgRef[0] = Ui.sheet(a, "Button mapping", box).setNegativeButton("Close", null).show();
    }

    private static void editDefault(Activity a, Runnable done) {
        edit(a, "Default button mapping", "For every game and controller without its own mapping.", Prefs.padMap(a), 0, false,
                spec -> { Prefs.padMapDefault(a, spec); DevicePadMap.bumpGeneration(a); done.run(); },
                "Reset to default", () -> { Prefs.padMapReset(a); DevicePadMap.bumpGeneration(a); done.run(); });
    }

    private static void editDevice(Activity a, DevicePadMap.Entry p, Runnable done) {
        String note = "Applies automatically whenever \"" + p.name + "\" is connected (even mid-game). Pick a preset below or tap any Switch button to rebind.";
        // Initialize an unconfigured controller from the active default mapping (not positional Switch defaults),
        // and always persist the shown layout on Save so confirming a profile never silently clears it back to default.
        String initial = (p.spec == null || p.spec.isEmpty()) ? Prefs.padMap(a) : p.spec;
        edit(a, p.name, note, initial, 0, true,
                spec -> { DevicePadMap.save(a, p.key, p.name, p.external, spec); done.run(); },
                "Use default", () -> { DevicePadMap.clear(a, p.key); done.run(); });
    }

    /** Game settings / in-game panel › Button mapping: this game's own, plus direct access to per-controller profiles (live!). */
    static void forGame(Activity a, Game g, Runnable done) {
        java.util.List<DevicePadMap.Entry> pads = DevicePadMap.list(a);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(Ui.small(a, "Map buttons for " + g.name + " only, or configure a specific external/built-in controller (takes effect immediately, even mid-game)."));

        AlertDialog[] dlgRef = {null};
        Ui.Setting gameRow = new Ui.Setting(a, "🎮", g.name + " mapping", v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            editForGame(a, g, done);
        }).value(PadMap.gameLabel(Prefs.ownPadMap(a, g.titleId), Prefs.padMap(a, g.titleId))).chevron(a);
        Ui.add(box, gameRow.view, 10);
        menuLayout(a, box);

        if (!pads.isEmpty()) Ui.add(box, Ui.small(a, "Controllers (live)"), 12);
        for (DevicePadMap.Entry p : pads) {
            String kind = (p.external ? "External" : "Built-in") + (p.connected ? " · Connected" : " · Saved");
            Ui.Setting row = new Ui.Setting(a, p.external ? "🕹️" : "📱", p.name, v -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                editDevice(a, p, () -> { done.run(); forGame(a, g, done); });
            }).value(kind + "\n" + DevicePadMap.summary(p.spec)).chevron(a);
            Ui.add(box, row.view, 2);
        }
        dlgRef[0] = Ui.sheet(a, "Button mapping · " + g.name, box).setNegativeButton("Close", null).show();
    }

    private static void menuLayout(Activity a, LinearLayout box) {
        Ui.Setting row = new Ui.Setting(a, "🎮", "Use Switch layout app-wide", null)
                .value("On: East confirms, South goes back across Home, settings, menus, and in-game overlays. Off: Xbox style in menus.")
                .toggle(a, DevicePadMap.switchMenus(a), (v, checked) -> DevicePadMap.switchMenus(a, checked));
        Ui.add(box, row.view, 8);
    }

    private static void editForGame(Activity a, Game g, Runnable done) {
        String id = g.titleId;
        edit(a, "Button mapping · " + g.name, "For " + g.name + " only. Reset: back to Settings' mapping.", Prefs.padMap(a, id),
                0 /* PEANUTS: Xbox button label swap removed */, false,
                spec -> { Prefs.padMap(a, id, spec); DevicePadMap.bumpGeneration(a); done.run(); },
                "Reset to default", () -> { Prefs.padMap(a, id, null); DevicePadMap.bumpGeneration(a); done.run(); });
    }

    /** The value a settings row shows */
    static String label(Activity a, String titleId) {
        if (titleId == null) {
            String base = PadMap.summary(Prefs.padMap(a));
            int n = DevicePadMap.savedCount(a);
            return n == 0 ? base : base + " · " + n + (n == 1 ? " controller profile" : " controller profiles");
        }
        return PadMap.gameLabel(Prefs.ownPadMap(a, titleId), Prefs.padMap(a, titleId));
    }

    private static void edit(Activity a, String title, String note, String spec, int labelled, boolean alwaysSaveFull, Consumer<String> save, String resetName, Runnable reset) {
        final PadMap[] holder = { PadMap.parse(spec, labelled) };
        dev.peanuts.ui.Sheet.Body box = new dev.peanuts.ui.Sheet.Body(a);
        box.text(note + " Tap a Switch button, then press the controller button for it.");
        Ui.Setting[] rows = new Ui.Setting[PadMap.SWITCH.length];
        Runnable refresh = () -> { for (int sw : PadMap.EDIT_ORDER) rows[sw].value("Controller: " + holder[0].pressedBy(sw)); };

        // Quick layout presets (Nintendo / Switch vs Xbox vs PlayStation South-confirm)
        Ui.Setting presetRow = new Ui.Setting(a, "⚡", "Quick layout preset", v -> {
            String[] names = {
                    "Nintendo / Switch layout (East = A, South = B)",
                    "Xbox layout (A/B & X/Y match Xbox labels)",
                    "PlayStation / South-confirm (South = A, East = B)"
            };
            new PadFocus.Builder(a).hostMenu().setTitle("Apply layout preset")
                    .setItems(names, (d, w) -> {
                        String ps = w == 1 ? DevicePadMap.presetXbox() : w == 2 ? DevicePadMap.presetSouthConfirm() : DevicePadMap.presetNintendo();
                        holder[0] = PadMap.parse(ps, 0);
                        for (int i = 0; i < PadMap.STANDARD; i++) holder[0].set[i] = true;
                        refresh.run();
                    })
                    .setNegativeButton("Cancel", null).show();
        }).value("Switch · Xbox · PlayStation").chevron(a);
        Ui.add(box, presetRow.view, 8);

        for (int sw : PadMap.EDIT_ORDER) {
            rows[sw] = new Ui.Setting(a, "🎮", "Switch " + PadMap.SWITCH_NAMES[sw], v -> capture(a, sw, src -> { holder[0].assign(src, sw); refresh.run(); })).chevron(a);
            box.row(rows[sw].view);
        }
        refresh.run();
        Ui.sheet(a, title, box).setPositiveButton("Save", (x, w) -> {
                    if (alwaysSaveFull) for (int i = 0; i < PadMap.STANDARD; i++) holder[0].set[i] = true;
                    save.accept(holder[0].edited() ? holder[0].spec() : "");
                })
                .setNeutralButton(resetName, (x, w) -> reset.run()).setNegativeButton("Cancel", null).show();
    }

    /** Waits for one controller button (a key, an analog trigger past half way, or the hat) and hands its source on; Back or Cancel ends it */
    private static void capture(Activity a, int sw, java.util.function.IntConsumer picked) {
        FrameLayout f = new FrameLayout(a);
        TextView t = Ui.small(a, "Press the controller button for Switch " + PadMap.SWITCH_NAMES[sw] + ".");
        t.setTextSize(16);
        f.addView(t);
        f.setFocusable(true);
        f.setFocusableInTouchMode(true);
        AlertDialog d = Ui.sheet(a, "Switch " + PadMap.SWITCH_NAMES[sw], f).setNegativeButton("Cancel", null).create();
        boolean[] done = {false};
        java.util.function.IntConsumer take = src -> {
            if (done[0] || src < 0) return;
            done[0] = true;
            picked.accept(src);
            d.dismiss();
        };
        d.setOnKeyListener((x, code, e) -> {   // before the dialog's views: the D-pad would move the focus, B would close it
            if (a instanceof GameActivity && GameActivity.gamepad(e.getSource())
                    && ((GameActivity) a).routeHostPad(e, d) == HostMenuPad.EAT) return true;
            int src = PadMap.sourceOfKey(code);
            if (src < 0) return false;   // Back, a keyboard key: the dialog's own
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) take.accept(src);
            return true;
        });
        f.setOnGenericMotionListener((v, e) -> {
            if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || e.getAction() != MotionEvent.ACTION_MOVE) return false;
            if (Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > 0.5f) take.accept(PadMap.source("BUTTON_L2"));
            else if (Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > 0.5f) take.accept(PadMap.source("BUTTON_R2"));
            else if (e.getAxisValue(MotionEvent.AXIS_HAT_X) < -0.5f) take.accept(PadMap.source("DPAD_LEFT"));
            else if (e.getAxisValue(MotionEvent.AXIS_HAT_X) > 0.5f) take.accept(PadMap.source("DPAD_RIGHT"));
            else if (e.getAxisValue(MotionEvent.AXIS_HAT_Y) < -0.5f) take.accept(PadMap.source("DPAD_UP"));
            else if (e.getAxisValue(MotionEvent.AXIS_HAT_Y) > 0.5f) take.accept(PadMap.source("DPAD_DOWN"));
            return true;
        });
        d.setOnShowListener(x -> f.requestFocus());
        d.show();
    }
}

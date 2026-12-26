package dev.onyx.ui;

import android.app.Activity;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Guarantees that controller focus (and the breathing cyan Nintendo Switch cursor) is immediately
 * active when ANY screen, Activity, or Dialog opens — even when Android initializes a newly launched
 * window in touch mode ({@code isInTouchMode() == true}).
 *
 * Without this, calling {@code view.requestFocus()} on a newly opened Activity silently fails until
 * the user presses a controller button. With {@link #focusNow(View)}, the initial target receives
 * real focus on Frame 1 (so pressing A or D-pad acts immediately on the very first input!) while
 * automatically restoring {@code focusableInTouchMode = false} the moment focus moves away, keeping
 * single-tap touch interaction 100% intact.
 */
public final class SwitchFocus {
    private SwitchFocus() {}

    private static final WeakHashMap<View, Boolean> ARMED_WINDOWS = new WeakHashMap<>();

    /** Returns true if a physical gamepad or D-pad controller is currently attached to the device. */
    public static boolean hasGamepad() {
        try {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice dev = InputDevice.getDevice(id);
                if (dev == null) continue;
                int src = dev.getSources();
                if ((src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                        || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                        || (src & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Immediately focuses {@code target} so the Switch cursor is visible and ready on Frame 1,
     * even if Android started the Activity/Dialog window in touch mode.
     */
    public static boolean focusNow(View target) {
        if (target == null || !target.isShown() || !target.isAttachedToWindow()) return false;
        if (!target.isFocusable()) return false;
        if (target.isFocused()) return true;

        // 1. Standard focus request succeeds immediately when not in touch mode.
        if (target.requestFocus() && target.isFocused()) return true;

        // 2. Window is in Android touch mode: arm focusableInTouchMode so focus succeeds on Frame 1!
        //    Because target is already focused once this returns, tapping it still fires onClick on tap #1,
        //    and all other views remain focusableInTouchMode=false so tapping them also works on tap #1.
        final boolean wasInTouch = target.isFocusableInTouchMode();
        if (!wasInTouch) {
            target.setFocusableInTouchMode(true);
            ViewTreeObserver vto = target.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnGlobalFocusChangeListener(new ViewTreeObserver.OnGlobalFocusChangeListener() {
                    @Override public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                        if (newFocus != target) {
                            target.setFocusableInTouchMode(false);
                            ViewTreeObserver live = target.getViewTreeObserver();
                            if (live != null && live.isAlive()) live.removeOnGlobalFocusChangeListener(this);
                        }
                    }
                });
            }
        }
        return target.requestFocus();
    }

    /**
     * Ensures {@code targetSupplier}'s view receives focus both right after layout AND whenever the
     * window regains focus with no focused view (e.g., returning from a dialog or sub-activity).
     */
    public static void ensureOnWindowReady(Window w, Supplier<View> targetSupplier) {
        if (w == null || targetSupplier == null) return;
        View decor = w.getDecorView();
        if (decor == null) return;

        Runnable apply = () -> {
            if (!decor.isAttachedToWindow()) return;
            View cur = w.getCurrentFocus();
            if (cur != null && cur.isShown() && cur.isAttachedToWindow()) return;
            View t = targetSupplier.get();
            if (t != null) focusNow(t);
        };
        decor.post(apply);
        decor.postDelayed(apply, 110);

        if (!Boolean.TRUE.equals(ARMED_WINDOWS.get(decor))) {
            ARMED_WINDOWS.put(decor, Boolean.TRUE);
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
                if (hasFocus) decor.post(apply);
            });
        }
    }

    /** Fallback for any Activity: if nothing has focus after resume, focus its first actionable control. */
    public static void ensureActivityHasFocus(Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        Window w = a.getWindow();
        if (w == null) return;
        View decor = w.getDecorView();
        if (decor == null) return;
        decor.postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            View cur = a.getCurrentFocus();
            if (cur != null && cur.isShown() && cur.isAttachedToWindow()) return;
            View homeTile = QlaunchHome.activeSelectedTile();
            if (homeTile != null && homeTile.isAttachedToWindow() && homeTile.getRootView() == decor) {
                focusNow(homeTile);
                return;
            }
            View first = findFirstActionable(decor);
            if (first != null) focusNow(first);
        }, 140);
    }

    public static View findFirstActionable(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE || !v.isShown()) return null;
        if (v.isFocusable() && v.isEnabled() && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView)
                && !(v instanceof EditText) && (v.isClickable() || v.isSelected())) {
            return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            // Prefer an explicitly selected tab/row first if present in this branch
            for (int i = 0; i < vg.getChildCount(); i++) {
                View ch = vg.getChildAt(i);
                if (ch.isSelected() && ch.isFocusable() && ch.isShown() && ch.isEnabled()) return ch;
            }
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findFirstActionable(vg.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }
}

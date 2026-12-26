package dev.nxnative.android;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ListView;
import android.widget.ScrollView;

import java.util.ArrayList;

/**
 * A controller in the launcher, in the style of the in-game panel (SidePanel): the D-pad moves the View focus (Android's own focus search, so the tile grid moves in
 * two dimensions), A presses what has the focus (Android's confirm), B goes back one level (a dialog cancels, a page returns to the list: MainActivity.dispatchKeyEvent,
 * the dialogs through dev.peanuts.ui.Sheet), L1 / R1 switch a game page's tabs. The focus is drawn as a frame in the app's accent colour (not touch mode, where nothing has the
 * focus): {@link #watch} for a window, the list of a choice dialog through dev.peanuts.ui.Sheet. Touch is unchanged.
 */
public final class PadFocus {
    private PadFocus() {}

    /** The focus frame: a two-tone ring (white outside, dark inside) over a faint accent fill, rounded. Two tones so it shows on anything, the yellow primary buttons
     *  and the dark and cream pages alike: a single accent ring vanished on a button of the same yellow. The same look in a row, a tile, a tab, a button and a dialog's list */
    public static Drawable frame(Context c) {
        return dev.onyx.ui.OnyxDrawables.focusFrame(c, dev.onyx.ui.OnyxTheme.cornerRadiusDp(c, 14));
    }

    /** Whether a key is the controller's back button */
    static boolean isBack(int keyCode) { return keyCode == KeyEvent.KEYCODE_BUTTON_B; }

    /** The step of a tab switch for a shoulder button: -1 (L1), +1 (R1), else 0 */
    static int tabStep(int keyCode) { return keyCode == KeyEvent.KEYCODE_BUTTON_L1 ? -1 : keyCode == KeyEvent.KEYCODE_BUTTON_R1 ? 1 : 0; }

    private static final java.util.WeakHashMap<View, Boolean> WATCHED = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<View, ObjectAnimator> SCROLL_ANIMS = new java.util.WeakHashMap<>();
    private static final PathInterpolator TRACK_EASE = new PathInterpolator(0.18f, 0.90f, 0.22f, 1.0f);

    /**
     * Smoothly tracks the focused view inside any enclosing ScrollView or HorizontalScrollView so the focus
     * outline stays comfortably framed in the viewport (never clipped against headers/edges or teleported).
     */
    private static void smoothTrackFocus(View now) {
        if (now == null || !now.isAttachedToWindow()) return;
        float density = now.getResources().getDisplayMetrics().density;
        for (ViewParent p = now.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollView) {
                final ScrollView sv = (ScrollView) p;
                if (sv.getChildCount() == 0 || dev.onyx.ui.SwitchScrollFocus.isManaged(sv)) continue;
                Runnable glide = () -> {
                    if (!now.isAttachedToWindow() || !sv.isAttachedToWindow() || sv.getHeight() <= 0 || !now.isFocused()) return;
                    View content = sv.getChildAt(0);
                    int vh = sv.getHeight() - sv.getPaddingTop() - sv.getPaddingBottom();
                    int maxY = Math.max(0, content.getHeight() - vh);
                    if (maxY <= 0) return;
                    int curY = sv.getScrollY();
                    int targetY = curY;
                    if (content instanceof android.view.ViewGroup) {
                        android.view.ViewGroup cg = (android.view.ViewGroup) content;
                        android.graphics.Rect r = new android.graphics.Rect(0, 0, now.getWidth(), now.getHeight());
                        try {
                            cg.offsetDescendantRectToMyCoords(now, r);
                        } catch (IllegalArgumentException e) {
                            return;
                        }
                        int[] bounds = { Integer.MAX_VALUE, Integer.MIN_VALUE };
                        dev.onyx.ui.SwitchScrollFocus.findFocusableVerticalBounds(cg, cg, bounds);
                        boolean isTopmost = (bounds[0] != Integer.MAX_VALUE) && (r.top <= bounds[0] + 4);
                        boolean isBottommost = (bounds[1] != Integer.MIN_VALUE) && (r.bottom >= bounds[1] - 4);
                        int margin = Math.max(Math.round(52f * density), Math.min(Math.round(vh * 0.24f), Math.round(120f * density)));
                        if (now.getHeight() + margin * 2 > vh) margin = Math.max(Math.round(20f * density), (vh - now.getHeight()) / 2);
                        if (isTopmost && r.bottom <= vh) {
                            targetY = 0;
                        } else if (isBottommost && r.top >= maxY) {
                            targetY = maxY;
                        } else if (r.top - margin < curY) {
                            targetY = Math.max(0, r.top - margin);
                        } else if (r.bottom + margin > curY + vh) {
                            targetY = Math.min(maxY, r.bottom + margin - vh);
                        }
                    }
                    if (Math.abs(targetY - curY) < 2) return;
                    ObjectAnimator prev = SCROLL_ANIMS.get(sv);
                    if (prev != null) prev.cancel();
                    ObjectAnimator anim = ObjectAnimator.ofInt(sv, "scrollY", curY, targetY);
                    anim.setDuration(135);
                    anim.setInterpolator(TRACK_EASE);
                    SCROLL_ANIMS.put(sv, anim);
                    anim.start();
                };
                sv.post(glide);
            } else if (p instanceof HorizontalScrollView) {
                final HorizontalScrollView hsv = (HorizontalScrollView) p;
                if (hsv.getChildCount() == 0) continue;
                Runnable glideX = () -> {
                    if (!now.isAttachedToWindow() || !hsv.isAttachedToWindow() || hsv.getWidth() <= 0) return;
                    View content = hsv.getChildAt(0);
                    int vw = hsv.getWidth();
                    int maxX = Math.max(0, content.getWidth() + hsv.getPaddingLeft() + hsv.getPaddingRight() - vw);
                    if (maxX <= 0) return;
                    int[] vLoc = new int[2], svLoc = new int[2];
                    now.getLocationInWindow(vLoc);
                    hsv.getLocationInWindow(svLoc);
                    int visL = vLoc[0] - svLoc[0];
                    int visR = visL + now.getWidth();
                    int margin = Math.max(Math.round(36f * density), Math.min(Math.round(vw * 0.20f), Math.round(100f * density)));
                    int delta = 0;
                    if (visL < margin) delta = visL - margin;
                    else if (visR > vw - margin) delta = visR - (vw - margin);
                    if (delta == 0) return;
                    int curX = hsv.getScrollX();
                    int targetX = Math.max(0, Math.min(maxX, curX + delta));
                    if (Math.abs(targetX - curX) < 2) return;
                    ObjectAnimator prev = SCROLL_ANIMS.get(hsv);
                    if (prev != null) prev.cancel();
                    ObjectAnimator anim = ObjectAnimator.ofInt(hsv, "scrollX", curX, targetX);
                    anim.setDuration(165);
                    anim.setInterpolator(TRACK_EASE);
                    SCROLL_ANIMS.put(hsv, anim);
                    anim.start();
                };
                if (hsv.getWidth() > 0 && now.getWidth() > 0) glideX.run();
                else hsv.post(glideX);
            }
        }
    }

    /** Puts the frame on whatever has the focus in this window, and takes it off the one that lost it */
    public static void watch(Window w) {
        if (w == null) return;
        View decor = w.getDecorView();
        if (Boolean.TRUE.equals(WATCHED.get(decor))) return;
        WATCHED.put(decor, Boolean.TRUE);
        final View[] lit = new View[1];
        final Drawable[] old = new Drawable[1];
        final Drawable[] added = new Drawable[1];
        final View.OnAttachStateChangeListener[] detach = new View.OnAttachStateChangeListener[1];
        final Runnable clear = () -> {
            View v = lit[0];
            if (v == null) return;
            if (detach[0] != null) { v.removeOnAttachStateChangeListener(detach[0]); detach[0] = null; }
            if (v.getForeground() == added[0]) v.setForeground(old[0]);
            v.invalidate();
            lit[0] = null; old[0] = null; added[0] = null;
        };
        decor.getViewTreeObserver().addOnTouchModeChangeListener(inTouch -> { if (inTouch && !dev.onyx.ui.SwitchFocus.hasGamepad()) clear.run(); });
        dev.peanuts.ui.FocusFrame.watch(decor, (was, now) -> {   // PEANUTS: one watcher per window: a relaunch that keeps the window (a chosen theme) left two, which put each other's frames back (dev.peanuts.ui.FocusFrame)
            clear.run();
            if (now == null || (now.isInTouchMode() && !dev.onyx.ui.SwitchFocus.hasGamepad()) || now instanceof EditText || now instanceof ListView
                    || now instanceof HorizontalScrollView || now instanceof ScrollView) return;
            if (dev.onyx.ui.QlaunchHome.OWN_FOCUS_TAG.equals(now.getTag())) return;   // ONYX: Switch qlaunch draws its own pixel-aligned pulsing cyan cursor
            now.setDefaultFocusHighlightEnabled(false);
            lit[0] = now;
            old[0] = now.getForeground();
            now.setForeground(dev.peanuts.ui.FocusFrame.at(now, frame(now.getContext())));   // PEANUTS: where the view shows, also on a one-line button or tab, whose text scrolls far (dev.peanuts.ui.FocusFrame)
            added[0] = now.getForeground();
            View.OnAttachStateChangeListener dl = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { clear.run(); }
            };
            detach[0] = dl;
            now.addOnAttachStateChangeListener(dl);
            smoothTrackFocus(now);
        });
    }

    /** Every focusable view under root, in focus order */
    static ArrayList<View> focusables(View root) { return root.getFocusables(View.FOCUS_FORWARD); }

    /** The view a page opens its focus on: the selected one (a tab), else the first */
    static View first(ArrayList<View> l) {
        for (View v : l) if (v.isSelected()) return v;
        return l.isEmpty() ? null : l.get(0);
    }
    /** App-owned game dialogs use the same physical bindings as the host panel, not the guest applets'. */
    @SuppressWarnings("deprecation") // Dialog.onBackPressed respects setCancelable, unlike Dialog.cancel.
    public static void hostDialog(Activity a, AlertDialog d) {
        if (!(a instanceof GameActivity)) return;
        GameActivity game = (GameActivity) a;
        d.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { game.hostDialogOpened(); }
            @Override public void onViewDetachedFromWindow(View v) {}
        });
        d.setOnKeyListener((di, raw, e) -> {
            if (!GameActivity.gamepad(e.getSource())) return false;
            int key = game.routeHostPad(e, d);
            if (key == HostMenuPad.EAT) return true;
            if (!HostMenuPad.face(key)) return false;
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                if (key == HostMenuPad.EAST) d.onBackPressed();
                else {
                    d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
                    d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
                }
            }
            return true;
        });
    }

    static AlertDialog showHostDialog(Activity a, AlertDialog.Builder b) {
        AlertDialog d = b.create();
        hostDialog(a, d);
        d.show();
        return d;
    }

    /** An AlertDialog builder whose dialogs work with a controller: B cancels, the focus frame shows, a choice list shows its selection */
    static class Builder extends AlertDialog.Builder {
        private final Context owner;
        private boolean hostMenu;
        Builder(Context c) { super(c); owner = c; }
        Builder(Context c, int theme) { super(c, theme); owner = c; }
        Builder hostMenu() { hostMenu = true; return this; }

        // PEANUTS begin: a confirm button that does something clicks (dev.peanuts.ui.Feel; an OK without a listener stays as quiet as Cancel)
        @Override public Builder setPositiveButton(CharSequence text, android.content.DialogInterface.OnClickListener l) { super.setPositiveButton(text, dev.peanuts.ui.Feel.confirm(l)); return this; }
        // PEANUTS end

        @Override public AlertDialog create() {
            AlertDialog d = super.create();
            dev.peanuts.ui.Feel.dialog(d);   // PEANUTS: a choice picked in the dialog's list clicks
            if (hostMenu && owner instanceof GameActivity) hostDialog((Activity) owner, d);
            else d.setOnKeyListener((di, k, e) -> {
                if (!isBack(k)) return false;
                if (e.getAction() == KeyEvent.ACTION_UP) di.cancel();
                return true;
            });
            Window w = d.getWindow();
            if (w != null) {
                View decor = w.getDecorView();
                if (decor != null) {
                    decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override public void onViewAttachedToWindow(View v) {
                            dev.onyx.ui.OnyxTheme.styleDialog(d);
                            watch(w);
                            v.post(() -> dev.onyx.ui.OnyxTheme.styleDialog(d));
                        }
                        @Override public void onViewDetachedFromWindow(View v) {}
                    });
                }
            }
            return d;
        }

        @Override public AlertDialog show() {
            AlertDialog d = super.show();
            dev.onyx.ui.OnyxTheme.styleDialog(d);
            Window w = d.getWindow();
            if (w != null) watch(w);
            ListView l = d.getListView();
            if (l != null) l.setSelector(frame(d.getContext()));
            View f = d.getCurrentFocus();
            if (f != null && !f.isInTouchMode() && w != null) f.requestFocus();   // the frame shows on what the dialog focused first
            return d;
        }
    }
}

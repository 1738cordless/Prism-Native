package dev.onyx.ui;

import android.graphics.Rect;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;

import java.util.WeakHashMap;

import dev.peanuts.ui.PUi;

/**
 * Buttery 60/90/120/144 Hz Nintendo Switch cursor-tracking helper for vertical {@link ScrollView}s.
 *
 * Uses a single Choreographer frame-rate-independent exponential spring per ScrollView (zero
 * per-press ValueAnimator allocation or restart hitch when holding D-pad/stick), caches focusable
 * vertical bounds to avoid walking the view tree on every press, cancels cleanly on touch input,
 * and snaps cleanly to {@code scrollY = 0} or {@code maxScroll} on topmost/bottommost rows.
 */
public final class SwitchScrollFocus {
    private SwitchScrollFocus() {}

    /** Exponential chase rate (1/s): ~95% settled in ~115 ms, silky continuous glide during rapid D-pad holds. */
    private static final float CHASE_RATE = 26f;

    private static final class State implements Choreographer.FrameCallback {
        final ScrollView sv;
        float curY;
        int targetY;
        long lastFrameNs;
        boolean running;

        // Cached focusable bounds to avoid walking the entire view hierarchy on every D-pad press
        int cachedContentH = -1;
        int cachedChildCount = -1;
        int minTop = Integer.MAX_VALUE;
        int maxBot = Integer.MIN_VALUE;
        int margin;
        boolean attached, registered;
        ViewTreeObserver.OnGlobalFocusChangeListener focusListener;

        State(ScrollView sv) { this.sv = sv; }

        void invalidateBounds() {
            cachedContentH = -1;
            cachedChildCount = -1;
            minTop = Integer.MAX_VALUE;
            maxBot = Integer.MIN_VALUE;
        }

        void startTo(int target) {
            if (!running) {
                curY = sv.getScrollY();
                lastFrameNs = 0L;
            }
            targetY = target;
            if (Math.abs(targetY - curY) <= 1.5f) {
                stop();
                sv.scrollTo(0, targetY);
                return;
            }
            if (!running) {
                running = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        void stop() {
            if (running) {
                running = false;
                Choreographer.getInstance().removeFrameCallback(this);
            }
            lastFrameNs = 0L;
        }

        @Override public void doFrame(long frameTimeNanos) {
            if (!running || !sv.isAttachedToWindow()) {
                running = false;
                return;
            }
            float dt = lastFrameNs == 0L
                    ? (1f / 60f)
                    : Math.max(0.001f, Math.min(0.050f, (frameTimeNanos - lastFrameNs) * 1e-9f));
            lastFrameNs = frameTimeNanos;

            float diff = targetY - curY;
            if (Math.abs(diff) <= 0.75f) {
                curY = targetY;
                sv.scrollTo(0, targetY);
                running = false;
                return;
            }
            float alpha = 1f - (float) Math.exp(-CHASE_RATE * dt);
            curY += diff * alpha;
            sv.scrollTo(0, Math.round(curY));
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private static final WeakHashMap<ScrollView, State> STATES = new WeakHashMap<>();

    /** True when SwitchScrollFocus owns smooth focus tracking for this ScrollView (so Android/PadFocus won't fight it). */
    public static boolean isManaged(ScrollView sv) {
        return sv != null && STATES.containsKey(sv);
    }

    public static void attach(ScrollView sv) {
        if (sv == null) return;
        attach(sv, PUi.dp(sv.getContext(), 44));
    }

    public static void attach(ScrollView sv, int marginPx) {
        if (sv == null) return;
        sv.setSmoothScrollingEnabled(false);   // prevent Android's OverScroller from fighting our spring
        State state = STATES.get(sv);
        if (state == null) {
            state = new State(sv);
            STATES.put(sv, state);
        }
        final State st = state;
        st.margin = Math.max(0, marginPx);
        st.invalidateBounds();
        if (st.attached) return;
        st.attached = true;

        // Cancel spring immediately if the user grabs the ScrollView with touch
        sv.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) st.stop();
            return false;
        });

        st.focusListener = (oldFocus, newFocus) -> {
            if (newFocus == null || !sv.isAttachedToWindow()) return;
            if (!isDescendant(newFocus, sv)) return;
            if (sv.getHeight() > 0) {
                ensureVisible(sv, newFocus, st.margin);
            } else {
                sv.post(() -> {
                    if (newFocus.isFocused() && sv.isAttachedToWindow()) {
                        ensureVisible(sv, newFocus, st.margin);
                    }
                });
            }
        };
        sv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                if (!st.registered) {
                    v.getViewTreeObserver().addOnGlobalFocusChangeListener(st.focusListener);
                    st.registered = true;
                }
            }
            @Override public void onViewDetachedFromWindow(View v) {
                st.stop();
                if (st.registered) {
                    ViewTreeObserver vto = v.getViewTreeObserver();
                    if (vto.isAlive()) vto.removeOnGlobalFocusChangeListener(st.focusListener);
                    st.registered = false;
                }
            }
        });
        if (sv.isAttachedToWindow() && !st.registered) {
            sv.getViewTreeObserver().addOnGlobalFocusChangeListener(st.focusListener);
            st.registered = true;
        }
    }

    /** Reset scroll spring and cached bounds when a ScrollView's page content is swapped (e.g. category switch). */
    public static void reset(ScrollView sv) {
        if (sv == null) return;
        State st = STATES.get(sv);
        if (st != null) {
            st.stop();
            st.invalidateBounds();
        }
        sv.scrollTo(0, 0);
    }

    /** Smoothly glides any ScrollView to targetY using the same Choreographer spring. */
    public static void glideTo(ScrollView sv, int targetY) {
        if (sv == null || !sv.isAttachedToWindow()) return;
        State st = STATES.get(sv);
        if (st == null) {
            st = new State(sv);
            STATES.put(sv, st);
        }
        st.startTo(Math.max(0, targetY));
    }

    public static void ensureVisible(ScrollView sv, View target, int margin) {
        if (!sv.isAttachedToWindow() || !target.isAttachedToWindow() || sv.getChildCount() == 0) return;
        View content = sv.getChildAt(0);
        if (!(content instanceof ViewGroup) || !isDescendant(target, content)) return;
        ViewGroup contentGroup = (ViewGroup) content;

        int visibleH = sv.getHeight() - sv.getPaddingTop() - sv.getPaddingBottom();
        if (visibleH <= 0) {
            sv.post(() -> ensureVisible(sv, target, margin));
            return;
        }

        Rect r = new Rect(0, 0, target.getWidth(), target.getHeight());
        try {
            contentGroup.offsetDescendantRectToMyCoords(target, r);
        } catch (IllegalArgumentException e) {
            return;
        }

        State st = STATES.get(sv);
        if (st == null) { st = new State(sv); STATES.put(sv, st); }

        int curScrollY = st.running ? st.targetY : sv.getScrollY();
        int contentH = content.getHeight();
        int maxScroll = Math.max(0, contentH - visibleH);
        int pad = Math.min(margin, Math.max(0, (visibleH - r.height()) / 2));

        // Cache top/bottom focusable bounds per layout size so rapid D-pad navigation does zero tree walks
        int childCount = contentGroup.getChildCount();
        if (st.cachedContentH != contentH || st.cachedChildCount != childCount) {
            int[] edgeBounds = { Integer.MAX_VALUE, Integer.MIN_VALUE };
            findFocusableVerticalBounds(contentGroup, contentGroup, edgeBounds);
            st.minTop = edgeBounds[0];
            st.maxBot = edgeBounds[1];
            st.cachedContentH = contentH;
            st.cachedChildCount = childCount;
        }
        boolean isTopmost = (st.minTop != Integer.MAX_VALUE) && (r.top <= st.minTop + 4);
        boolean isBottommost = (st.maxBot != Integer.MIN_VALUE) && (r.bottom >= st.maxBot - 4);

        int desiredY = curScrollY;
        if (isTopmost && r.bottom <= visibleH) {
            desiredY = 0;
        } else if (isBottommost && r.top >= maxScroll) {
            desiredY = maxScroll;
        } else if (r.top - pad < curScrollY) {
            desiredY = Math.max(0, r.top - pad);
        } else if (r.bottom + pad > curScrollY + visibleH) {
            desiredY = Math.min(maxScroll, r.bottom + pad - visibleH);
        }
        desiredY = Math.max(0, Math.min(maxScroll, desiredY));
        if (desiredY == sv.getScrollY() && !st.running) return;
        st.startTo(desiredY);
    }

    /** Finds the minimum top and maximum bottom (in content coordinates) of all visible focusable items inside root. */
    public static void findFocusableVerticalBounds(ViewGroup content, View node, int[] outMinTopMaxBot) {
        if (node == null || node.getVisibility() != View.VISIBLE) return;
        if (node != content && node.isFocusable() && node.isEnabled()
                && !(node instanceof ScrollView) && node.getHeight() > 0) {
            Rect r = new Rect(0, 0, node.getWidth(), node.getHeight());
            try {
                content.offsetDescendantRectToMyCoords(node, r);
                if (r.top < outMinTopMaxBot[0]) outMinTopMaxBot[0] = r.top;
                if (r.bottom > outMinTopMaxBot[1]) outMinTopMaxBot[1] = r.bottom;
            } catch (IllegalArgumentException ignored) {}
            if (node instanceof ViewGroup && ((ViewGroup) node).getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
                return;
            }
        }
        if (node instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) node;
            if (vg.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return;
            for (int i = 0; i < vg.getChildCount(); i++) {
                findFocusableVerticalBounds(content, vg.getChildAt(i), outMinTopMaxBot);
            }
        }
    }

    private static boolean isDescendant(View child, View ancestor) {
        for (View v = child; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == ancestor) return true;
        }
        return false;
    }
}

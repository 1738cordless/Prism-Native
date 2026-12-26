package dev.onyx.ui;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Full-width Switch-style bottom sheet with pinned header/footer and an independently scrolling option list. */
public final class QlaunchMenu {
    private QlaunchMenu() {}

    private static final PathInterpolator SWITCH_EASE = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f);

    public static final class Entry {
        static final int KIND_SECTION = 0;
        static final int KIND_CHOICE = 1;
        static final int KIND_TOGGLE = 2;
        static final int KIND_ACTION = 3;

        final int kind;
        final String label;
        final String subtitle;
        boolean state;
        final Runnable onSelect;
        final Consumer<Boolean> onToggle;

        private Entry(int kind, String label, String subtitle, boolean state, Runnable onSelect, Consumer<Boolean> onToggle) {
            this.kind = kind;
            this.label = label;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.state = state;
            this.onSelect = onSelect;
            this.onToggle = onToggle;
        }

        public static Entry section(String label) {
            return new Entry(KIND_SECTION, label, null, false, null, null);
        }

        public static Entry choice(String label, String subtitle, boolean selected, Runnable onSelect) {
            return new Entry(KIND_CHOICE, label, subtitle, selected, onSelect, null);
        }

        public static Entry toggle(String label, String subtitle, boolean checked, Consumer<Boolean> onToggle) {
            return new Entry(KIND_TOGGLE, label, subtitle, checked, null, onToggle);
        }

        public static Entry action(String label, String subtitle, Runnable onSelect) {
            return new Entry(KIND_ACTION, label, subtitle, false, onSelect, null);
        }
    }

    public static final class Options {
        public String shoulderBadge;
        public Runnable onL1;
        public Runnable onR1;
        public Runnable onDismiss;
    }

    public static void show(Activity a, String title, List<Entry> entries, Options opts) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp > hDp;
        Typeface swFont = OnyxTheme.switchFont(a);
        int chromeInset = PUi.dp(a, landscape ? wDp * .0234f : 12);
        int labelInset = PUi.dp(a, landscape ? wDp * .030f : 10);
        int chromeHeight = PUi.dp(a, landscape ? Math.max(36, hDp * .10f) : 44);
        int ruleColor = pal.dark ? 0xFF9D9D9D : 0xFF646464;

        final android.os.Handler stickHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        final int[] stickDir = {0};
        final Runnable[] stickRepeat = {null};
        Dialog dlg = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @Override public boolean dispatchKeyEvent(KeyEvent raw) {
                KeyEvent e = OnyxTheme.appKeyEvent(a, raw);
                return super.dispatchKeyEvent(e) || e != raw;
            }
            @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
                if ((ev.getSource() & android.view.InputDevice.SOURCE_JOYSTICK) != 0
                        && ev.getAction() == MotionEvent.ACTION_MOVE) {
                    float hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y);
                    float ly = ev.getAxisValue(MotionEvent.AXIS_Y);
                    float y = Math.abs(hy) > 0.5f ? hy : ly;
                    int dir = y < -0.55f ? -1 : (y > 0.55f ? 1 : 0);
                    if (dir != stickDir[0]) {
                        stickDir[0] = dir;
                        if (stickRepeat[0] != null) stickHandler.removeCallbacks(stickRepeat[0]);
                        if (dir != 0) {
                            final int code = dir < 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN;
                            dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
                            dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
                            stickRepeat[0] = new Runnable() {
                                @Override public void run() {
                                    if (!isShowing() || stickDir[0] != dir) return;
                                    dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
                                    dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
                                    stickHandler.postDelayed(this, 95);
                                }
                            };
                            stickHandler.postDelayed(stickRepeat[0], 260);
                        }
                    }
                    return true;
                }
                return super.dispatchGenericMotionEvent(ev);
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout backdrop = new FrameLayout(a);
        backdrop.setBackgroundColor(0xB516202A);
        backdrop.setClickable(true);
        backdrop.setFocusable(false);
        backdrop.setAlpha(0f);

        int topPeekPx = PUi.dp(a, landscape ? hDp * .07f : 40);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(pal.bg);
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setElevation(PUi.dp(a, 16));
        panel.setClipChildren(true);
        panel.setClipToPadding(true);

        FrameLayout panelShell = new FrameLayout(a);
        panelShell.setClipChildren(true);
        panelShell.setClipToPadding(true);
        panelShell.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int corner = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 8));
            int extra = Math.max(0, corner - chromeInset - labelInset);
            v.setPadding(cut.left + extra, Math.max(0, cut.top - topPeekPx), cut.right + extra, cut.bottom);
            return in;
        });

        // ---- 1. SWITCH BOTTOM-SHEET HEADER ----
        LinearLayout header = PUi.row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(chromeInset + labelInset, 0, chromeInset + labelInset, 0);

        TextView titleTv = new TextView(a);
        titleTv.setText(title);
        titleTv.setTextSize(landscape ? Math.max(16, hDp * .038f) : 19);
        titleTv.setTextColor(pal.fg);
        titleTv.setTypeface(swFont);
        titleTv.setSingleLine(true);
        header.addView(titleTv, PUi.weight());
        panel.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, chromeHeight));

        View topLine = new View(a);
        topLine.setBackgroundColor(ruleColor);
        panel.addView(topLine, sheetRule(chromeInset));

        // ---- 2. SCROLLABLE CENTERED SWITCH OPTIONS LIST (strictly clipped between header & footer + smooth comfort-zone tracking) ----
        ScrollView scroll = new ScrollView(a) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) { return 0; }
        };
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setScrollBarSize(Math.max(2, PUi.dp(a, 2)));
        scroll.setVerticalScrollbarThumbDrawable(PUi.round(pal.dark ? 0xFF666666 : 0xFFC6C6C6, PUi.dp(a, 2), 0, 0));
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        final SwitchMotion.SmoothScroller menuScroller = new SwitchMotion.SmoothScroller(scroll);
        final SwitchMotion.FocusOverlay menuFocusOverlay = new SwitchMotion.FocusOverlay(a, pal.cyan, pal.cyanBright);
        menuFocusOverlay.setClipView(scroll);
        final float menuCornerPx = PUi.dp(a, 2.5f);

        java.util.function.Consumer<View> smoothTrack = target -> {
            if (target == null || !target.isAttachedToWindow() || scroll.getHeight() <= 0 || scroll.getChildCount() == 0) return;
            int vh = scroll.getHeight();
            int maxY = Math.max(0, scroll.getChildAt(0).getHeight() - vh);
            if (maxY <= 0) return;
            int[] tLoc = new int[2], sLoc = new int[2];
            target.getLocationInWindow(tLoc);
            scroll.getLocationInWindow(sLoc);
            int visTop = tLoc[1] - sLoc[1];
            int visBot = visTop + target.getHeight();
            int margin = Math.min(Math.min(Math.round(vh * 0.19f), PUi.dp(a, 68)),
                    Math.max(0, (vh - target.getHeight()) / 2));
            int delta = 0;
            if (visTop < margin) delta = visTop - margin;
            else if (visBot > vh - margin) delta = visBot - (vh - margin);
            int curY = scroll.getScrollY();
            int wantY = Math.max(0, Math.min(maxY, curY + delta));
            if (Math.abs(wantY - curY) < 2) return;
            menuScroller.glideTo(wantY);
        };

        LinearLayout scrollCenter = new LinearLayout(a);
        scrollCenter.setOrientation(LinearLayout.VERTICAL);
        scrollCenter.setGravity(Gravity.CENTER_HORIZONTAL);
        scrollCenter.setPadding(0, PUi.dp(a, landscape ? .056f * hDp : 14), 0, PUi.dp(a, landscape ? .08f * hDp : 18));
        scrollCenter.setClipChildren(true);
        scrollCenter.setClipToPadding(true);

        int colW = landscape ? PUi.dp(a, wDp * .57f) : ViewGroup.LayoutParams.MATCH_PARENT;
        int rowHeight = PUi.dp(a, landscape ? Math.max(34, hDp * .085f) : 46);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(true);
        list.setClipToPadding(true);

        final List<QlaunchHome.PulsingFrameDrawable> frames = new ArrayList<>();
        final List<View> focusRows = new ArrayList<>();
        final int[] initialFocusIdx = {-1};
        final Runnable[] focusedActivate = { null };
        final boolean[] closing = { false };
        final boolean[] navSoundReady = { false };
        final View[] sheetRef = { null };

        java.util.function.BiConsumer<Long, Runnable> dismissSmooth = (durMs, afterDismiss) -> {
            if (closing[0]) return;
            closing[0] = true;
            View sheet = sheetRef[0];
            if (sheet != null && backdrop.isAttachedToWindow()) {
                backdrop.animate().cancel();
                sheet.animate().cancel();
                backdrop.animate().alpha(0f).setDuration(durMs).setInterpolator(SWITCH_EASE).start();
                sheet.animate().translationY(PUi.dp(a, 54)).alpha(0f).setDuration(durMs).setInterpolator(SWITCH_EASE)
                        .withEndAction(() -> {
                            try { dlg.dismiss(); } catch (Throwable ignored) {}
                            if (afterDismiss != null) afterDismiss.run();
                        }).start();
            } else {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (afterDismiss != null) afterDismiss.run();
            }
        };

        Runnable closeMenu = () -> {
            if (closing[0]) return;
            OnyxSounds.playBack(a);
            dismissSmooth.accept(140L, null);
        };

        Runnable dismissQuiet = () -> dismissSmooth.accept(115L, null);

        int switchBlue = pal.dark ? 0xFF4DA3FF : 0xFF3150F0;
        int rowFillIdle = Color.TRANSPARENT;
        int rowFillFocus = pal.dark ? 0xFF383838 : 0xFFFAFAFA;
        int dividerCol = pal.dark ? 0xFF494949 : 0xFFD1D1D1;
        int sectionBarCol = pal.dark ? 0xFF9E9E9E : 0xFF686868;

        boolean firstSection = true;
        boolean prevWasRow = false;
        for (Entry e : entries) {
            if (e.kind == Entry.KIND_SECTION) {
                if (prevWasRow) {
                    View endDiv = new View(a);
                    endDiv.setBackgroundColor(dividerCol);
                    list.addView(endDiv, sheetRule(PUi.dp(a, 3)));
                }
                LinearLayout sec = PUi.row(a);
                sec.setGravity(Gravity.CENTER_VERTICAL);
                sec.setPadding(PUi.dp(a, 3), PUi.dp(a, firstSection ? 2 : 12), PUi.dp(a, 3), PUi.dp(a, 4));
                firstSection = false;
                prevWasRow = false;

                View bar = new View(a);
                bar.setBackgroundColor(sectionBarCol);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(PUi.dp(a, 3), PUi.dp(a, 15));
                blp.setMarginEnd(PUi.dp(a, 8));
                sec.addView(bar, blp);

                TextView stv = new TextView(a);
                stv.setText(e.label);
                stv.setTextSize(landscape ? Math.max(12, hDp * .030f) : 14);
                stv.setTextColor(pal.fg);
                stv.setTypeface(swFont);
                stv.setSingleLine(true);
                sec.addView(stv, PUi.weight());
                list.addView(sec, PUi.fill());
                continue;
            }
            firstSection = false;

            View topDiv = new View(a);
            topDiv.setBackgroundColor(dividerCol);
            list.addView(topDiv, sheetRule(PUi.dp(a, 3)));
            prevWasRow = true;

            final int fIdx = focusRows.size();
            if (e.kind == Entry.KIND_CHOICE && e.state && initialFocusIdx[0] < 0) {
                initialFocusIdx[0] = fIdx;
            }

            FrameLayout slot = new FrameLayout(a);
            int ringPad = PUi.dp(a, 3);
            slot.setPadding(ringPad, ringPad, ringPad, ringPad);
            slot.setTag(QlaunchHome.OWN_FOCUS_TAG);
            slot.setId(View.generateViewId());
            QlaunchKeyboard.focusableTouchTarget(slot);
            slot.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            slot.setClickable(true);
            slot.setDefaultFocusHighlightEnabled(false);

            QlaunchHome.PulsingFrameDrawable border = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
            frames.add(border);
            slot.setForeground(border);

            LinearLayout row = PUi.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(rowHeight - ringPad * 2 - 1);
            row.setPadding(PUi.dp(a, 9), PUi.dp(a, 3), PUi.dp(a, 9), PUi.dp(a, 3));
            row.setBackgroundColor(rowFillIdle);

            LinearLayout textCol = new LinearLayout(a);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView nameTv = new TextView(a);
            nameTv.setText(e.label);
            nameTv.setTextSize(landscape ? Math.max(13, hDp * .034f) : 16);
            nameTv.setTextColor(e.kind == Entry.KIND_CHOICE && e.state ? switchBlue : pal.fg);
            nameTv.setTypeface(swFont);
            nameTv.setMaxLines(1);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(nameTv, PUi.fill());

            if (!e.subtitle.isEmpty() && e.kind != Entry.KIND_CHOICE) {
                TextView subTv = new TextView(a);
                subTv.setText(e.subtitle);
                subTv.setTextSize(12);
                subTv.setTextColor(pal.fg2);
                subTv.setTypeface(swFont);
                subTv.setMaxLines(1);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                PUi.add(textCol, subTv, 2);
            }
            row.addView(textCol, PUi.weight());

            // Right-side indicator: Solid Switch Blue circle with white checkmark (choice), On/Off (toggle), or Chevron (action)
            TextView toggleStateTv = null;
            if (e.kind == Entry.KIND_CHOICE) {
                CheckGlyphView chk = new CheckGlyphView(a, switchBlue);
                chk.setVisibility(e.state ? View.VISIBLE : View.INVISIBLE);
                int checkSize = PUi.dp(a, landscape ? Math.max(17, hDp * .043f) : 21);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(checkSize, checkSize);
                clp.setMarginStart(PUi.dp(a, 12));
                row.addView(chk, clp);
            } else if (e.kind == Entry.KIND_TOGGLE) {
                toggleStateTv = new TextView(a);
                toggleStateTv.setText(e.state ? "On" : "Off");
                toggleStateTv.setTextSize(14.5f);
                toggleStateTv.setTextColor(e.state ? switchBlue : pal.fg2);
                toggleStateTv.setTypeface(swFont);
                toggleStateTv.setSingleLine(true);
                LinearLayout.LayoutParams tlp = PUi.wrap();
                tlp.setMarginStart(PUi.dp(a, 12));
                row.addView(toggleStateTv, tlp);
            } else {
                TextView chev = new TextView(a);
                chev.setText("›");
                chev.setTextSize(20);
                chev.setTextColor(pal.fg2);
                chev.setTypeface(swFont);
                LinearLayout.LayoutParams clp = PUi.wrap();
                clp.setMarginStart(PUi.dp(a, 10));
                row.addView(chev, clp);
            }

            slot.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final TextView toggleRef = toggleStateTv;
            Runnable activate = () -> {
                OnyxSounds.playClick(a);
                Haptics.play(slot, Haptics.Word.CLICK);
                if (e.kind == Entry.KIND_TOGGLE) {
                    e.state = !e.state;
                    if (toggleRef != null) {
                        toggleRef.setText(e.state ? "On" : "Off");
                        toggleRef.setTextColor(e.state ? switchBlue : pal.fg2);
                    }
                    if (e.onToggle != null) e.onToggle.accept(e.state);
                } else {
                    if (closing[0]) return;
                    // Smooth Switch option-select glide: brief crisp feedback, then slide sheet away and apply sort/action cleanly!
                    row.animate().alpha(0.68f).setDuration(45).withEndAction(() -> {
                        row.setAlpha(1f);
                        dismissSmooth.accept(135L, e.onSelect);
                    }).start();
                }
            };

            slot.setOnFocusChangeListener((v, hasFocus) -> {
                border.setActive(hasFocus);
                row.setBackgroundColor(hasFocus ? rowFillFocus : rowFillIdle);
                if (hasFocus) {
                    menuFocusOverlay.focusTo(v, false, false, menuCornerPx, 0f, navSoundReady[0]);
                    focusedActivate[0] = activate;
                    smoothTrack.accept(v);
                    if (navSoundReady[0]) {
                        OnyxSounds.playNav(a);
                        Haptics.play(v, Haptics.Word.TICK);
                    }
                }
            });
            slot.setOnClickListener(v -> activate.run());

            focusRows.add(slot);
            list.addView(slot, PUi.fill());
        }
        if (prevWasRow) {
            View endDiv = new View(a);
            endDiv.setBackgroundColor(dividerCol);
            list.addView(endDiv, sheetRule(PUi.dp(a, 3)));
        }

        // Strict vertical D-pad loop/clamp inside the Switch sheet (Left/Right stay locked inside sheet)
        for (int i = 0; i < focusRows.size(); i++) {
            View cur = focusRows.get(i);
            cur.setNextFocusLeftId(cur.getId());
            cur.setNextFocusRightId(cur.getId());
            cur.setNextFocusUpId(i > 0 ? focusRows.get(i - 1).getId() : cur.getId());
            cur.setNextFocusDownId(i + 1 < focusRows.size() ? focusRows.get(i + 1).getId() : cur.getId());
        }

        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(colW, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!landscape) listLp.setMargins(chromeInset, 0, chromeInset, 0);
        scrollCenter.addView(list, listLp);
        scroll.addView(scrollCenter, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        int scrollInset = PUi.dp(a, landscape ? wDp * .010f : 4);
        scrollLp.setMargins(scrollInset, 0, scrollInset, 0);
        panel.addView(scroll, scrollLp);

        // ---- 3. FLUSH BOTTOM SWITCH FOOTER: Pro Controller left, (B) Back   (A) OK right ----
        View botLine = new View(a);
        botLine.setBackgroundColor(ruleColor);
        panel.addView(botLine, sheetRule(chromeInset));

        LinearLayout footer = PUi.row(a);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.setPadding(chromeInset + labelInset, 0, chromeInset + labelInset, 0);

        android.widget.ImageView cg = new android.widget.ImageView(a);
        cg.setImageResource(pal.dark ? dev.nxnative.android.R.drawable.ic_sw_procon_dark : dev.nxnative.android.R.drawable.ic_sw_procon_light);
        cg.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int controllerSize = PUi.dp(a, landscape ? Math.max(24, hDp * .062f) : 28);
        footer.addView(cg, new LinearLayout.LayoutParams(controllerSize, controllerSize));

        View fSpacer = new View(a);
        footer.addView(fSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout backWrap = buildFooterChip(a, pal, "B", "Back", swFont, v -> closeMenu.run());
        LinearLayout okWrap = buildFooterChip(a, pal, "A", "OK", swFont, v -> {
            if (focusedActivate[0] != null) focusedActivate[0].run();
        });
        LinearLayout.LayoutParams okLp = PUi.wrap();
        okLp.setMarginStart(PUi.dp(a, 20));
        footer.addView(backWrap, PUi.wrap());
        footer.addView(okWrap, okLp);
        panel.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, chromeHeight));

        for (QlaunchHome.PulsingFrameDrawable f : frames) f.setSilent(true);
        panelShell.addView(menuFocusOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        backdrop.setOnClickListener(v -> closeMenu.run());

        sheetRef[0] = panelShell;
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        plp.topMargin = topPeekPx;
        backdrop.addView(panelShell, plp);

        dlg.setContentView(backdrop, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Set<Integer> pressed = new HashSet<>();
        dlg.setOnKeyListener((d, code, ev) -> {
            boolean released = QlaunchKeyboard.pairedRelease(pressed, ev);
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    if (focusRows.isEmpty()) return true;
                    int index = focusRows.indexOf(dlg.getCurrentFocus());
                    if (index < 0) index = Math.max(0, initialFocusIdx[0]);
                    if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                            int step = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                            int next = Math.max(0, Math.min(focusRows.size() - 1, index + step));
                            focusRows.get(next).requestFocus();
                        }
                    } else if (released) {
                        focusRows.get(index).performClick();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
                case KeyEvent.KEYCODE_BUTTON_B:
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                    if (released) closeMenu.run();
                    return true;
                case KeyEvent.KEYCODE_BUTTON_L1:
                case KeyEvent.KEYCODE_BUTTON_R1:
                    if (!released) return true;
                    Runnable shoulder = opts == null ? null : code == KeyEvent.KEYCODE_BUTTON_L1 ? opts.onL1 : opts.onR1;
                    if (shoulder != null) {
                        OnyxSounds.playClick(a);
                        dismissSmooth.accept(95L, shoulder);
                    } else {
                        closeMenu.run();
                    }
                    return true;
                default:
                    return false;
            }
        });

        dlg.setOnDismissListener(d -> {
            stickHandler.removeCallbacksAndMessages(null);
            menuScroller.cancel();
            menuFocusOverlay.stop();
            for (QlaunchHome.PulsingFrameDrawable f : frames) f.stop();
            if (opts != null && opts.onDismiss != null) opts.onDismiss.run();
        });

        Window w = dlg.getWindow();
        if (w != null) {
            w.setWindowAnimations(0);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            w.setDecorFitsSystemWindows(false);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(attrs);
        }

        dlg.show();

        // Immersive fullscreen flags inside Dialog window so status/nav bars never flash in
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            try {
                android.view.WindowInsetsController ctrl = w.getInsetsController();
                if (ctrl != null) {
                    ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    ctrl.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } catch (Throwable ignored) {}
        }

        backdrop.requestApplyInsets();
        // Slide the sheet in and focus the active option.
        backdrop.animate().alpha(1f).setDuration(140).setInterpolator(SWITCH_EASE).start();
        float startY = PUi.dp(a, 120);
        panelShell.setTranslationY(startY);
        ObjectAnimator slide = ObjectAnimator.ofFloat(panelShell, "translationY", startY, 0f);
        slide.setDuration(175);
        slide.setInterpolator(SWITCH_EASE);
        slide.start();

        if (!focusRows.isEmpty()) {
            int idx = initialFocusIdx[0] >= 0 ? initialFocusIdx[0] : 0;
            View target = focusRows.get(idx);
            target.requestFocus();
            target.post(() -> {
                if (idx > 0 && target.isFocused()) smoothTrack.accept(target);
                target.postDelayed(() -> navSoundReady[0] = true, 120);
            });
        } else {
            navSoundReady[0] = true;
        }
    }

    private static LinearLayout.LayoutParams sheetRule(int inset) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(inset, 0, inset, 0);
        return lp;
    }

    private static LinearLayout buildFooterChip(Activity a, QlaunchHome.Palette pal, String glyph, String label,
                                                Typeface font, View.OnClickListener click) {
        LinearLayout wrap = PUi.row(a);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setOnClickListener(click);
        wrap.setFocusable(false);
        wrap.setFocusableInTouchMode(false);

        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(a, glyph, pal.fg, pal.dark ? 0xFF202020 : 0xFFFFFFFF);
        boolean isShoulder = "L".equals(glyph) || "R".equals(glyph);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                PUi.dp(a, isShoulder ? 27f : 22f), PUi.dp(a, isShoulder ? 21.5f : 22f));
        blp.setMarginEnd(PUi.dp(a, 7.5f));
        wrap.addView(badge, blp);

        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(15.5f);
        tv.setTextColor(pal.fg);
        tv.setTypeface(font);
        tv.setSingleLine(true);
        wrap.addView(tv, PUi.wrap());
        return wrap;
    }

    /** Exact 1:1 Nintendo Switch solid blue circle with crisp white checkmark for the selected Sort / Filter row. */
    private static final class CheckGlyphView extends View {
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        CheckGlyphView(Context c, int circleColor) {
            super(c);
            fillP.setStyle(Paint.Style.FILL);
            fillP.setColor(circleColor);
            strokeP.setStyle(Paint.Style.STROKE);
            strokeP.setColor(Color.WHITE);
            strokeP.setStrokeCap(Paint.Cap.ROUND);
            strokeP.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = Math.min(w, h) * 0.48f;
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, fillP);
            strokeP.setStrokeWidth(Math.max(2f, r * 0.24f));
            path.reset();
            path.moveTo(w * 0.28f, h * 0.52f);
            path.lineTo(w * 0.44f, h * 0.68f);
            path.lineTo(w * 0.74f, h * 0.34f);
            canvas.drawPath(path, strokeP);
        }
    }
}

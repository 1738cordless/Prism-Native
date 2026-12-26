package dev.onyx.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 1:1 Nintendo Switch Horizon OS On-Screen Keyboard (swkbd):
 * - Dimmed translucent backdrop over the current screen
 * - Floating rounded input rectangle centered above the keyboard showing prompt, typed text with
 *   blinking cyan cursor bar, character count, and Clear button
 * - Full-width 5-row Switch keyboard anchored flush to the bottom:
 *     11 character columns + right action column (Backspace (B), Return, Switch Blue OK (+))
 *     Bottom row: Globe, Shift/Caps Lock (with top-left LED dot), #+=, wide Space (Y)
 * - Bottom footer: Switch Joy-Con icon with green P1 LED on the left; (L-press) Shift / Caps Lock,
 *   (X) Cancel, (A) Select on the right
 * - Explicit 2D cursor state (focusRow, focusCol) with breathing cyan focus ring so controller
 *   input never loses focus or drops the first press.
 */
public final class QlaunchKeyboard {
    private QlaunchKeyboard() {}

    private static final int MAX_LEN = 64;
    private static final PathInterpolator SWITCH_EASE = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f);

    private static final String[][] LOWER = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-"},
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "/"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l", ":", "'"},
            {"z", "x", "c", "v", "b", "n", "m", ",", ".", "?", "!"}
    };
    private static final String[][] SHIFT = {
            {"#", "[", "]", "$", "%", "^", "&", "*", "(", ")", "_"},
            {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "@"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "\""},
            {"Z", "X", "C", "V", "B", "N", "M", "<", ">", "+", "="}
    };
    private static final String[][] SYMBOLS = {
            {"!", "@", "#", "$", "%", "^", "&", "*", "(", ")", "_"},
            {"~", "`", "|", "\\", "{", "}", "[", "]", "<", ">", "/"},
            {"+", "-", "=", ":", ";", "'", "\"", ",", ".", "?", "!"},
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", " "}
    };

    public static void show(Activity a, String heading, String initial, Consumer<String> onConfirm) {
        show(a, heading, initial, null, onConfirm);
    }

    public static void show(Activity a, String heading, String initial,
                            List<QlaunchHome.Item> searchableItems, Consumer<String> onConfirm) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        Typeface font = OnyxTheme.switchFont(a);
        boolean dark = pal.dark;
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp >= hDp;

        // Exact Switch Horizon OS swkbd palette (light & dark)
        int trayBg = dark ? 0xFF23252A : 0xFFF4F4F4;
        int trayBorder = dark ? 0xFF383B44 : 0xFFDADADA;
        int keyBg = dark ? 0xFF363940 : 0xFFEAEAEA;
        int keySpecialBg = dark ? 0xFF2B2E34 : 0xFFDCDCDC;
        int keyText = dark ? 0xFFF2F3F5 : 0xFF2B2B2B;
        int keyMuted = dark ? 0xFF7B808A : 0xFF9C9C9C;
        int okBlue = 0xFF295DF2;
        int scrimColor = dark ? 0x99000000 : 0x70000000;
        int cardBg = dark ? 0xFF2E3036 : 0xFFFFFFFF;
        int cardStroke = dark ? 0x33FFFFFF : 0x1A000000;

        final StringBuilder buf = new StringBuilder(initial == null ? "" : initial);
        if (buf.length() > MAX_LEN) buf.setLength(MAX_LEN);
        // shiftMode: 0 = lower, 1 = shift once, 2 = caps lock
        final int[] shiftMode = {0};
        final boolean[] symMode = {false};
        final boolean[] cursorOn = {true};
        final boolean[] closing = {false};
        final long openedAt = SystemClock.uptimeMillis();

        // Explicit 2D cursor state: row 0..4, col 0..11 (col 11 = right action column)
        final int[] focusRow = {1};
        final int[] focusCol = {0};
        final int[] lastSpaceCol = {5};

        final View[][] charKeys = new View[4][11];
        final TextView[][] charLabels = new TextView[4][11];
        final View[] activeFocusedView = {null};
        final QlaunchHome.PulsingFrameDrawable focusRing = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);

        final Runnable[] doBackspaceRef = {null};
        final Runnable[] doSpaceRef = {null};
        final Runnable[] doCycleShiftRef = {null};
        final Runnable[] doToggleSymRef = {null};
        final Runnable[] doConfirmRef = {null};
        final Runnable[] doCancelRef = {null};
        final Runnable[] doClearRef = {null};
        final Runnable[] doActivateFocusedRef = {null};
        final java.util.function.IntConsumer[] doTypeCharRef = {null};
        final java.util.function.IntConsumer[] doMoveDirRef = {null};

        final Handler mainH = new Handler(Looper.getMainLooper());
        final int[] stickCode = {0};
        final Runnable[] stickRepeat = {null};

        Dialog dlg = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
            @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
                if ((ev.getSource() & InputDevice.SOURCE_JOYSTICK) != 0
                        && ev.getAction() == MotionEvent.ACTION_MOVE) {
                    float hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X);
                    float hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y);
                    float x = Math.abs(hx) > 0.5f ? hx : ev.getAxisValue(MotionEvent.AXIS_X);
                    float y = Math.abs(hy) > 0.5f ? hy : ev.getAxisValue(MotionEvent.AXIS_Y);
                    int code = 0;
                    if (Math.abs(x) >= Math.abs(y)) {
                        if (x < -0.55f) code = KeyEvent.KEYCODE_DPAD_LEFT;
                        else if (x > 0.55f) code = KeyEvent.KEYCODE_DPAD_RIGHT;
                    } else {
                        if (y < -0.55f) code = KeyEvent.KEYCODE_DPAD_UP;
                        else if (y > 0.55f) code = KeyEvent.KEYCODE_DPAD_DOWN;
                    }
                    if (code != stickCode[0]) {
                        stickCode[0] = code;
                        if (stickRepeat[0] != null) mainH.removeCallbacks(stickRepeat[0]);
                        if (code != 0) {
                            final int c = code;
                            if (doMoveDirRef[0] != null) doMoveDirRef[0].accept(c);
                            stickRepeat[0] = new Runnable() {
                                @Override public void run() {
                                    if (!isShowing() || closing[0] || stickCode[0] != c) return;
                                    if (doMoveDirRef[0] != null) doMoveDirRef[0].accept(c);
                                    mainH.postDelayed(this, 78);
                                }
                            };
                            mainH.postDelayed(stickRepeat[0], 240);
                        }
                    }
                    return true;
                }
                return super.dispatchGenericMotionEvent(ev);
            }

            @Override public boolean dispatchKeyEvent(KeyEvent rawEv) {
                if (closing[0]) return true;
                KeyEvent ev = rawEv;
                int code = rawEv.getKeyCode();
                if (OnyxTheme.switchMenus(a)) {
                    // On the Switch keyboard, East (Switch A) types the focused key and South (Switch B) backspaces (X / Back cancels).
                    if (code == KeyEvent.KEYCODE_BUTTON_B) code = KeyEvent.KEYCODE_BUTTON_A;
                    else if (code == KeyEvent.KEYCODE_BUTTON_A) code = KeyEvent.KEYCODE_BUTTON_B;
                }
                int action = ev.getAction();
                boolean down = action == KeyEvent.ACTION_DOWN;
                boolean freshDown = down && ev.getRepeatCount() == 0;
                // Ignore stale button presses from the exact frame that opened this dialog
                boolean ready = (SystemClock.uptimeMillis() - openedAt) > 90;

                switch (code) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        if (down && ready && doMoveDirRef[0] != null) doMoveDirRef[0].accept(code);
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_A:
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                        if (freshDown && ready && doActivateFocusedRef[0] != null) {
                            doActivateFocusedRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_B:
                    case KeyEvent.KEYCODE_DEL:
                        if (down && ready && doBackspaceRef[0] != null) {
                            doBackspaceRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_Y:
                        if (down && ready && doSpaceRef[0] != null) {
                            doSpaceRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_THUMBL:
                    case KeyEvent.KEYCODE_BUTTON_L1:
                        if (freshDown && ready && doCycleShiftRef[0] != null) {
                            doCycleShiftRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_R1:
                        if (freshDown && ready && doClearRef[0] != null) {
                            doClearRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_START:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        if (freshDown && ready && doConfirmRef[0] != null) {
                            doConfirmRef[0].run();
                        }
                        return true;
                    case KeyEvent.KEYCODE_BUTTON_X:
                    case KeyEvent.KEYCODE_BACK:
                    case KeyEvent.KEYCODE_ESCAPE:
                        if (freshDown && ready && doCancelRef[0] != null) {
                            doCancelRef[0].run();
                        }
                        return true;
                    default:
                        int uni = ev.getUnicodeChar();
                        if (uni > 0 && Character.isValidCodePoint(uni) && !Character.isISOControl(uni)) {
                            if (down && ready && doTypeCharRef[0] != null) doTypeCharRef[0].accept(uni);
                            return true;
                        }
                }
                return super.dispatchKeyEvent(ev);
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        // ---- ROOT OVERLAY (Full-screen dimmed scrim, floating card on top, keyboard flush at bottom) ----
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(scrimColor);
        root.setClickable(true);

        // Keyboard dimensions
        int kbGridH = PUi.dp(a, landscape
                ? Math.max(150, Math.min(232, Math.round(hDp * 0.48f)))
                : Math.max(190, Math.min(260, Math.round(hDp * 0.34f))));
        int footerH = PUi.dp(a, landscape ? 34 : 38);
        int trayTotalEstH = kbGridH + footerH + PUi.dp(a, 18);

        // ---- 1. FLOATING INPUT RECTANGLE (Centered in the space above the keyboard) ----
        FrameLayout upperZone = new FrameLayout(a);
        upperZone.setClickable(true);
        upperZone.setOnClickListener(v -> { if (doCancelRef[0] != null) doCancelRef[0].run(); });

        LinearLayout floatCard = new LinearLayout(a);
        floatCard.setOrientation(LinearLayout.VERTICAL);
        floatCard.setBackground(PUi.round(cardBg, PUi.dp(a, 10), cardStroke, Math.max(1, PUi.dp(a, 1))));
        floatCard.setElevation(PUi.dp(a, 14));
        floatCard.setPadding(PUi.dp(a, 20), PUi.dp(a, 14), PUi.dp(a, 20), PUi.dp(a, 16));
        floatCard.setClickable(true); // consume taps inside card so scrim doesn't dismiss

        LinearLayout cardHeader = PUi.row(a);
        cardHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = new TextView(a);
        titleTv.setText(heading == null || heading.isEmpty() ? "Enter Text" : heading);
        titleTv.setTextSize(13f);
        titleTv.setTextColor(pal.fg2);
        titleTv.setTypeface(font);
        cardHeader.addView(titleTv, PUi.weight());

        TextView countTv = new TextView(a);
        countTv.setTextSize(11.5f);
        countTv.setTextColor(pal.fg2);
        countTv.setTypeface(font);
        LinearLayout.LayoutParams cntLp = PUi.wrap();
        cntLp.setMarginEnd(PUi.dp(a, 12));
        cardHeader.addView(countTv, cntLp);

        TextView clearBtn = new TextView(a);
        clearBtn.setText("Clear");
        clearBtn.setTextSize(12.5f);
        clearBtn.setTextColor(pal.cyan);
        clearBtn.setTypeface(font);
        clearBtn.setPadding(PUi.dp(a, 8), PUi.dp(a, 2), PUi.dp(a, 8), PUi.dp(a, 2));
        clearBtn.setClickable(true);
        clearBtn.setOnClickListener(v -> { if (doClearRef[0] != null) doClearRef[0].run(); });
        cardHeader.addView(clearBtn, PUi.wrap());
        floatCard.addView(cardHeader, PUi.fill());

        // Typed text + blinking cyan cursor bar
        LinearLayout inputRow = PUi.row(a);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(0, PUi.dp(a, 8), 0, PUi.dp(a, 6));

        TextView inputTv = new TextView(a);
        inputTv.setTextSize(landscape ? 20f : 19f);
        inputTv.setTextColor(pal.fg);
        inputTv.setTypeface(font);
        inputTv.setSingleLine(true);
        inputTv.setIncludeFontPadding(false);
        inputTv.setEllipsize(TextUtils.TruncateAt.START);
        inputRow.addView(inputTv, PUi.wrap());

        View cursorBar = new View(a);
        cursorBar.setBackgroundColor(pal.cyan);
        LinearLayout.LayoutParams curLp = new LinearLayout.LayoutParams(Math.max(2, PUi.dp(a, 2.2f)), PUi.dp(a, 22));
        curLp.setMarginStart(PUi.dp(a, 2));
        inputRow.addView(cursorBar, curLp);

        TextView placeholderTv = new TextView(a);
        placeholderTv.setText("Type using the keyboard below…");
        placeholderTv.setTextSize(landscape ? 17f : 16f);
        placeholderTv.setTextColor(keyMuted);
        placeholderTv.setTypeface(font);
        placeholderTv.setSingleLine(true);
        placeholderTv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams phLp = PUi.wrap();
        phLp.setMarginStart(PUi.dp(a, 6));
        inputRow.addView(placeholderTv, phLp);

        floatCard.addView(inputRow, PUi.fill());

        // Crisp cyan underline inside the floating rectangle
        View underline = new View(a);
        underline.setBackgroundColor(pal.cyan);
        floatCard.addView(underline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, PUi.dp(a, 2))));

        int cardW = PUi.dp(a, landscape ? Math.min(540, Math.round(wDp * 0.66f)) : Math.round(wDp * 0.88f));
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        upperZone.addView(floatCard, cardLp);

        FrameLayout.LayoutParams upperLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        upperLp.bottomMargin = trayTotalEstH;
        root.addView(upperZone, upperLp);

        // ---- 2. 1:1 SWITCH KEYBOARD TRAY (Anchored flush to Gravity.BOTTOM) ----
        LinearLayout tray = new LinearLayout(a);
        tray.setOrientation(LinearLayout.VERTICAL);
        tray.setBackgroundColor(trayBg);
        tray.setElevation(PUi.dp(a, 16));
        tray.setClickable(true);

        View topHairline = new View(a);
        topHairline.setBackgroundColor(trayBorder);
        tray.addView(topHairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));

        LinearLayout trayInner = new LinearLayout(a);
        trayInner.setOrientation(LinearLayout.VERTICAL);
        int baseHPad = PUi.dp(a, landscape ? 18 : 6);
        int baseTPad = PUi.dp(a, 7);
        int baseBPad = PUi.dp(a, 6);
        trayInner.setPadding(baseHPad, baseTPad, baseHPad, baseBPad);

        // Key grid: 11 char columns + right action column
        LinearLayout kbWrap = PUi.row(a);
        int gap = Math.max(2, PUi.dp(a, landscape ? 3 : 2));

        LinearLayout leftGrid = new LinearLayout(a);
        leftGrid.setOrientation(LinearLayout.VERTICAL);

        final ShiftGlyphView[] shiftGlyphRef = new ShiftGlyphView[1];
        final View[] shiftDotRef = new View[1];
        final TextView[] symTextRef = new TextView[1];
        final TextView[] footerShiftLabelRef = new TextView[1];

        Runnable renderInput = () -> {
            String cur = buf.toString();
            inputTv.setText(cur);
            placeholderTv.setVisibility(cur.isEmpty() ? View.VISIBLE : View.GONE);
            countTv.setText(cur.length() + " / " + MAX_LEN);
            clearBtn.setVisibility(cur.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        };

        Runnable refreshKeyLabels = () -> {
            String[][] table = symMode[0] ? SYMBOLS : (shiftMode[0] > 0 ? SHIFT : LOWER);
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 11; c++) {
                    charLabels[r][c].setText(table[r][c]);
                }
            }
            if (shiftGlyphRef[0] != null) {
                shiftGlyphRef[0].setShiftState(shiftMode[0]);
            }
            if (shiftDotRef[0] != null) {
                int dotCol = shiftMode[0] == 2 ? okBlue : (shiftMode[0] == 1 ? (dark ? 0xFFA0A4AE : 0xFF8C8C8C) : (dark ? 0xFF555962 : 0xFFC0C0C0));
                shiftDotRef[0].setBackground(PUi.round(dotCol, PUi.dp(a, 99), 0, 0));
            }
            if (symTextRef[0] != null) {
                symTextRef[0].setText(symMode[0] ? "ABC" : "#+=");
                symTextRef[0].setTextColor(symMode[0] ? okBlue : keyText);
            }
            if (footerShiftLabelRef[0] != null) {
                footerShiftLabelRef[0].setText(shiftMode[0] == 1 ? "Caps Lock" : "Shift");
            }
        };

        Runnable closeAnimated = () -> {
            if (closing[0]) return;
            closing[0] = true;
            focusRing.stop();
            mainH.removeCallbacksAndMessages(null);
            tray.animate().translationY(PUi.dp(a, 40)).alpha(0f).setDuration(110).setInterpolator(SWITCH_EASE).start();
            floatCard.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(110).setInterpolator(SWITCH_EASE).start();
            root.animate().alpha(0f).setDuration(115).setInterpolator(SWITCH_EASE).withEndAction(() -> {
                if (dlg.isShowing()) dlg.dismiss();
            }).start();
        };

        Runnable doBackspace = () -> {
            if (buf.length() > 0) {
                buf.setLength(buf.offsetByCodePoints(buf.length(), -1));
                OnyxSounds.playBack(a);
                renderInput.run();
            }
        };
        Runnable doSpace = () -> {
            if (buf.length() < MAX_LEN) {
                buf.append(' ');
                OnyxSounds.playClick(a);
                renderInput.run();
            }
        };
        Runnable doCycleShift = () -> {
            symMode[0] = false;
            shiftMode[0] = (shiftMode[0] + 1) % 3;
            OnyxSounds.playClick(a);
            refreshKeyLabels.run();
        };
        Runnable doToggleSym = () -> {
            symMode[0] = !symMode[0];
            OnyxSounds.playClick(a);
            refreshKeyLabels.run();
        };
        Runnable doClear = () -> {
            if (buf.length() > 0) {
                buf.setLength(0);
                OnyxSounds.playBack(a);
                renderInput.run();
            }
        };
        Runnable doConfirm = () -> {
            if (closing[0]) return;
            OnyxSounds.playEnter(a);
            String res = buf.toString().trim();
            closeAnimated.run();
            if (onConfirm != null) {
                mainH.postDelayed(() -> onConfirm.accept(res), 60);
            }
        };
        Runnable doCancel = () -> {
            if (closing[0]) return;
            OnyxSounds.playBack(a);
            closeAnimated.run();
        };

        doBackspaceRef[0] = doBackspace;
        doSpaceRef[0] = doSpace;
        doCycleShiftRef[0] = doCycleShift;
        doToggleSymRef[0] = doToggleSym;
        doClearRef[0] = doClear;
        doConfirmRef[0] = doConfirm;
        doCancelRef[0] = doCancel;
        doTypeCharRef[0] = ch -> {
            if (buf.length() < MAX_LEN) {
                buf.appendCodePoint(ch);
                OnyxSounds.playClick(a);
                renderInput.run();
            }
        };

        // Helper to flash a key briefly on press
        final java.util.function.Consumer<View> pulseKey = v -> {
            if (v == null) return;
            v.animate().cancel();
            v.setScaleX(0.95f);
            v.setScaleY(0.95f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(90).setInterpolator(SWITCH_EASE).start();
        };

        // Rows 0..3: 11 character keys per row
        float charSp = landscape ? 18.5f : 16.5f;
        final Runnable[] applyFocusRef = {null};

        for (int r = 0; r < 4; r++) {
            LinearLayout row = PUi.row(a);
            for (int c = 0; c < 11; c++) {
                final int rr = r, cc = c;
                FrameLayout cell = new FrameLayout(a);
                cell.setBackgroundColor(keyBg);
                cell.setClickable(true);
                TextView tv = new TextView(a);
                tv.setText(LOWER[r][c]);
                tv.setTextSize(charSp);
                tv.setTextColor(keyText);
                tv.setTypeface(font);
                tv.setGravity(Gravity.CENTER);
                tv.setIncludeFontPadding(false);
                cell.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                cell.setOnClickListener(v -> {
                    focusRow[0] = rr;
                    focusCol[0] = cc;
                    if (applyFocusRef[0] != null) applyFocusRef[0].run();
                    pulseKey.accept(v);
                    String[][] table = symMode[0] ? SYMBOLS : (shiftMode[0] > 0 ? SHIFT : LOWER);
                    if (buf.length() < MAX_LEN) {
                        buf.append(table[rr][cc]);
                        if (shiftMode[0] == 1) {
                            shiftMode[0] = 0;
                            refreshKeyLabels.run();
                        }
                        OnyxSounds.playClick(a);
                        Haptics.play(v, Haptics.Word.TICK);
                        renderInput.run();
                    }
                });
                charKeys[r][c] = cell;
                charLabels[r][c] = tv;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
                row.addView(cell, lp);
            }
            leftGrid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        // Row 4: Globe (1) | Shift + dot (1) | #+= (1) | Space + (Y) badge (8)
        LinearLayout bottomRow = PUi.row(a);

        // Globe key
        FrameLayout globeKey = new FrameLayout(a);
        globeKey.setBackgroundColor(keySpecialBg);
        globeKey.setClickable(true);
        GlobeGlyphView globeGlyph = new GlobeGlyphView(a, keyText);
        int glSz = PUi.dp(a, landscape ? 21 : 19);
        globeKey.addView(globeGlyph, new FrameLayout.LayoutParams(glSz, glSz, Gravity.CENTER));
        globeKey.setOnClickListener(v -> {
            focusRow[0] = 4; focusCol[0] = 0;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doToggleSym.run();
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        glp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        bottomRow.addView(globeKey, glp);

        // Shift key with custom vector arrow + top-left dot
        FrameLayout shiftKey = new FrameLayout(a);
        shiftKey.setBackgroundColor(keySpecialBg);
        shiftKey.setClickable(true);
        ShiftGlyphView shiftGlyph = new ShiftGlyphView(a, keyText);
        shiftGlyphRef[0] = shiftGlyph;
        int shSz = PUi.dp(a, landscape ? 20 : 18);
        shiftKey.addView(shiftGlyph, new FrameLayout.LayoutParams(shSz, shSz, Gravity.CENTER));
        View shiftDot = new View(a);
        shiftDotRef[0] = shiftDot;
        int dotSz = PUi.dp(a, 5);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.TOP | Gravity.START);
        dlp.setMargins(PUi.dp(a, 5), PUi.dp(a, 5), 0, 0);
        shiftKey.addView(shiftDot, dlp);
        shiftKey.setOnClickListener(v -> {
            focusRow[0] = 4; focusCol[0] = 1;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doCycleShift.run();
        });
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        shlp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        bottomRow.addView(shiftKey, shlp);

        // #+= key
        FrameLayout symKey = new FrameLayout(a);
        symKey.setBackgroundColor(keySpecialBg);
        symKey.setClickable(true);
        TextView symTv = new TextView(a);
        symTv.setText("#+=");
        symTv.setTextSize(landscape ? 14f : 13f);
        symTv.setTextColor(keyText);
        symTv.setTypeface(font);
        symTv.setGravity(Gravity.CENTER);
        symTv.setIncludeFontPadding(false);
        symTextRef[0] = symTv;
        symKey.addView(symTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        symKey.setOnClickListener(v -> {
            focusRow[0] = 4; focusCol[0] = 2;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doToggleSym.run();
        });
        LinearLayout.LayoutParams sylp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sylp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        bottomRow.addView(symKey, sylp);

        // Space key (8 cols wide) with dark circular (Y) badge in top-right
        FrameLayout spaceKey = new FrameLayout(a);
        spaceKey.setBackgroundColor(keySpecialBg);
        spaceKey.setClickable(true);
        TextView spTv = new TextView(a);
        spTv.setText("Space");
        spTv.setTextSize(landscape ? 14.5f : 13.5f);
        spTv.setTextColor(keyText);
        spTv.setTypeface(font);
        spTv.setGravity(Gravity.CENTER);
        spTv.setIncludeFontPadding(false);
        spaceKey.addView(spTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View yBadge = makeKeyBadge(a, "Y", dark ? 0xFFE6E8EC : 0xFF2D2D2D, dark ? 0xFF23252A : 0xFFFFFFFF);
        int bSz = PUi.dp(a, 14);
        FrameLayout.LayoutParams ylp = new FrameLayout.LayoutParams(bSz, bSz, Gravity.TOP | Gravity.END);
        ylp.setMargins(0, PUi.dp(a, 4), PUi.dp(a, 5), 0);
        spaceKey.addView(yBadge, ylp);
        spaceKey.setOnClickListener(v -> {
            focusRow[0] = 4; focusCol[0] = Math.max(3, Math.min(10, lastSpaceCol[0]));
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doSpace.run();
        });
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 8f);
        splp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        bottomRow.addView(spaceKey, splp);

        leftGrid.addView(bottomRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        kbWrap.addView(leftGrid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 11f));

        // Right action column: Backspace (B) [1 row] | Return [2 rows] | Switch Blue OK (+) [2 rows]
        LinearLayout rightCol = new LinearLayout(a);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        // Backspace key with crisp outline ⌫ + muted (B) badge
        FrameLayout bsKey = new FrameLayout(a);
        bsKey.setBackgroundColor(keySpecialBg);
        bsKey.setClickable(true);
        BackspaceGlyphView bsGlyph = new BackspaceGlyphView(a, keyMuted);
        bsKey.addView(bsGlyph, new FrameLayout.LayoutParams(PUi.dp(a, 24), PUi.dp(a, 17), Gravity.CENTER));
        View bBadge = makeKeyBadge(a, "B", dark ? 0xFF7B808A : 0xFFA4A4A4, dark ? 0xFF23252A : 0xFFFFFFFF);
        FrameLayout.LayoutParams bblp = new FrameLayout.LayoutParams(bSz, bSz, Gravity.TOP | Gravity.END);
        bblp.setMargins(0, PUi.dp(a, 4), PUi.dp(a, 5), 0);
        bsKey.addView(bBadge, bblp);
        bsKey.setOnClickListener(v -> {
            focusRow[0] = 0; focusCol[0] = 11;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doBackspace.run();
        });
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bslp.setMargins(gap, gap / 2, gap / 2, gap / 2);
        rightCol.addView(bsKey, bslp);

        // Return key (2 rows tall)
        FrameLayout retKey = new FrameLayout(a);
        retKey.setBackgroundColor(keySpecialBg);
        retKey.setClickable(true);
        TextView retTv = new TextView(a);
        retTv.setText("Return");
        retTv.setTextSize(landscape ? 14f : 12.5f);
        retTv.setTextColor(keyMuted);
        retTv.setTypeface(font);
        retTv.setGravity(Gravity.CENTER);
        retTv.setIncludeFontPadding(false);
        retKey.addView(retTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        retKey.setOnClickListener(v -> {
            focusRow[0] = 1; focusCol[0] = 11;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doConfirm.run();
        });
        LinearLayout.LayoutParams rtlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f);
        rtlp.setMargins(gap, gap / 2, gap / 2, gap / 2);
        rightCol.addView(retKey, rtlp);

        // Switch Royal Blue OK key (2 rows tall) with white (+) badge
        FrameLayout okKey = new FrameLayout(a);
        okKey.setBackgroundColor(okBlue);
        okKey.setClickable(true);
        TextView okTv = new TextView(a);
        okTv.setText("OK");
        okTv.setTextSize(landscape ? 16.5f : 15f);
        okTv.setTextColor(0xFFFFFFFF);
        okTv.setTypeface(font);
        okTv.setGravity(Gravity.CENTER);
        okTv.setIncludeFontPadding(false);
        okKey.addView(okTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View plusBadge = makeKeyBadge(a, "+", 0xFFFFFFFF, okBlue);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(bSz, bSz, Gravity.TOP | Gravity.END);
        plp.setMargins(0, PUi.dp(a, 5), PUi.dp(a, 6), 0);
        okKey.addView(plusBadge, plp);
        okKey.setOnClickListener(v -> {
            focusRow[0] = 3; focusCol[0] = 11;
            if (applyFocusRef[0] != null) applyFocusRef[0].run();
            pulseKey.accept(v);
            doConfirm.run();
        });
        LinearLayout.LayoutParams oklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f);
        oklp.setMargins(gap, gap / 2, gap / 2, gap / 2);
        rightCol.addView(okKey, oklp);

        kbWrap.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.48f));
        trayInner.addView(kbWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kbGridH));

        // ---- 3. 1:1 BOTTOM SWITCH KEYBOARD FOOTER ----
        LinearLayout footer = PUi.row(a);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(PUi.dp(a, 4), PUi.dp(a, 6), PUi.dp(a, 4), PUi.dp(a, 2));

        JoyConPairGlyphView joyConIcon = new JoyConPairGlyphView(a, dark ? 0xFFE2E4E8 : 0xFF333333);
        footer.addView(joyConIcon, new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 22)));
        footer.addView(new View(a), PUi.weight());

        // (L↓) Shift / Caps Lock hint
        LinearLayout shiftHint = PUi.row(a);
        shiftHint.setGravity(Gravity.CENTER_VERTICAL);
        shiftHint.setClickable(true);
        shiftHint.setOnClickListener(v -> doCycleShift.run());
        LeftStickClickGlyphView lStickIcon = new LeftStickClickGlyphView(a, dark ? 0xFFE2E4E8 : 0xFF2D2D2D, trayBg);
        shiftHint.addView(lStickIcon, new LinearLayout.LayoutParams(PUi.dp(a, 18), PUi.dp(a, 20)));
        TextView shLbl = new TextView(a);
        shLbl.setText("Shift");
        shLbl.setTextSize(13.5f);
        shLbl.setTextColor(keyText);
        shLbl.setTypeface(font);
        shLbl.setIncludeFontPadding(false);
        footerShiftLabelRef[0] = shLbl;
        LinearLayout.LayoutParams shLblLp = PUi.wrap();
        shLblLp.setMarginStart(PUi.dp(a, 5));
        shiftHint.addView(shLbl, shLblLp);
        footer.addView(shiftHint, PUi.wrap());

        // (X) Cancel hint
        View cancelHint = footerChip(a, pal, "X", "Cancel", font, v -> doCancel.run());
        LinearLayout.LayoutParams clp = PUi.wrap();
        clp.setMarginStart(PUi.dp(a, 18));
        footer.addView(cancelHint, clp);

        // (A) Select hint
        View selHint = footerChip(a, pal, "A", "Select", font, v -> {
            if (doActivateFocusedRef[0] != null) doActivateFocusedRef[0].run();
        });
        LinearLayout.LayoutParams slp = PUi.wrap();
        slp.setMarginStart(PUi.dp(a, 18));
        footer.addView(selHint, slp);

        trayInner.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, footerH));
        tray.addView(trayInner, PUi.fill());

        // Anchor keyboard tray 100% flush to bottom of screen!
        FrameLayout.LayoutParams trayLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(tray, trayLp);

        // Safe-area insets for notches / rounded handheld corners
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int corner = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 8));
            int hEdge = Math.max(baseHPad, corner);
            trayInner.setPadding(cut.left + hEdge, baseTPad, cut.right + hEdge, Math.max(cut.bottom + PUi.dp(a, 4), baseBPad));
            return in;
        });

        // ---- 4. DETERMINISTIC 2D CURSOR ENGINE (ZERO LOST FOCUS!) ----
        java.util.function.Supplier<View> viewForCursor = () -> {
            int r = focusRow[0], c = focusCol[0];
            if (c == 11) {
                if (r == 0) return bsKey;
                if (r <= 2) return retKey;
                return okKey;
            }
            if (r == 4) {
                if (c == 0) return globeKey;
                if (c == 1) return shiftKey;
                if (c == 2) return symKey;
                return spaceKey;
            }
            return charKeys[r][c];
        };

        Runnable applyFocus = () -> {
            View target = viewForCursor.get();
            if (activeFocusedView[0] == target) return;
            if (activeFocusedView[0] != null) {
                activeFocusedView[0].setForeground(null);
            }
            activeFocusedView[0] = target;
            if (target != null) {
                target.setForeground(focusRing);
                focusRing.setActive(false);
                focusRing.setActive(true);
            }
        };
        applyFocusRef[0] = applyFocus;

        doMoveDirRef[0] = code -> {
            int dr = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : (code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0);
            int dc = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0);
            int r = focusRow[0], c = focusCol[0];
            int nr = r, nc = c;
            if (dc != 0) {
                if (r == 4) {
                    if (c >= 3 && c <= 10) {
                        nc = dc < 0 ? 2 : 11;
                    } else if (c == 11) {
                        nc = dc < 0 ? Math.max(3, Math.min(10, lastSpaceCol[0])) : 11;
                    } else {
                        nc = Math.max(0, Math.min(11, c + dc));
                        if (nc == 3) lastSpaceCol[0] = 5;
                    }
                } else {
                    nc = Math.max(0, Math.min(11, c + dc));
                }
            } else if (dr != 0) {
                if (c == 11) {
                    // Right action column: Backspace (0) <-> Return (1..2) <-> OK (3..4)
                    if (dr > 0) {
                        nr = r == 0 ? 1 : (r <= 2 ? 3 : 3);
                    } else {
                        nr = r >= 3 ? 1 : (r >= 1 ? 0 : 0);
                    }
                } else {
                    if (r == 3 && dr > 0) {
                        if (c >= 3) lastSpaceCol[0] = c;
                        nr = 4;
                    } else if (r == 4 && dr < 0) {
                        nr = 3;
                        if (c >= 3 && c <= 10) nc = Math.max(3, Math.min(10, lastSpaceCol[0]));
                    } else {
                        nr = Math.max(0, Math.min(4, r + dr));
                    }
                }
            }
            if (nr != r || nc != c) {
                focusRow[0] = nr;
                focusCol[0] = nc;
                applyFocus.run();
                OnyxSounds.playNav(a);
                Haptics.play(tray, Haptics.Word.TICK);
            }
        };

        doActivateFocusedRef[0] = () -> {
            View v = viewForCursor.get();
            if (v != null) v.performClick();
        };

        renderInput.run();
        refreshKeyLabels.run();
        applyFocus.run();

        // Blinking cyan cursor bar
        Runnable blinker = new Runnable() {
            @Override public void run() {
                if (!dlg.isShowing() || closing[0]) return;
                cursorOn[0] = !cursorOn[0];
                cursorBar.setVisibility(cursorOn[0] ? View.VISIBLE : View.INVISIBLE);
                mainH.postDelayed(this, 530);
            }
        };

        dlg.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Window w = dlg.getWindow();
        if (w != null) {
            w.setWindowAnimations(0);
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setDecorFitsSystemWindows(false);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(attrs);
        }
        dlg.setOnDismissListener(d -> {
            focusRing.stop();
            mainH.removeCallbacksAndMessages(null);
        });

        dlg.show();

        // Re-assert MATCH_PARENT AFTER dlg.show() so Android never collapses the dialog height!
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            WindowInsetsController ic = w.getInsetsController();
            if (ic != null) {
                ic.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        root.requestApplyInsets();
        mainH.postDelayed(blinker, 530);

        // Smooth Switch slide-up entrance
        root.setAlpha(0f);
        tray.setTranslationY(PUi.dp(a, 50));
        floatCard.setAlpha(0f);
        floatCard.setScaleX(0.96f);
        floatCard.setScaleY(0.96f);
        root.animate().alpha(1f).setDuration(140).setInterpolator(SWITCH_EASE).start();
        tray.animate().translationY(0f).setDuration(170).setInterpolator(SWITCH_EASE).start();
        floatCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(SWITCH_EASE).start();
    }

    private static View makeKeyBadge(Activity a, String glyph, int bgCol, int fgCol) {
        TextView b = new TextView(a);
        b.setText(glyph);
        b.setTextSize(9.5f);
        b.setTextColor(fgCol);
        b.setTypeface(Typeface.create(Typeface.SANS_SERIF, 700, false));
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(bgCol);
        b.setBackground(gd);
        return b;
    }

    private static View footerChip(Activity a, QlaunchHome.Palette pal, String glyph, String label,
                                   Typeface font, View.OnClickListener click) {
        LinearLayout row = PUi.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setOnClickListener(click);

        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(
                a, glyph, pal.dark ? 0xFFE6E8EC : 0xFF2D2D2D, pal.dark ? 0xFF23252A : 0xFFF4F4F4);
        int sz = PUi.dp(a, 18);
        row.addView(badge, new LinearLayout.LayoutParams(sz, sz));

        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(13.5f);
        tv.setTextColor(pal.dark ? 0xFFF2F3F5 : 0xFF2B2B2B);
        tv.setTypeface(font);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tlp = PUi.wrap();
        tlp.setMarginStart(PUi.dp(a, 5));
        row.addView(tv, tlp);
        return row;
    }

    /** Shared helper used by QlaunchMenu for paired DOWN+UP key detection. */
    static boolean pairedRelease(Set<Integer> pressed, KeyEvent ev) {
        int code = ev.getKeyCode();
        if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) pressed.add(code);
        return ev.getAction() == KeyEvent.ACTION_UP && pressed.remove(code) && !ev.isCanceled();
    }

    /** Shared helper used by QlaunchMenu to keep touch targets focusable without swallowing clicks. */
    static void focusableTouchTarget(View view) {
        view.setFocusableInTouchMode(true);
        view.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getX() >= 0 && e.getX() < v.getWidth()
                    && e.getY() >= 0 && e.getY() < v.getHeight()) v.requestFocus();
            return false;
        });
    }

    // ---- CUSTOM VECTOR KEY GLYPHS (Matching Switch swkbd 1:1) ----

    /** Wireframe globe glyph for the bottom-left keyboard key. */
    private static final class GlobeGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        GlobeGlyphView(Context c, int color) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) * 0.44f;
            float cx = w * 0.5f, cy = h * 0.5f;
            p.setStrokeWidth(Math.max(1.5f, r * 0.14f));
            canvas.drawCircle(cx, cy, r, p);
            oval.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r);
            canvas.drawOval(oval, p);
            canvas.drawLine(cx - r, cy, cx + r, cy, p);
            float dy = r * 0.48f;
            float dx = (float) Math.sqrt(Math.max(0f, r * r - dy * dy));
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy - dy, p);
            canvas.drawLine(cx - dx, cy + dy, cx + dx, cy + dy, p);
        }
    }

    /** Crisp Switch Shift / Caps Lock arrow (hollow when off, solid filled when Shift/Caps). */
    private static final class ShiftGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int state = 0;

        ShiftGlyphView(Context c, int color) {
            super(c);
            p.setColor(color);
            p.setStrokeJoin(Paint.Join.MITER);
        }

        void setShiftState(int s) {
            if (state != s) { state = s; invalidate(); }
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f;
            float top = h * 0.12f, mid = h * 0.52f, bot = h * 0.86f;
            float hwOuter = w * 0.38f, hwStem = w * 0.16f;
            path.reset();
            path.moveTo(cx, top);
            path.lineTo(cx + hwOuter, mid);
            path.lineTo(cx + hwStem, mid);
            path.lineTo(cx + hwStem, bot);
            path.lineTo(cx - hwStem, bot);
            path.lineTo(cx - hwStem, mid);
            path.lineTo(cx - hwOuter, mid);
            path.close();

            if (state > 0) {
                p.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, w * 0.09f));
                canvas.drawPath(path, p);
            }
        }
    }

    /** Crisp Switch outline Backspace icon (pointed pentagon + X). */
    private static final class BackspaceGlyphView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        BackspaceGlyphView(Context c, int color) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float sw = Math.max(1.4f, h * 0.09f);
            p.setStrokeWidth(sw);
            float pad = sw;
            float tipX = pad + w * 0.04f;
            float neckX = w * 0.30f;
            float rightX = w - pad;
            float topY = pad + h * 0.08f;
            float botY = h - pad - h * 0.08f;
            float midY = h * 0.5f;

            path.reset();
            path.moveTo(tipX, midY);
            path.lineTo(neckX, topY);
            path.lineTo(rightX, topY);
            path.lineTo(rightX, botY);
            path.lineTo(neckX, botY);
            path.close();
            canvas.drawPath(path, p);

            float cx = (neckX + rightX) * 0.52f;
            float xr = Math.min((rightX - neckX) * 0.18f, (botY - topY) * 0.22f);
            canvas.drawLine(cx - xr, midY - xr, cx + xr, midY + xr, p);
            canvas.drawLine(cx + xr, midY - xr, cx - xr, midY + xr, p);
        }
    }

    /** Bottom-left Switch Joy-Con pair icon with green Player 1 LED indicator. */
    private static final class JoyConPairGlyphView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ledOn = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ledOff = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        JoyConPairGlyphView(Context c, int color) {
            super(c);
            fill.setColor(color);
            cut.setColor(0xFFFFFFFF);
            ledOn.setColor(0xFF9EE81A);
            ledOff.setColor(0xFFBCBCBC);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            // 4 tiny vertical player LEDs on far left
            float ledW = w * 0.09f, ledH = h * 0.11f;
            float lx = w * 0.04f;
            for (int i = 0; i < 4; i++) {
                float ly = h * (0.14f + i * 0.21f);
                canvas.drawRect(lx, ly, lx + ledW, ly + ledH, i == 0 ? ledOn : ledOff);
            }
            // Left Joy-Con silhouette
            float jw = w * 0.30f, jh = h * 0.84f, jy = h * 0.08f, rad = jw * 0.42f;
            float x1 = w * 0.24f;
            rf.set(x1, jy, x1 + jw, jy + jh);
            canvas.drawRoundRect(rf, rad, rad, fill);
            canvas.drawCircle(x1 + jw * 0.52f, jy + jh * 0.30f, jw * 0.17f, cut);
            // Right Joy-Con silhouette
            float x2 = x1 + jw + w * 0.08f;
            rf.set(x2, jy, x2 + jw, jy + jh);
            canvas.drawRoundRect(rf, rad, rad, fill);
            canvas.drawCircle(x2 + jw * 0.48f, jy + jh * 0.62f, jw * 0.17f, cut);
        }
    }

    /** Switch L-stick click glyph (circle with L + small downward press arrow on top). */
    private static final class LeftStickClickGlyphView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        LeftStickClickGlyphView(Context c, int color, int bg) {
            super(c);
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            text.setColor(color);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create(Typeface.SANS_SERIF, 700, false));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f;
            float r = Math.min(w, h) * 0.34f;
            float cy = h - r - h * 0.06f;
            stroke.setStrokeWidth(Math.max(1.4f, r * 0.22f));
            canvas.drawCircle(cx, cy, r, stroke);
            // Small downward arrow at top
            float ay0 = h * 0.06f, ay1 = cy - r - h * 0.03f;
            canvas.drawLine(cx, ay0, cx, ay1, stroke);
            canvas.drawLine(cx - r * 0.35f, ay1 - r * 0.30f, cx, ay1, stroke);
            canvas.drawLine(cx + r * 0.35f, ay1 - r * 0.30f, cx, ay1, stroke);
            // Letter L inside circle
            text.setTextSize(r * 1.15f);
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText("L", cx, cy - (fm.ascent + fm.descent) * 0.5f, text);
        }
    }
}

import java.util.List;
import java.util.Set;

// The Python runner inserts the production dispatchers verbatim into these JVM fixtures.
public final class QlaunchInputJvmTest {
    /* PAIRED_RELEASE */
    /* TOUCH_TARGET */
    static class KeyEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1;
        static final int KEYCODE_BACK = 4, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20,
                KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22, KEYCODE_DPAD_CENTER = 23,
                KEYCODE_BUTTON_A = 96, KEYCODE_BUTTON_B = 97, KEYCODE_BUTTON_X = 99,
                KEYCODE_BUTTON_Y = 100, KEYCODE_BUTTON_L1 = 102, KEYCODE_BUTTON_R1 = 103,
                KEYCODE_BUTTON_THUMBL = 106, KEYCODE_BUTTON_START = 108,
                KEYCODE_ENTER = 66, KEYCODE_DEL = 67, KEYCODE_ESCAPE = 111;
        final int code, action, repeat, unicode;
        KeyEvent(int code, int action, int repeat, int unicode) {
            this.code = code;
            this.action = action;
            this.repeat = repeat;
            this.unicode = unicode;
        }
        int getKeyCode() { return code; }
        int getAction() { return action; }
        int getRepeatCount() { return repeat; }
        int getUnicodeChar() { return unicode; }
        boolean isCanceled() { return false; }
    }

    static class Dialog {
        View focused;
        boolean closed;
        int passedToFramework;
        View getCurrentFocus() { return focused; }
        void dismiss() { closed = true; }
        public boolean dispatchKeyEvent(KeyEvent ev) { passedToFramework++; return false; }
    }

    record MotionEvent(int action, float x, float y) {
        static final int ACTION_UP = 1, ACTION_CANCEL = 3;
        int getActionMasked() { return action; }
        float getX() { return x; }
        float getY() { return y; }
    }

    static class View {
        interface OnTouchListener { boolean onTouch(View view, MotionEvent event); }
        static final int NO_ID = -1;
        static final int VISIBLE = 0, INVISIBLE = 4;
        final Dialog dialog;
        final int id;
        boolean visible = true, clickable = true;
        boolean focusableInTouchMode;
        OnTouchListener touch;
        int clicks;
        Object tag;
        int up = NO_ID, down = NO_ID, left = NO_ID, right = NO_ID;
        View(Dialog dialog, int id) { this.dialog = dialog; this.id = id; }
        int getId() { return id; }
        int getNextFocusUpId() { return up; }
        int getNextFocusDownId() { return down; }
        int getNextFocusLeftId() { return left; }
        int getNextFocusRightId() { return right; }
        void setNextFocusUpId(int id) { up = id; }
        void setNextFocusDownId(int id) { down = id; }
        void setNextFocusLeftId(int id) { left = id; }
        void setNextFocusRightId(int id) { right = id; }
        int getVisibility() { return visible ? VISIBLE : INVISIBLE; }
        Object getTag() { return tag; }
        int getWidth() { return 30; }
        int getHeight() { return 30; }
        void setFocusableInTouchMode(boolean value) { focusableInTouchMode = value; }
        void setOnTouchListener(OnTouchListener listener) { touch = listener; }
        boolean isShown() { return visible; }
        boolean isClickable() { return clickable; }
        boolean requestFocus() { if (!visible) return false; dialog.focused = this; return true; }
        boolean performClick() { clicks++; return true; }

        void finishTap(MotionEvent event) {
            if (touch != null && touch.onTouch(this, event)) return;
            if (event.action() != MotionEvent.ACTION_UP || event.x() >= getWidth()) return;
            // Model View.onTouchEvent: on a valid release, taking focus can suppress the click.
            if (focusableInTouchMode && dialog.focused != this && requestFocus()) return;
            performClick();
        }
    }

    static class TextView extends View {
        TextView(Dialog dialog, int id) { super(dialog, id); }
    }

    static class OnyxSounds {
        static void playBack(Object a) {}
        static void playClick(Object a) {}
    }

    static class Keyboard extends Dialog {
        final Object a = null;
        final TextView[][] charKeys = new TextView[4][11];
        final java.util.Map<Integer, View> views = new java.util.HashMap<>();
        final java.util.Set<Integer> pressed = new java.util.HashSet<>();
        final StringBuilder input = new StringBuilder();
        int backspaces, spaces, shifts, confirms;
        final Runnable[] doBackspaceRef = {() -> backspaces++};
        final Runnable[] doSpaceRef = {() -> spaces++};
        final Runnable[] doCycleShiftRef = {() -> shifts++};
        final Runnable[] doConfirmRef = {() -> confirms++};
        final java.util.function.IntConsumer[] doTypeCharRef = {ch -> input.appendCodePoint(ch)};

        Keyboard() {
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 11; c++) {
                    TextView key = new TextView(this, r * 11 + c + 1);
                    charKeys[r][c] = key;
                    views.put(key.id, key);
                    if (c < 10) key.right = key.id + 1;
                    if (r < 3) key.down = key.id + 11;
                    if (r > 0) key.up = key.id - 11;
                }
            }
        }
        View findViewById(int id) { return views.get(id); }
        /* KEYBOARD_DISPATCH */

        final TextView clearBtn = new TextView(this, 100);
        final java.util.List<View> currentResultCards = new java.util.ArrayList<>();
        final Scroll resultsScroll = new Scroll();
        static class Scroll { void scrollTo(int x, int y) {} }

        void rebuildLinks(Object lastFocused) {
            /* RESULT_LINKS */
        }
    }

    static class Menu extends Dialog {
        static class Options { Runnable onL1, onR1; }
        final Object a = null;
        final Menu dlg = this;
        final Options opts = new Options();
        final Runnable closeMenu = this::dismiss, dismissQuiet = this::dismiss;
        final java.util.List<View> focusRows = new java.util.ArrayList<>();
        final java.util.Set<Integer> pressed = new java.util.HashSet<>();
        final int[] initialFocusIdx = {0};

        Menu() {
            for (int i = 0; i < 7; i++) focusRows.add(new View(this, i));
        }

        @Override public boolean dispatchKeyEvent(KeyEvent e) { return listen(this, e.getKeyCode(), e); }
        boolean listen(Menu d, int code, KeyEvent ev) /* MENU_LISTENER */
    }

    static void check(boolean pass, String msg) {
        if (!pass) throw new AssertionError(msg);
    }

    static void tap(Dialog dlg, int code) {
        check(dlg.dispatchKeyEvent(new KeyEvent(code, KeyEvent.ACTION_DOWN, 0, 0)), "unhandled key down: " + code);
        check(dlg.dispatchKeyEvent(new KeyEvent(code, KeyEvent.ACTION_UP, 0, 0)), "unhandled key up: " + code);
    }

    static void keyboard() {
        Keyboard kb = new Keyboard();
        check(kb.getCurrentFocus() == null, "starts without Android input focus after touch");
        tap(kb, KeyEvent.KEYCODE_BUTTON_A);
        check(kb.charKeys[1][0].clicks == 1, "first A after touch must type Q exactly once, not swallow the press");
        tap(kb, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(kb.getCurrentFocus() == kb.charKeys[1][1], "right moves from Q to W");
        tap(kb, KeyEvent.KEYCODE_DPAD_DOWN);
        check(kb.getCurrentFocus() == kb.charKeys[2][1], "down moves from W to S");
        tap(kb, KeyEvent.KEYCODE_DPAD_CENTER);
        check(kb.charKeys[2][1].clicks == 1, "center clicks the focused key once");
        tap(kb, KeyEvent.KEYCODE_BUTTON_L1);
        tap(kb, KeyEvent.KEYCODE_DEL);
        tap(kb, KeyEvent.KEYCODE_BUTTON_Y);
        check(kb.shifts == 1 && kb.backspaces == 1 && kb.spaces == 1, "keyboard shortcuts dispatch once on paired events");
        int physicalCode = 30;
        for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            check(kb.dispatchKeyEvent(new KeyEvent(physicalCode, action, 0, 0xE9)), "printable physical input stays in the keyboard");
        }
        check(kb.input.toString().equals("é"), "physical keyboard supports non-ASCII printable characters");
        tap(kb, KeyEvent.KEYCODE_BUTTON_START);
        check(kb.confirms == 1, "plus submits once");
        tap(kb, KeyEvent.KEYCODE_BACK);
        check(kb.closed && kb.passedToFramework == 0, "back/cancel is owned by this dialog");
    }

    static void menu() {
        Menu menu = new Menu();
        tap(menu, KeyEvent.KEYCODE_DPAD_DOWN);
        check(menu.focused == menu.focusRows.get(1), "first Down from the active row must land on the next option even without focus");
        for (int i = 0; i < 4; i++) tap(menu, KeyEvent.KEYCODE_DPAD_DOWN);
        check(menu.focused == menu.focusRows.get(5), "Down crosses the Filter header and reaches the first filter");
        tap(menu, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(menu.focused == menu.focusRows.get(5), "Right stays on the same row");
        tap(menu, KeyEvent.KEYCODE_DPAD_DOWN);
        tap(menu, KeyEvent.KEYCODE_DPAD_DOWN);
        check(menu.focused == menu.focusRows.get(6), "Down clamps at the last row");
        tap(menu, KeyEvent.KEYCODE_BUTTON_A);
        check(menu.focused.clicks == 1, "A activates once");
        tap(menu, KeyEvent.KEYCODE_DPAD_UP);
        check(menu.focused == menu.focusRows.get(5), "Up reverses across the list");
        tap(menu, KeyEvent.KEYCODE_BUTTON_B);
        check(menu.closed, "B closes the sheet");
    }

    static void results() {
        Keyboard kb = new Keyboard();
        View sameResult = new View(kb, 101);
        Object title = new Object();
        sameResult.tag = title;
        kb.currentResultCards.add(sameResult);
        kb.rebuildLinks(title);
        check(kb.focused == sameResult, "rebuilding a surviving search hit must restore its focus by item identity");
        kb.currentResultCards.clear();
        kb.focused = null;
        kb.rebuildLinks(title);
        check(kb.focused == kb.charKeys[1][0], "a filtered-out hit must restore focus to Q");
        check(kb.charKeys[0][0].up == kb.clearBtn.id, "with no hits, the top row leads to Clear");
        kb.clearBtn.visible = false;
        kb.rebuildLinks(null);
        check(kb.charKeys[0][0].up == kb.charKeys[0][0].id, "hidden Clear must never be a D-pad destination");
    }

    static void grid() {
        Dialog dlg = new Dialog();
        View groupsKey = new View(dlg, 100), sortKey = new View(dlg, 101), catalogWrap = new View(dlg, 102);
        java.util.List<View> tileSlots = new java.util.ArrayList<>();
        java.util.List<java.util.List<View>> tileRows = new java.util.ArrayList<>();
        for (int width : new int[]{6, 2, 6, 3}) {
            java.util.List<View> row = new java.util.ArrayList<>();
            for (int c = 0; c < width; c++) {
                View tile = new View(dlg, tileSlots.size() + 1);
                row.add(tile);
                tileSlots.add(tile);
            }
            tileRows.add(row);
        }
        /* GRID_LINKS */
        check(tileRows.get(0).get(5).down == tileRows.get(1).get(1).id, "Down clamps to the short row's last column");
        check(tileRows.get(1).get(1).down == tileRows.get(2).get(1).id, "Down moves to the next physical section row");
        check(tileRows.get(2).get(5).up == tileRows.get(1).get(1).id, "Up climbs back to the correct physical row");
        check(tileRows.get(2).get(5).down == tileRows.get(3).get(2).id, "Down cannot skip a partial final row");
        check(tileRows.get(3).get(0).down == catalogWrap.id, "the last row leads to the catalog");
        check(catalogWrap.up == tileRows.get(3).get(0).id, "the catalog returns to the final row, regardless of group length");
    }

    static void release() {
        Menu menu = new Menu();
        // MainActivity opens the sheet on R1 down; the dialog can receive the orphaned up.
        check(menu.dispatchKeyEvent(new KeyEvent(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_UP, 0, 0)), "consume the opener release");
        check(!menu.closed, "the same shoulder press that opened the sheet cannot close it");
        tap(menu, KeyEvent.KEYCODE_BUTTON_R1);
        check(menu.closed, "a second, complete R1 press closes the sheet");
        Keyboard kb = new Keyboard();
        kb.dispatchKeyEvent(new KeyEvent(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP, 0, 0));
        check(kb.charKeys[1][0].clicks == 0, "an orphan confirm from a caller must not type into the keyboard");
    }

    static void touch() {
        Dialog dlg = new Dialog();
        View target = new View(dlg, 1);
        focusableTouchTarget(target);
        target.finishTap(new MotionEvent(MotionEvent.ACTION_CANCEL, 10, 10));
        target.finishTap(new MotionEvent(MotionEvent.ACTION_UP, 40, 10));
        check(dlg.focused == null && target.clicks == 0, "a canceled or outside release does not focus or click");
        target.finishTap(new MotionEvent(MotionEvent.ACTION_UP, 10, 10));
        check(dlg.focused == target && target.clicks == 1, "first tap focuses and clicks once");
    }

    public static void main(String[] args) {
        if (args[0].equals("keyboard")) keyboard();
        else if (args[0].equals("menu")) menu();
        else if (args[0].equals("results")) results();
        else if (args[0].equals("grid")) grid();
        else if (args[0].equals("release")) release();
        else if (args[0].equals("touch")) touch();
        else throw new IllegalArgumentException(args[0]);
        System.out.println("ok " + args[0]);
    }
}

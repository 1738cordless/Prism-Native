package dev.peanuts.ingame;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.onyx.ui.OnyxSounds;
import dev.peanuts.ui.MenuFeel;

import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 Nintendo Switch Horizon OS pull-out Game Menu (left sheet over the running game):
 * Synchronized with Switch Home (Basic Black #2D2D2D, Basic White #EBEBEB, OLED Pure),
 * Switch typography, square framed game cover, breathing aqua-cyan Switch selection cursor,
 * butter-smooth scroll tracking with zero out-of-frame clipping, inline Stop confirmation,
 * and non-focusable Switch Pro Controller footer.
 */
public final class GameMenu extends FrameLayout {

    /** One row: its solid icon, title, a value at its end (or a chevron), and what it does */
    public static final class Item {
        final String icon, title;
        final boolean chevron;
        final Runnable run;
        View row;
        final List<TextView> values = new ArrayList<>();   // the value at the row's end, in each menu that shows the row (the game menu, the bottom screen's Game)
        String valueText;
        boolean valueBad;

        public Item(String icon, String title, boolean chevron, Runnable run) { this.icon = icon; this.title = title; this.chevron = chevron; this.run = run; }

        public String icon() { return icon; }
        public String title() { return title; }
        public boolean chevron() { return chevron; }
        public void run() { if (run != null) run.run(); }
        /** A value view of another menu that shows this row (GameRows) */
        public void bind(TextView v) { values.add(v); value(valueText, valueBad); }

        public String valueText() { return valueText; }

        /** The value at the row's end (null: none); bad shows it in the colour of something that did not finish */
        public void value(String v, boolean bad) {
            valueText = v; valueBad = bad;
            for (TextView value : values) {
                Context vc = value.getContext();
                value.setText(v == null ? "" : v);
                value.setTextColor(bad ? Look.bad(vc) : Look.quiet(vc));
                value.setVisibility(v == null || v.isEmpty() ? GONE : VISIBLE);
            }
        }
    }

    private final View scrim;
    private final LinearLayout sheet, list;
    private final ScrollView scroll;
    private final ImageView cover;
    private final TextView name, version, time, note;
    private final FrameLayout bottom;
    private final List<Item> items = new ArrayList<>();
    private int widthPx;
    private final int rowPx;
    private final float text;
    private Item stop;
    private View stopRow;
    private LinearLayout ask;
    private TextView keep, stopNow;
    private int sel;            // the selected row (items, then Stop at items.size())
    private int askSel;         // inline Stop: 0 Keep playing, 1 Stop
    private boolean open, asking, pad;
    private ValueAnimator scrollAnim;
    private Look.SwitchBreathDrawable activeCursor;
    private java.util.function.LongSupplier startedAt = () -> 0;   // read at each opening: the game's start is known only after the menu is made
    /** After it has closed (gone) */
    public Runnable onClosed;

    public GameMenu(Context c, int widthPx, int rowPx, float text) {
        super(c);
        this.widthPx = widthPx;
        this.rowPx = Math.max(rowPx, Look.dp(c, 44));
        this.text = text;
        scrim = new View(c);
        scrim.setBackgroundColor(Look.scrim(c));
        scrim.setOnClickListener(v -> close(null));
        scrim.setContentDescription("Back to the game");
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout shell = new LinearLayout(c);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setElevation(Look.dp(c, 18));
        shell.setClickable(true);
        addView(shell, new LayoutParams(widthPx, LayoutParams.MATCH_PARENT, Gravity.START));

        sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(Look.sheet(c));
        shell.addView(sheet, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        // Crisp 1 px Switch right edge border separating sheet from running game
        View rightRule = new View(c);
        rightRule.setBackgroundColor(Look.hairline(c));
        shell.addView(rightRule, new LinearLayout.LayoutParams(Math.max(1, Look.dp(c, 1)), LayoutParams.MATCH_PARENT));

        // 1. Switch Header: square framed game cover, title, version pill, live session time
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Look.dp(c, 16), Look.dp(c, 14), Look.dp(c, 16), Look.dp(c, 12));
        cover = new ImageView(c);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Look.round(Look.chip(c), Look.dp(c, 2), Look.hairline(c), Math.max(1, Look.dp(c, 1))));
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Look.dp(c, 2)); }
        });
        cover.setClipToOutline(true);
        int cs = Look.dp(c, 56);
        head.addView(cover, new LinearLayout.LayoutParams(cs, cs));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Look.dp(c, 12), 0, 0, 0);
        name = label(c, 16, Look.text(c), true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);

        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, Look.dp(c, 5), 0, 0);
        version = label(c, 11.5f, Look.text(c), false);
        version.setBackground(Look.round(Look.chip(c), Look.dp(c, 2), Look.hairline(c), 1));
        version.setPadding(Look.dp(c, 6), Look.dp(c, 2), Look.dp(c, 6), Look.dp(c, 2));
        version.setVisibility(GONE);
        line.addView(version);

        time = label(c, 12.5f, Look.quiet(c), false);
        time.setSingleLine(true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.leftMargin = Look.dp(c, 8);
        line.addView(time, tl);
        col.addView(line);
        head.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sheet.addView(head);

        View topHair = new View(c);
        topHair.setBackgroundColor(Look.hairline(c));
        LinearLayout.LayoutParams thl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Look.dp(c, 1)));
        thl.leftMargin = thl.rightMargin = Look.dp(c, 12);
        sheet.addView(topHair, thl);

        // 2. Scrollable Switch action list between header and Stop
        scroll = new ScrollView(c) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;   // SwitchScrollFocus owns buttery spring tracking with zero 1-frame snap jumps
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(Look.dp(c, 10), Look.dp(c, 8), Look.dp(c, 10), Look.dp(c, 8));
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        scroll.addView(list);
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        note = label(c, 12, Look.ink(c), false);
        note.setPadding(Look.dp(c, 16), Look.dp(c, 4), Look.dp(c, 16), Look.dp(c, 4));
        note.setVisibility(GONE);
        sheet.addView(note);

        // 3. Pinned Stop section
        View hair = new View(c);
        hair.setBackgroundColor(Look.hairline(c));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Look.dp(c, 1)));
        hl.leftMargin = hl.rightMargin = Look.dp(c, 12);
        sheet.addView(hair, hl);

        bottom = new FrameLayout(c);
        bottom.setPadding(Look.dp(c, 10), Look.dp(c, 6), Look.dp(c, 10), Look.dp(c, 6));
        sheet.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4. Non-focusable 1:1 Switch Pro Controller footer bar
        LinearLayout footer = Look.switchFooter(c,
                new String[] {"B", "A"},
                new String[] {"Back", "OK"},
                new Runnable[] {this::back, this::confirm});
        sheet.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // The selection is the menu's own (move, confirm): nothing in it takes Android's focus.
        scroll.setFocusable(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        setVisibility(GONE);
    }

    TextView label(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * text);
        t.setTextColor(color);
        Typeface base = Look.font(c);
        t.setTypeface(bold ? Typeface.create(base, Typeface.BOLD) : base);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** The game: its name, its version (null until read) and when this session started (SystemClock.elapsedRealtime, 0 unknown; asked at each opening) */
    public void game(String gameName, String ver, java.util.function.LongSupplier started) {
        name.setText(gameName == null ? "" : gameName);
        version(ver);
        startedAt = started == null ? () -> 0 : started;
    }

    public void version(String ver) {
        version.setText(ver == null ? "" : ver);
        version.setVisibility(ver == null || ver.isEmpty() ? GONE : VISIBLE);
    }

    public void cover(Bitmap b) { if (b != null) cover.setImageBitmap(b); }

    /** The rows, top to bottom, and Stop */
    public void items(List<Item> rows, Item stopItem) {
        Context c = getContext();
        items.clear();
        list.removeAllViews();
        for (int i = 0; i < rows.size(); i++) {
            Item it = rows.get(i);
            items.add(it);
            if (i > 0) {
                View rule = new View(c);
                rule.setBackgroundColor(Look.hairline(c));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                dlp.leftMargin = dlp.rightMargin = Look.dp(c, 6);
                list.addView(rule, dlp);
            }
            it.row = row(it, false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            list.addView(it.row, rlp);
        }
        stop = stopItem;
        stopRow = row(stopItem, true);
        bottom.removeAllViews();
        bottom.addView(stopRow);
        sel = 0;
        paint();
    }

    private View row(Item it, boolean isStop) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(rowPx);
        r.setPadding(Look.dp(c, 12), Look.dp(c, 6), Look.dp(c, 12), Look.dp(c, 6));

        ImageView ic = new ImageView(c);
        Drawable d = isStop ? Look.tintedIcon(c, it.icon, Look.bad(c)) : Look.icon(c, it.icon, Look.Ink.MENU);
        if (d != null) ic.setImageDrawable(d);
        ic.setScaleType(ImageView.ScaleType.CENTER);
        int is = Look.dp(c, 28);
        r.addView(ic, new LinearLayout.LayoutParams(is, is));

        TextView t = label(c, 15, isStop ? Look.bad(c) : Look.text(c), isStop);
        t.setText(it.title);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(Look.dp(c, 10), 0, Look.dp(c, 8), 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView value = label(c, 12.5f, Look.quiet(c), false);
        value.setSingleLine(true);
        r.addView(value);
        it.bind(value);

        if (it.chevron) {
            ImageView ch = new ImageView(c);
            Drawable cd = c.getDrawable(dev.nxnative.android.R.drawable.ic_chevron);
            if (cd != null) { cd = cd.mutate(); cd.setTint(Look.quiet(c)); ch.setImageDrawable(cd); }
            int chs = Look.dp(c, 18);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(chs, chs);
            cl.leftMargin = Look.dp(c, 4);
            r.addView(ch, cl);
        }
        r.setClickable(true);
        r.setContentDescription(it.title);
        r.setOnClickListener(v -> {
            pad = false;
            sel = indexOf(it);
            paint();
            OnyxSounds.playClick(c);
            press(it);
        });
        return r;
    }

    private int indexOf(Item it) { int i = items.indexOf(it); return i >= 0 ? i : items.size(); }

    private void press(Item it) {
        if (it == stop) { askStop(); return; }
        if (it.run != null) it.run.run();
    }

    // ---- Stop asks once, inline: Keep playing (the safe choice first) or Stop ----

    private void askStop() {
        Context c = getContext();
        asking = true;
        askSel = 0;
        ask = new LinearLayout(c);
        ask.setOrientation(LinearLayout.VERTICAL);
        ask.setBackground(Look.round(Look.rowFill(c), Look.dp(c, 2), Look.hairline(c), Math.max(1, Look.dp(c, 1))));
        ask.setPadding(Look.dp(c, 12), Look.dp(c, 10), Look.dp(c, 12), Look.dp(c, 10));

        TextView q = label(c, 15, Look.text(c), true);
        q.setText("Stop the game?");
        ask.addView(q);

        TextView w = label(c, 12.5f, Look.quiet(c), false);
        w.setText("Unsaved progress is lost. The log stays for Share log.");
        w.setPadding(0, Look.dp(c, 4), 0, Look.dp(c, 10));
        ask.addView(w);

        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.HORIZONTAL);
        keep = button(c, "Keep playing", false, v -> { pad = false; OnyxSounds.playBack(c); cancelStop(); });
        stopNow = button(c, "Stop", true, v -> { pad = false; OnyxSounds.playClick(c); if (stop.run != null) stop.run.run(); });
        int btnH = Math.max(Look.dp(c, 40), Math.round(rowPx * 0.92f));
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, btnH, 1);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, btnH, 1);
        sl.leftMargin = Look.dp(c, 8);
        b.addView(keep, kl);
        b.addView(stopNow, sl);
        ask.addView(b);

        bottom.removeAllViews();
        bottom.addView(ask);
        ask.setAlpha(0f);
        ask.animate().alpha(1f).setDuration(Look.TAB_IN_MS).setInterpolator(Look.OUT);
        paint();
    }

    private TextView button(Context c, String s, boolean danger, View.OnClickListener l) {
        TextView t = label(c, 13.5f, danger ? Look.bad(c) : Look.text(c), true);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Look.round(Look.chip(c), Look.dp(c, 2), Look.hairline(c), 1));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    private void cancelStop() {
        asking = false;
        bottom.removeAllViews();
        bottom.addView(stopRow);
        paint();
    }

    // ---- The Switch Breathing Selection Cursor ----

    private void clearCursor() {
        if (activeCursor != null) {
            activeCursor.stop();
            activeCursor = null;
        }
    }

    /** The selected row's 1:1 Nintendo Switch crisp square breathing aqua-cyan cursor; reuses one cursor drawable with zero ghosting. */
    private void paint() {
        Context c = getContext();
        View target = null;
        if (pad && !asking) {
            target = sel < items.size() ? items.get(sel).row : stopRow;
        } else if (asking && keep != null) {
            if (pad && askSel == 0) target = keep;
            else if (pad && askSel == 1) target = stopNow;
        }
        if (target == null) clearCursor();
        else {
            if (activeCursor == null) activeCursor = Look.switchFocus(c, Look.SWITCH_RADIUS_DP, true);
            else activeCursor.start();
        }
        for (int i = 0; i <= items.size(); i++) {
            View r = i < items.size() ? items.get(i).row : stopRow;
            if (r == null) continue;
            if (r == target) {
                if (r.getBackground() != activeCursor) r.setBackground(activeCursor);
            } else if (r.getBackground() != null) {
                r.setBackground(null);
                r.invalidate();
            }
        }
        if (asking && keep != null) {
            if (keep == target) {
                if (keep.getBackground() != activeCursor) keep.setBackground(activeCursor);
            } else {
                keep.setBackground(Look.round(Look.chip(c), Look.dp(c, 2), Look.hairline(c), 1));
            }
            if (stopNow == target) {
                if (stopNow.getBackground() != activeCursor) stopNow.setBackground(activeCursor);
            } else {
                stopNow.setBackground(Look.round(Look.chip(c), Look.dp(c, 2), Look.hairline(c), 1));
            }
        }
    }

    /** Buttery 60/90/120 Hz spring scroll tracking: runs synchronously when laid out (zero 1-frame lag). */
    private void reveal() {
        View r = sel < items.size() ? items.get(sel).row : null;
        if (r == null) return;
        Runnable doReveal = () -> {
            if (!open || !scroll.isAttachedToWindow()) return;
            int visH = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
            if (visH <= 0) return;
            int maxY = Math.max(0, list.getHeight() - visH);
            if (maxY <= 0) return;
            Rect rect = new Rect(0, 0, r.getWidth(), r.getHeight());
            try {
                list.offsetDescendantRectToMyCoords(r, rect);
            } catch (IllegalArgumentException e) {
                return;
            }
            int curY = scroll.getScrollY();
            int padPx = Look.dp(getContext(), 40);
            int targetY = curY;
            if (sel == 0 && rect.bottom <= visH) {
                targetY = 0;
            } else if (sel == items.size() - 1 && rect.top >= maxY) {
                targetY = maxY;
            } else if (rect.top - padPx < curY) {
                targetY = Math.max(0, rect.top - padPx);
            } else if (rect.bottom + padPx > curY + visH) {
                targetY = Math.min(maxY, rect.bottom + padPx - visH);
            }
            if (scrollAnim != null) { scrollAnim.cancel(); scrollAnim = null; }
            dev.onyx.ui.SwitchScrollFocus.glideTo(scroll, targetY);
        };
        if (scroll.getHeight() > 0 && r.getHeight() > 0) doReveal.run();
        else scroll.post(doReveal);
    }

    /** A controller direction (dev.nxnative.android.PadPanel's UP, DOWN, LEFT, RIGHT) */
    public void move(boolean up, boolean down, boolean left, boolean right) {
        boolean was = pad;
        pad = true;
        if (!was) {
            paint();
            reveal();
            OnyxSounds.playNav(getContext());
            return;
        }
        if (asking) {
            int was2 = askSel;
            if (left) askSel = 0; else if (right) askSel = 1;
            if (askSel != was2) {
                MenuFeel.move(this);
                OnyxSounds.playNav(getContext());
            } else if (left || right) {
                MenuFeel.edge(this);
            }
            paint();
            return;
        }
        int from = sel;
        if (up && sel > 0) sel--;
        else if (down && sel < items.size()) sel++;
        if (sel != from) {
            MenuFeel.move(this);
            OnyxSounds.playNav(getContext());
        } else if (up || down) {
            MenuFeel.edge(this);
        }
        paint();
        reveal();
    }

    /** The controller's A */
    public void confirm() {
        boolean was = pad;
        pad = true;
        if (!was) { paint(); return; }
        MenuFeel.select(this);
        OnyxSounds.playClick(getContext());
        if (asking) {
            if (askSel == 0) cancelStop(); else if (stop.run != null) stop.run.run();
            return;
        }
        press(sel < items.size() ? items.get(sel) : stop);
    }

    /** The controller's B: the inline question goes, else the menu closes */
    public void back() {
        MenuFeel.back(this);
        OnyxSounds.playBack(getContext());
        if (asking) { cancelStop(); return; }
        close(null);
    }

    /** A line under the rows (a backup that did not finish), null to hide it */
    public void note(String s, boolean bad) {
        note.setText(s == null ? "" : s);
        note.setTextColor(bad ? Look.bad(getContext()) : Look.ink(getContext()));
        note.setVisibility(s == null ? GONE : VISIBLE);
    }

    // ---- Open and close ----

    public boolean isOpen() { return open; }

    /** The selection on a row (it): where the player comes back to, as from the quick menu to its row */
    public void at(Item it) {
        int i = items.indexOf(it);
        if (i < 0 || !open) return;
        sel = i;
        paint();
        reveal();
    }

    /** Slides in from the left (OPEN_MS, decelerating) while the scrim fades in; withPad: a controller opened it, the selection shows at once */
    public void open(boolean withPad) {
        if (open) return;
        open = true;
        pad = withPad || dev.onyx.ui.SwitchFocus.hasGamepad();
        MenuFeel.open(this);
        OnyxSounds.playEnter(getContext());
        asking = false;
        if (stopRow != null && stopRow.getParent() == null) { bottom.removeAllViews(); bottom.addView(stopRow); }
        sel = 0;
        note(null, false);
        time.setText(played());
        paint();
        scroll.scrollTo(0, 0);
        setVisibility(VISIBLE);
        if (pad) post(() -> { if (open) requestFocusFromTouch(); });
        View shell = getChildAt(1);
        shell.animate().cancel();
        scrim.animate().cancel();
        shell.setTranslationX(-widthPx);
        scrim.setAlpha(0f);
        shell.animate().translationX(0).setDuration(Look.OPEN_MS).setInterpolator(Look.OUT).withLayer().start();
        scrim.animate().alpha(1f).setDuration(Look.OPEN_MS).setInterpolator(Look.OUT).start();
    }

    /** A new width (the screen's size changed: InGamePanel.menuWidth); laid out again only when it differs */
    public void width(int px) {
        if (px <= 0 || px == widthPx) return;
        widthPx = px;
        View shell = getChildAt(1);
        ViewGroup.LayoutParams lp = shell.getLayoutParams();
        lp.width = px;
        shell.setLayoutParams(lp);
        if (!open) shell.setTranslationX(-px);
    }

    /** Slides out to the left (CLOSE_MS, accelerating); then runs after it is gone, and onClosed */
    public void close(Runnable then) {
        if (!open) { if (then != null) then.run(); return; }
        open = false;
        clearCursor();
        if (scrollAnim != null) { scrollAnim.cancel(); scrollAnim = null; }
        clearFocus();
        View shell = getChildAt(1);
        shell.animate().cancel();
        scrim.animate().cancel();
        scrim.animate().alpha(0f).setDuration(Look.CLOSE_MS).setInterpolator(Look.IN).start();
        shell.animate().translationX(-widthPx).setDuration(Look.CLOSE_MS).setInterpolator(Look.IN).withLayer().withEndAction(() -> {
            if (!open) setVisibility(GONE);
            if (then != null) then.run();
            if (onClosed != null) onClosed.run();
        }).start();
    }

    /** "Playing for 42 min", from when this session started */
    private String played() {
        long t = startedAt.getAsLong();
        if (t <= 0) return "";
        long min = (android.os.SystemClock.elapsedRealtime() - t) / 60000;
        if (min < 1) return "Just started";
        if (min < 60) return "Playing for " + min + " min";
        return "Playing for " + (min / 60) + " h" + (min % 60 > 0 ? " " + (min % 60) + " min" : "");
    }
}

package dev.onyx.ui;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dev.nxnative.android.R;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1:1 Nintendo Switch Horizon OS "Groups" flow for All Software:
 * - Full-width bottom sheet matching Switch empty state (illustration + "Create New Group")
 *   and populated state (3-tile collage cards + "Create New Group (+)" + (X) Delete)
 * - "Select software to add to the group." picker with 5-column cover grid, live numbered blue
 *   selection badges, right-side "Search by Keyword", live "N / 200" counter, and blue "Next (+)"
 * - Persists custom groups in SharedPreferences ("onyx_groups").
 */
public final class QlaunchGroups {
    private QlaunchGroups() {}

    private static final String PREFS = "onyx_groups";
    private static final String KEY_GROUPS = "groups_v1";
    private static final PathInterpolator SWITCH_EASE = new PathInterpolator(0.12f, 0.88f, 0.22f, 1.0f);

    public static final class Group {
        public final String name;
        public final List<String> titleIds;

        public Group(String name, List<String> titleIds) {
            this.name = name;
            this.titleIds = titleIds;
        }
    }

    public static List<Group> load(Context c) {
        List<Group> out = new ArrayList<>();
        if (c == null) return out;
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_GROUPS, "");
            if (raw == null || raw.isEmpty()) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "").trim();
                JSONArray ids = o.optJSONArray("ids");
                if (name.isEmpty() || ids == null) continue;
                List<String> list = new ArrayList<>(ids.length());
                for (int k = 0; k < ids.length(); k++) {
                    String id = ids.optString(k, "").trim();
                    if (!id.isEmpty()) list.add(id.toUpperCase(Locale.ROOT));
                }
                if (!list.isEmpty()) out.add(new Group(name, list));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static void save(Context c, List<Group> groups) {
        if (c == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Group g : groups) {
                JSONObject o = new JSONObject();
                o.put("name", g.name);
                JSONArray ids = new JSONArray();
                for (String id : g.titleIds) ids.put(id);
                o.put("ids", ids);
                arr.put(o);
            }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_GROUPS, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    public static Group find(Context c, String name) {
        if (c == null || name == null || name.isEmpty()) return null;
        for (Group g : load(c)) {
            if (g.name.equals(name)) return g;
        }
        return null;
    }

    /** Shows the 1:1 Switch "Groups" full-width bottom sheet. */
    public static void show(Activity a, List<QlaunchHome.Item> allItems, String activeGroupName,
                            Consumer<String> onSelectGroup, Runnable onOpenSort, Runnable onDismiss) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        Typeface swFont = OnyxTheme.switchFont(a);
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp > hDp;

        List<Group> groups = load(a);
        Map<String, QlaunchHome.Item> byId = new HashMap<>();
        for (QlaunchHome.Item it : allItems) {
            if (it.titleId != null) byId.put(it.titleId.toUpperCase(Locale.ROOT), it);
        }

        Dialog dlg = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @Override public boolean dispatchKeyEvent(KeyEvent raw) {
                KeyEvent e = OnyxTheme.appKeyEvent(a, raw);
                return super.dispatchKeyEvent(e) || e != raw;
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout backdrop = new FrameLayout(a);
        backdrop.setBackgroundColor(0x78000000);
        backdrop.setClickable(true);
        backdrop.setFocusable(false);
        backdrop.setDefaultFocusHighlightEnabled(false);
        backdrop.setAlpha(0f);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(pal.bg);
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setDefaultFocusHighlightEnabled(false);
        panel.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        panel.setElevation(PUi.dp(a, 16));
        panel.setClipChildren(true);
        panel.setClipToPadding(true);

        panel.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int corner = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 8));
            int padH = Math.max(PUi.dp(a, landscape ? 28 : 16), Math.max(Math.max(cut.left, cut.right) + PUi.dp(a, 12), corner));
            int padB = Math.max(PUi.dp(a, landscape ? 10 : 14), cut.bottom + PUi.dp(a, 8));
            v.setPadding(padH, PUi.dp(a, landscape ? 14 : 16), padH, padB);
            return in;
        });

        final List<QlaunchHome.PulsingFrameDrawable> frames = new ArrayList<>();
        final boolean[] closing = {false};
        final boolean[] suppressDismissCallback = {false};
        final Runnable[] focusedOk = {null};
        final Runnable[] focusedDelete = {null};
        final View[] deleteChipRef = {null};

        java.util.function.BiConsumer<Long, Runnable> dismissSmooth = (durMs, afterDismiss) -> {
            if (closing[0]) return;
            closing[0] = true;
            if (backdrop.isAttachedToWindow()) {
                backdrop.animate().cancel();
                panel.animate().cancel();
                backdrop.animate().alpha(0f).setDuration(durMs).setInterpolator(SWITCH_EASE).start();
                panel.animate().translationY(PUi.dp(a, 54)).alpha(0f).setDuration(durMs).setInterpolator(SWITCH_EASE)
                        .withEndAction(() -> {
                            try { dlg.dismiss(); } catch (Throwable ignored) {}
                            if (afterDismiss != null) afterDismiss.run();
                        }).start();
            } else {
                try { dlg.dismiss(); } catch (Throwable ignored) {}
                if (afterDismiss != null) afterDismiss.run();
            }
        };

        Runnable closeSheet = () -> {
            if (closing[0]) return;
            OnyxSounds.playBack(a);
            dismissSmooth.accept(135L, null);
        };

        Runnable dismissQuiet = () -> dismissSmooth.accept(115L, null);

        Runnable openCreateGroup = () -> {
            OnyxSounds.playClick(a);
            suppressDismissCallback[0] = true;
            dismissQuiet.run();
            showPicker(a, allItems, newGroup -> {
                List<Group> updated = load(a);
                updated.add(newGroup);
                save(a, updated);
                show(a, allItems, activeGroupName, onSelectGroup, onOpenSort, onDismiss);
            }, () -> show(a, allItems, activeGroupName, onSelectGroup, onOpenSort, onDismiss));
        };

        // ---- 1. HEADER: "Groups" left, optional "Create New Group (+)" button right ----
        LinearLayout header = PUi.row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(PUi.dp(a, 10), PUi.dp(a, 2), PUi.dp(a, 10), PUi.dp(a, 10));

        TextView titleTv = new TextView(a);
        titleTv.setText("Groups");
        titleTv.setTextSize(landscape ? 21 : 19);
        titleTv.setTextColor(pal.fg);
        titleTv.setTypeface(swFont);
        titleTv.setSingleLine(true);
        header.addView(titleTv, PUi.weight());

        View headerCreateBtn = null;
        if (!groups.isEmpty()) {
            FrameLayout createSlot = new FrameLayout(a);
            int pad = PUi.dp(a, 3);
            createSlot.setPadding(pad, pad, pad, pad);
            createSlot.setId(View.generateViewId());
            createSlot.setTag(QlaunchHome.OWN_FOCUS_TAG);
            createSlot.setFocusable(true);
            createSlot.setClickable(true);
            createSlot.setDefaultFocusHighlightEnabled(false);

            QlaunchHome.PulsingFrameDrawable cb = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
            frames.add(cb);
            createSlot.setForeground(cb);

            LinearLayout btn = PUi.row(a);
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(PUi.round(pal.dark ? 0xFF383A40 : 0xFFFFFFFF, PUi.dp(a, 3),
                    pal.dark ? 0xFF5A5E68 : 0xFF50545C, Math.max(1, PUi.dp(a, 1))));
            btn.setPadding(PUi.dp(a, 18), PUi.dp(a, 9), PUi.dp(a, 14), PUi.dp(a, 9));

            TextView bt = new TextView(a);
            bt.setText("Create New Group");
            bt.setTextSize(14.5f);
            bt.setTextColor(pal.fg);
            bt.setTypeface(swFont);
            bt.setSingleLine(true);
            btn.addView(bt, PUi.wrap());

            QlaunchHome.SwitchButtonGlyphView plus = new QlaunchHome.SwitchButtonGlyphView(a, "+", pal.fg, pal.dark ? 0xFF202020 : 0xFFFFFFFF);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(PUi.dp(a, 18), PUi.dp(a, 18));
            plp.setMarginStart(PUi.dp(a, 10));
            btn.addView(plus, plp);

            createSlot.addView(btn, PUi.wrap());
            createSlot.setOnFocusChangeListener((v, has) -> {
                cb.setActive(has);
                if (has) {
                    focusedOk[0] = openCreateGroup;
                    focusedDelete[0] = null;
                    if (deleteChipRef[0] != null) deleteChipRef[0].setVisibility(View.GONE);
                    OnyxSounds.playNav(a);
                    Haptics.play(v, Haptics.Word.TICK);
                }
            });
            createSlot.setOnClickListener(v -> openCreateGroup.run());
            header.addView(createSlot, PUi.wrap());
            headerCreateBtn = createSlot;
        }
        panel.addView(header, PUi.fill());

        View topLine = new View(a);
        topLine.setBackgroundColor(pal.hairline);
        panel.addView(topLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));

        // ---- 2. BODY: Empty State (f_56.jpg) OR Group Collage Cards (f_86.jpg / f_88.jpg) ----
        final View[] initialFocusView = {null};
        if (groups.isEmpty()) {
            LinearLayout emptyWrap = new LinearLayout(a);
            emptyWrap.setOrientation(LinearLayout.VERTICAL);
            emptyWrap.setGravity(Gravity.CENTER);
            emptyWrap.setPadding(PUi.dp(a, 24), PUi.dp(a, 16), PUi.dp(a, 24), PUi.dp(a, 16));

            GroupsIntroDiagramView diagram = new GroupsIntroDiagramView(a, pal);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    PUi.dp(a, landscape ? 370 : 280), PUi.dp(a, landscape ? 112 : 88));
            emptyWrap.addView(diagram, dlp);

            TextView desc = new TextView(a);
            desc.setText("You can sort your favorite software titles however you want!\nUsing themed groups can help make titles easier to find too.");
            desc.setTextSize(landscape ? 15f : 13.5f);
            desc.setTextColor(pal.fg);
            desc.setTypeface(swFont);
            desc.setGravity(Gravity.CENTER);
            desc.setLineSpacing(PUi.dp(a, 4), 1f);
            LinearLayout.LayoutParams desclp = PUi.wrap();
            desclp.topMargin = PUi.dp(a, 18);
            emptyWrap.addView(desc, desclp);

            FrameLayout bigCreate = new FrameLayout(a);
            int pad = PUi.dp(a, 4);
            bigCreate.setPadding(pad, pad, pad, pad);
            bigCreate.setId(View.generateViewId());
            bigCreate.setTag(QlaunchHome.OWN_FOCUS_TAG);
            bigCreate.setFocusable(true);
            bigCreate.setClickable(true);
            bigCreate.setDefaultFocusHighlightEnabled(false);

            QlaunchHome.PulsingFrameDrawable bcb = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
            frames.add(bcb);
            bigCreate.setForeground(bcb);

            TextView btnTv = new TextView(a);
            btnTv.setText("Create New Group");
            btnTv.setTextSize(16.5f);
            btnTv.setTextColor(pal.fg);
            btnTv.setTypeface(swFont);
            btnTv.setGravity(Gravity.CENTER);
            btnTv.setBackground(PUi.round(pal.dark ? 0xFF383A40 : 0xFFFFFFFF, PUi.dp(a, 4),
                    pal.dark ? 0xFF4C4F58 : 0xFFDCDCE0, Math.max(1, PUi.dp(a, 1))));
            btnTv.setElevation(PUi.dp(a, 2));
            bigCreate.addView(btnTv, new FrameLayout.LayoutParams(
                    PUi.dp(a, landscape ? 310 : 250), PUi.dp(a, 52)));

            bigCreate.setNextFocusUpId(bigCreate.getId());
            bigCreate.setNextFocusDownId(bigCreate.getId());
            bigCreate.setNextFocusLeftId(bigCreate.getId());
            bigCreate.setNextFocusRightId(bigCreate.getId());
            bigCreate.setOnFocusChangeListener((v, has) -> {
                bcb.setActive(has);
                if (has) {
                    focusedOk[0] = openCreateGroup;
                    focusedDelete[0] = null;
                }
            });
            bigCreate.setOnClickListener(v -> openCreateGroup.run());
            bcb.setActive(true);
            focusedOk[0] = openCreateGroup;
            LinearLayout.LayoutParams bclp = PUi.wrap();
            bclp.topMargin = PUi.dp(a, 20);
            emptyWrap.addView(bigCreate, bclp);
            initialFocusView[0] = bigCreate;

            panel.addView(emptyWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            ScrollView scroll = new ScrollView(a);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setClipChildren(true);
            scroll.setClipToPadding(true);
            scroll.setFocusable(false);
            scroll.setFocusableInTouchMode(false);
            scroll.setDefaultFocusHighlightEnabled(false);
            scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

            LinearLayout gridWrap = new LinearLayout(a);
            gridWrap.setOrientation(LinearLayout.VERTICAL);
            gridWrap.setPadding(PUi.dp(a, 16), PUi.dp(a, 18), PUi.dp(a, 16), PUi.dp(a, 18));

            int cols = landscape ? (wDp >= 720 ? 4 : 3) : 2;
            int cardW = PUi.dp(a, landscape ? 168 : 148);
            List<View> cardSlots = new ArrayList<>();
            LinearLayout curRow = null;

            // If currently filtered to a custom group, show an "All Software" card first so returning is instant
            int itemIndex = 0;
            if (activeGroupName != null && !activeGroupName.isEmpty()) {
                curRow = PUi.row(a);
                curRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                gridWrap.addView(curRow, PUi.fill());

                List<Bitmap> sampleArts = new ArrayList<>();
                for (QlaunchHome.Item it : allItems) {
                    if (it.icon != null) sampleArts.add(it.icon);
                    if (sampleArts.size() >= 3) break;
                }
                Runnable pickAll = () -> {
                    OnyxSounds.playClick(a);
                    dismissQuiet.run();
                    if (onSelectGroup != null) onSelectGroup.accept("");
                };
                View allCard = buildGroupCard(a, pal, swFont, "All Software", sampleArts, cardW, frames,
                        () -> {
                            focusedOk[0] = pickAll;
                            focusedDelete[0] = null;
                            if (deleteChipRef[0] != null) deleteChipRef[0].setVisibility(View.GONE);
                        }, pickAll);
                curRow.addView(allCard, PUi.wrap());
                cardSlots.add(allCard);
                itemIndex++;
            }

            for (int gi = 0; gi < groups.size(); gi++) {
                final int groupIndex = gi;
                final Group g = groups.get(gi);
                if (itemIndex % cols == 0) {
                    curRow = PUi.row(a);
                    curRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    PUi.add(gridWrap, curRow, itemIndex == 0 ? 0 : 12);
                }

                List<Bitmap> arts = new ArrayList<>();
                for (String tid : g.titleIds) {
                    QlaunchHome.Item it = byId.get(tid.toUpperCase(Locale.ROOT));
                    if (it != null && it.icon != null) arts.add(it.icon);
                    if (arts.size() >= 3) break;
                }

                Runnable pickGroup = () -> {
                    OnyxSounds.playClick(a);
                    dismissQuiet.run();
                    if (onSelectGroup != null) onSelectGroup.accept(g.name);
                };
                Runnable deleteGroup = () -> {
                    OnyxSounds.playBack(a);
                    List<Group> cur = load(a);
                    if (groupIndex >= 0 && groupIndex < cur.size()) {
                        String removedName = cur.get(groupIndex).name;
                        cur.remove(groupIndex);
                        save(a, cur);
                        String nextActive = removedName.equals(activeGroupName) ? "" : activeGroupName;
                        if (removedName.equals(activeGroupName) && onSelectGroup != null) {
                            onSelectGroup.accept("");
                        }
                        suppressDismissCallback[0] = true;
                        dismissQuiet.run();
                        show(a, allItems, nextActive, onSelectGroup, onOpenSort, onDismiss);
                    }
                };

                View card = buildGroupCard(a, pal, swFont, g.name, arts, cardW, frames,
                        () -> {
                            focusedOk[0] = pickGroup;
                            focusedDelete[0] = deleteGroup;
                            if (deleteChipRef[0] != null) deleteChipRef[0].setVisibility(View.VISIBLE);
                        }, pickGroup);

                LinearLayout.LayoutParams clp = PUi.wrap();
                if (itemIndex % cols > 0) clp.setMarginStart(PUi.dp(a, 14));
                curRow.addView(card, clp);
                cardSlots.add(card);
                itemIndex++;
            }

            // Deterministic focus wiring between cards and top-right "Create New Group" button
            for (int i = 0; i < cardSlots.size(); i++) {
                View c = cardSlots.get(i);
                c.setNextFocusLeftId(i > 0 ? cardSlots.get(i - 1).getId() : c.getId());
                c.setNextFocusRightId(i + 1 < cardSlots.size() ? cardSlots.get(i + 1).getId() : c.getId());
                if (i < cols && headerCreateBtn != null) c.setNextFocusUpId(headerCreateBtn.getId());
                else if (i >= cols) c.setNextFocusUpId(cardSlots.get(i - cols).getId());
                else c.setNextFocusUpId(c.getId());
                c.setNextFocusDownId(i + cols < cardSlots.size() ? cardSlots.get(i + cols).getId() : c.getId());
            }
            if (headerCreateBtn != null && !cardSlots.isEmpty()) {
                headerCreateBtn.setNextFocusDownId(cardSlots.get(0).getId());
            }
            initialFocusView[0] = !cardSlots.isEmpty() ? cardSlots.get(0) : headerCreateBtn;

            scroll.addView(gridWrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        // ---- 3. FLUSH BOTTOM FOOTER ----
        View botLine = new View(a);
        botLine.setBackgroundColor(pal.hairline);
        panel.addView(botLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));

        LinearLayout footer = PUi.row(a);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.setPadding(PUi.dp(a, 6), PUi.dp(a, 8), PUi.dp(a, 6), PUi.dp(a, 2));

        ImageView cg = new ImageView(a);
        cg.setImageResource(pal.dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        cg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        footer.addView(cg, new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 28)));

        footer.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));

        Runnable sortGroups = () -> {
            List<Group> cur = load(a);
            if (cur.size() < 2) return;
            OnyxSounds.playClick(a);
            boolean asc = true;
            for (int i = 1; i < cur.size(); i++) {
                if (cur.get(i - 1).name.compareToIgnoreCase(cur.get(i).name) > 0) { asc = false; break; }
            }
            final boolean rev = asc;
            cur.sort((x, y) -> rev ? y.name.compareToIgnoreCase(x.name) : x.name.compareToIgnoreCase(y.name));
            save(a, cur);
            suppressDismissCallback[0] = true;
            dismissQuiet.run();
            show(a, allItems, activeGroupName, onSelectGroup, onOpenSort, onDismiss);
        };
        LinearLayout sortChip = footerChip(a, pal, "Y", "Sort Groups", swFont, groups.size() >= 2 ? v -> sortGroups.run() : null);
        sortChip.setAlpha(groups.size() >= 2 ? 1f : 0.35f);
        if (!groups.isEmpty()) footer.addView(sortChip, PUi.wrap());

        LinearLayout delChip = footerChip(a, pal, "X", "Delete", swFont, v -> {
            if (focusedDelete[0] != null) focusedDelete[0].run();
        });
        delChip.setVisibility(View.GONE);
        deleteChipRef[0] = delChip;
        LinearLayout.LayoutParams dlp = PUi.wrap();
        dlp.setMarginStart(PUi.dp(a, 20));
        footer.addView(delChip, dlp);

        LinearLayout backChip = footerChip(a, pal, "B", "Back", swFont, v -> closeSheet.run());
        LinearLayout.LayoutParams blp = PUi.wrap();
        blp.setMarginStart(PUi.dp(a, 20));
        footer.addView(backChip, blp);

        LinearLayout okChip = footerChip(a, pal, "A", "OK", swFont, v -> {
            if (focusedOk[0] != null) focusedOk[0].run();
        });
        LinearLayout.LayoutParams olp = PUi.wrap();
        olp.setMarginStart(PUi.dp(a, 20));
        footer.addView(okChip, olp);
        panel.addView(footer, PUi.fill());

        backdrop.setOnClickListener(v -> closeSheet.run());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        plp.topMargin = PUi.dp(a, landscape ? 24 : 40);
        backdrop.addView(panel, plp);

        dlg.setContentView(backdrop, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dlg.setOnKeyListener((d, rawCode, rawEv) -> {
            KeyEvent ev = OnyxTheme.appKeyEvent(a, rawEv);
            int code = ev.getKeyCode();
            if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) {
                if ((code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER) && focusedOk[0] != null) {
                    focusedOk[0].run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    closeSheet.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_X && focusedDelete[0] != null) {
                    focusedDelete[0].run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_Y && groups.size() >= 2) {
                    sortGroups.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_START) {
                    openCreateGroup.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_L1) {
                    closeSheet.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_R1 && onOpenSort != null) {
                    OnyxSounds.playClick(a);
                    suppressDismissCallback[0] = true;
                    dismissQuiet.run();
                    onOpenSort.run();
                    return true;
                }
            }
            return false;
        });

        dlg.setOnDismissListener(d -> {
            for (QlaunchHome.PulsingFrameDrawable f : frames) f.stop();
            if (!suppressDismissCallback[0] && onDismiss != null) onDismiss.run();
        });

        applyDialogWindow(dlg);
        dlg.show();
        hideSystemBars(dlg);

        backdrop.animate().alpha(1f).setDuration(140).setInterpolator(SWITCH_EASE).start();
        float startY = PUi.dp(a, 80);
        panel.setTranslationY(startY);
        panel.setAlpha(0f);
        panel.animate().translationY(0f).alpha(1f).setDuration(165).setInterpolator(SWITCH_EASE).start();

        if (initialFocusView[0] != null) {
            initialFocusView[0].post(() -> initialFocusView[0].requestFocus());
        }
    }

    /** Exact 1:1 Switch Group Card: 3-tile collage (1 large left + 2 stacked right) + group name below. */
    private static View buildGroupCard(Activity a, QlaunchHome.Palette pal, Typeface swFont,
                                       String name, List<Bitmap> arts, int cardW,
                                       List<QlaunchHome.PulsingFrameDrawable> frames,
                                       Runnable onFocus, Runnable onClick) {
        FrameLayout slot = new FrameLayout(a);
        int pad = PUi.dp(a, 4);
        slot.setPadding(pad, pad, pad, pad);
        slot.setId(View.generateViewId());
        slot.setTag(QlaunchHome.OWN_FOCUS_TAG);
        slot.setFocusable(true);
        slot.setClickable(true);
        slot.setDefaultFocusHighlightEnabled(false);

        QlaunchHome.PulsingFrameDrawable border = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        frames.add(border);
        slot.setForeground(border);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PUi.round(pal.dark ? 0xFF383A40 : 0xFFFFFFFF, PUi.dp(a, 3),
                pal.dark ? 0xFF4B4E56 : 0xFFE2E2E6, Math.max(1, PUi.dp(a, 1))));
        card.setElevation(PUi.dp(a, 2));
        int innerPad = PUi.dp(a, 8);
        card.setPadding(innerPad, innerPad, innerPad, PUi.dp(a, 10));

        int collageW = cardW - innerPad * 2;
        int gap = PUi.dp(a, 4);
        int bigSz = Math.round((collageW - gap) * 0.66f);
        int smallSz = Math.max(1, (bigSz - gap) / 2);

        LinearLayout collage = PUi.row(a);
        collage.setGravity(Gravity.CENTER_VERTICAL);
        collage.addView(collageTile(a, pal, arts.size() > 0 ? arts.get(0) : null),
                new LinearLayout.LayoutParams(bigSz, bigSz));

        LinearLayout rightCol = new LinearLayout(a);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.addView(collageTile(a, pal, arts.size() > 1 ? arts.get(1) : null),
                new LinearLayout.LayoutParams(smallSz, smallSz));
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(smallSz, smallSz);
        s2.topMargin = gap;
        rightCol.addView(collageTile(a, pal, arts.size() > 2 ? arts.get(2) : null), s2);

        LinearLayout.LayoutParams rlp = PUi.wrap();
        rlp.setMarginStart(gap);
        collage.addView(rightCol, rlp);
        card.addView(collage, PUi.wrap());

        TextView label = new TextView(a);
        label.setText(name);
        label.setTextSize(14.5f);
        label.setTextColor(pal.fg);
        label.setTypeface(swFont);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(collageW, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = PUi.dp(a, 9);
        card.addView(label, llp);

        slot.addView(card, new FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT));
        slot.setOnFocusChangeListener((v, has) -> {
            border.setActive(has);
            if (has) {
                OnyxSounds.playNav(a);
                Haptics.play(v, Haptics.Word.TICK);
                if (onFocus != null) onFocus.run();
            }
        });
        slot.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        return slot;
    }

    private static View collageTile(Activity a, QlaunchHome.Palette pal, Bitmap bmp) {
        if (bmp != null) {
            ImageView iv = new ImageView(a);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            return iv;
        }
        View empty = new View(a);
        empty.setBackgroundColor(pal.dark ? 0xFF474A52 : 0xFFE5E6EA);
        return empty;
    }

    /** Exact 1:1 Switch "Select software to add to the group." picker (matches f_58.jpg & f_73.jpg). */
    private static void showPicker(Activity a, List<QlaunchHome.Item> allItems,
                                   Consumer<Group> onCreated, Runnable onCancel) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        QlaunchHome.Palette pal = new QlaunchHome.Palette(a);
        Typeface swFont = OnyxTheme.switchFont(a);
        int wDp = a.getResources().getConfiguration().screenWidthDp;
        int hDp = a.getResources().getConfiguration().screenHeightDp;
        boolean landscape = wDp > hDp;
        int switchBlue = 0xFF2B4AF0;

        Dialog dlg = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @Override public boolean dispatchKeyEvent(KeyEvent raw) {
                KeyEvent e = OnyxTheme.appKeyEvent(a, raw);
                return super.dispatchKeyEvent(e) || e != raw;
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            int corner = QlaunchHome.safeCornerInsetPx(in, PUi.dp(a, 8));
            int padH = Math.max(PUi.dp(a, landscape ? 28 : 14), Math.max(Math.max(cut.left, cut.right) + PUi.dp(a, 10), corner));
            int padT = Math.max(PUi.dp(a, landscape ? 14 : 18), cut.top + PUi.dp(a, 8));
            int padB = Math.max(PUi.dp(a, landscape ? 10 : 14), cut.bottom + PUi.dp(a, 8));
            v.setPadding(padH, padT, padH, padB);
            return in;
        });

        final LinkedHashSet<String> selectedIds = new LinkedHashSet<>();
        final String[] keyword = {""};
        final boolean[] sortByTitle = {false};
        final List<QlaunchHome.PulsingFrameDrawable> frames = new ArrayList<>();
        final Map<String, TextView> badgeViews = new HashMap<>();
        final Map<String, View> washViews = new HashMap<>();
        final boolean[] closing = {false};
        final Runnable[] rebuildGrid = {null};

        // Header: "Select software to add to the group." left + "[R] Sort/Filter" right (1:1 grp_60s.png)
        LinearLayout headerRow = PUi.row(a);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(PUi.dp(a, 8), PUi.dp(a, 2), PUi.dp(a, 8), PUi.dp(a, 10));

        TextView heading = new TextView(a);
        heading.setText("Select software to add to the group.");
        heading.setTextSize(landscape ? 20 : 17.5f);
        heading.setTextColor(pal.fg);
        heading.setTypeface(swFont);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        headerRow.addView(heading, PUi.weight());

        Runnable togglePickerSort = () -> {
            OnyxSounds.playClick(a);
            sortByTitle[0] = !sortByTitle[0];
            if (rebuildGrid[0] != null) rebuildGrid[0].run();
        };
        LinearLayout rSort = footerChip(a, pal, "R", "Sort/Filter", swFont, v -> togglePickerSort.run());
        headerRow.addView(rSort, PUi.wrap());
        root.addView(headerRow, PUi.fill());

        View topLine = new View(a);
        topLine.setBackgroundColor(pal.hairline);
        root.addView(topLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));

        // Main Split: Left 5-col cover grid + floating Switch speech-bubble callout + Right sidebar (Search by Keyword, N/200, Next (+))
        LinearLayout body = PUi.row(a);
        body.setPadding(0, PUi.dp(a, 8), 0, PUi.dp(a, 8));

        FrameLayout gridStage = new FrameLayout(a);
        gridStage.setClipChildren(true);
        gridStage.setClipToPadding(true);

        ScrollView gridScroll = new ScrollView(a) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) { return 0; }
        };
        gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.setClipChildren(true);
        gridScroll.setClipToPadding(true);
        gridScroll.setFocusable(false);
        gridScroll.setFocusableInTouchMode(false);
        gridScroll.setDefaultFocusHighlightEnabled(false);
        gridScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        LinearLayout gridBox = new LinearLayout(a);
        gridBox.setOrientation(LinearLayout.VERTICAL);
        gridBox.setPadding(PUi.dp(a, 4), PUi.dp(a, 2), PUi.dp(a, 14), PUi.dp(a, 24));
        gridScroll.addView(gridBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gridStage.addView(gridScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1:1 Switch white speech-bubble title callout floating above/below the focused tile (matches grp_60s.png & grp_72s.png)
        QlaunchAllSoftware.SwitchCalloutView callout = new QlaunchAllSoftware.SwitchCalloutView(a, pal);
        callout.setVisibility(View.INVISIBLE);
        gridStage.addView(callout, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Subtle right-edge Switch scrollbar thumb between grid and right sidebar
        View scrollThumb = new View(a);
        scrollThumb.setBackground(PUi.round(pal.dark ? 0xFF666666 : 0xFFC6C6C6, PUi.dp(a, 2), 0, 0));
        scrollThumb.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams stlp = new FrameLayout.LayoutParams(PUi.dp(a, 3.5f), PUi.dp(a, 44), Gravity.TOP | Gravity.END);
        stlp.setMargins(0, PUi.dp(a, 6), PUi.dp(a, 3), 0);
        gridStage.addView(scrollThumb, stlp);

        body.addView(gridStage, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3.1f));

        View vDiv = new View(a);
        vDiv.setBackgroundColor(pal.hairline);
        LinearLayout.LayoutParams vdlp = new LinearLayout.LayoutParams(Math.max(1, PUi.dp(a, 1)), ViewGroup.LayoutParams.MATCH_PARENT);
        vdlp.setMargins(PUi.dp(a, 4), PUi.dp(a, 4), PUi.dp(a, 4), PUi.dp(a, 4));
        body.addView(vDiv, vdlp);

        final View[] focusedTileRef = {null};
        final View[] firstRowRef = {null};
        final SwitchMotion.SmoothScroller groupScroller = new SwitchMotion.SmoothScroller(gridScroll);

        Runnable updateScrollThumb = () -> {
            int vh = gridScroll.getHeight();
            int ch = gridBox.getHeight();
            if (vh <= 0 || ch <= vh + PUi.dp(a, 4)) {
                scrollThumb.setVisibility(View.INVISIBLE);
                return;
            }
            int trackH = Math.max(PUi.dp(a, 24), vh - PUi.dp(a, 12));
            int thumbH = Math.max(PUi.dp(a, 32), Math.round(trackH * ((float) vh / ch)));
            float frac = Math.max(0f, Math.min(1f, (float) gridScroll.getScrollY() / Math.max(1, ch - vh)));
            ViewGroup.LayoutParams lp = scrollThumb.getLayoutParams();
            if (lp.height != thumbH) {
                lp.height = thumbH;
                scrollThumb.setLayoutParams(lp);
            }
            scrollThumb.setTranslationY(frac * Math.max(0, trackH - thumbH));
            scrollThumb.setVisibility(View.VISIBLE);
        };

        Runnable positionCallout = () -> {
            View tile = focusedTileRef[0];
            if (tile == null || tile.getWidth() == 0 || gridStage.getWidth() == 0) {
                callout.setVisibility(View.INVISIBLE);
                return;
            }
            int[] tileLoc = new int[2], stageLoc = new int[2];
            tile.getLocationInWindow(tileLoc);
            gridStage.getLocationInWindow(stageLoc);
            int relX = tileLoc[0] - stageLoc[0];
            int relY = tileLoc[1] - stageLoc[1];
            int viewport = gridStage.getHeight();
            if (relY >= viewport || relY + tile.getHeight() <= 0) {
                callout.setVisibility(View.INVISIBLE);
                return;
            }
            int tileCenterX = relX + tile.getWidth() / 2;
            int maxW = Math.max(1, Math.min(gridStage.getWidth() - PUi.dp(a, 20), PUi.dp(a, landscape ? 360 : 250)));
            callout.setMaxWidthPx(maxW);
            callout.measure(
                    View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int cw = callout.getMeasuredWidth();
            int ch = callout.getMeasuredHeight();

            boolean placeBelow = (firstRowRef[0] != null && tile.getParent() == firstRowRef[0]) || relY < ch;
            if (placeBelow && relY + tile.getHeight() + ch > viewport && relY >= ch) placeBelow = false;
            callout.setPointerUp(placeBelow);

            float tx = tileCenterX - cw * 0.5f;
            float maxX = Math.max(0f, gridStage.getWidth() - cw - PUi.dp(a, 12));
            tx = Math.max(PUi.dp(a, 6), Math.min(maxX, tx));
            float ty = placeBelow ? (relY + tile.getHeight() - 1) : (relY - ch + 1);
            callout.setPointerCenterX(tileCenterX - tx);
            callout.setTranslationX(tx);
            callout.setTranslationY(ty);
            callout.setVisibility(View.VISIBLE);
        };

        gridScroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            positionCallout.run();
            updateScrollThumb.run();
        });

        Runnable smoothFrameFocusedRow = () -> {
            View tile = focusedTileRef[0];
            if (tile == null) return;
            View parentRow = tile.getParent() instanceof View ? (View) tile.getParent() : tile;
            int vh = gridScroll.getHeight();
            if (vh <= 0) return;
            int curY = gridScroll.getScrollY();
            int rowTop = parentRow.getTop();
            int rowBot = parentRow.getBottom();
            int margin = Math.min(tile.getHeight() / 2, vh / 4);
            int targetY = curY;
            if (firstRowRef[0] != null && parentRow == firstRowRef[0]) {
                targetY = 0;
            } else if (rowTop < curY + margin) {
                targetY = rowTop - margin;
            } else if (rowBot > curY + vh - margin) {
                targetY = rowBot - vh + margin;
            }
            int maxY = Math.max(0, gridBox.getHeight() - vh);
            int clamped = Math.max(0, Math.min(maxY, targetY));
            groupScroller.glideTo(clamped);
        };

        // Right Sidebar
        LinearLayout side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER_HORIZONTAL);
        side.setPadding(PUi.dp(a, 10), PUi.dp(a, 8), PUi.dp(a, 4), PUi.dp(a, 8));

        FrameLayout searchSlot = new FrameLayout(a);
        int sp = PUi.dp(a, 3);
        searchSlot.setPadding(sp, sp, sp, sp);
        searchSlot.setId(View.generateViewId());
        searchSlot.setTag(QlaunchHome.OWN_FOCUS_TAG);
        searchSlot.setFocusable(true);
        searchSlot.setClickable(true);
        searchSlot.setDefaultFocusHighlightEnabled(false);
        QlaunchHome.PulsingFrameDrawable sb = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        frames.add(sb);
        searchSlot.setForeground(sb);

        LinearLayout searchInner = PUi.row(a);
        searchInner.setGravity(Gravity.CENTER_VERTICAL);
        searchInner.setPadding(PUi.dp(a, 6), PUi.dp(a, 10), PUi.dp(a, 6), PUi.dp(a, 10));
        TextView magIcon = new TextView(a);
        magIcon.setText("\uD83D\uDD0D");
        magIcon.setTextSize(15f);
        magIcon.setTextColor(switchBlue);
        LinearLayout.LayoutParams mlp = PUi.wrap();
        mlp.setMarginEnd(PUi.dp(a, 8));
        searchInner.addView(magIcon, mlp);
        TextView searchBtn = new TextView(a);
        searchBtn.setText("Search by Keyword");
        searchBtn.setTextSize(14.5f);
        searchBtn.setTextColor(pal.fg2);
        searchBtn.setTypeface(swFont);
        searchBtn.setSingleLine(true);
        searchBtn.setEllipsize(TextUtils.TruncateAt.END);
        searchInner.addView(searchBtn, PUi.weight());
        LinearLayout searchWrap = new LinearLayout(a);
        searchWrap.setOrientation(LinearLayout.VERTICAL);
        searchWrap.addView(searchInner, PUi.fill());
        View searchRule = new View(a);
        searchRule.setBackgroundColor(pal.hairline);
        searchWrap.addView(searchRule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));
        searchSlot.addView(searchWrap, PUi.fill());
        searchSlot.setOnFocusChangeListener((v, has) -> {
            sb.setActive(has);
            if (has) {
                focusedTileRef[0] = null;
                callout.setVisibility(View.INVISIBLE);
                OnyxSounds.playNav(a);
                Haptics.play(v, Haptics.Word.TICK);
            }
        });
        side.addView(searchSlot, PUi.fill());

        side.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));

        TextView countTv = new TextView(a);
        countTv.setText("0 / 200");
        countTv.setTextSize(17f);
        countTv.setTextColor(pal.fg);
        countTv.setTypeface(swFont);
        countTv.setGravity(Gravity.CENTER);
        side.addView(countTv, PUi.wrap());

        side.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));

        FrameLayout nextSlot = new FrameLayout(a);
        nextSlot.setPadding(sp, sp, sp, sp);
        nextSlot.setId(View.generateViewId());
        nextSlot.setTag(QlaunchHome.OWN_FOCUS_TAG);
        nextSlot.setFocusable(true);
        nextSlot.setClickable(true);
        nextSlot.setDefaultFocusHighlightEnabled(false);
        QlaunchHome.PulsingFrameDrawable nb = new QlaunchHome.PulsingFrameDrawable(a, pal.cyan, pal.cyanBright, false);
        frames.add(nb);
        nextSlot.setForeground(nb);

        FrameLayout nextBtn = new FrameLayout(a);
        nextBtn.setBackground(PUi.round(switchBlue, PUi.dp(a, 4), 0, 0));
        nextBtn.setAlpha(0.45f);
        TextView nextTv = new TextView(a);
        nextTv.setText("Next");
        nextTv.setTextSize(15.5f);
        nextTv.setTextColor(Color.WHITE);
        nextTv.setTypeface(swFont);
        nextTv.setGravity(Gravity.CENTER);
        nextBtn.addView(nextTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        TextView nextPlus = new TextView(a);
        nextPlus.setText("+");
        nextPlus.setTextSize(10f);
        nextPlus.setTextColor(switchBlue);
        nextPlus.setTypeface(Typeface.create(Typeface.SANS_SERIF, 800, false));
        nextPlus.setGravity(Gravity.CENTER);
        nextPlus.setBackground(PUi.round(Color.WHITE, PUi.dp(a, 99), 0, 0));
        FrameLayout.LayoutParams nplp = new FrameLayout.LayoutParams(PUi.dp(a, 16), PUi.dp(a, 16), Gravity.TOP | Gravity.END);
        nplp.setMargins(0, PUi.dp(a, 6), PUi.dp(a, 6), 0);
        nextBtn.addView(nextPlus, nplp);
        nextSlot.addView(nextBtn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 50)));
        nextSlot.setOnFocusChangeListener((v, has) -> {
            nb.setActive(has);
            if (has) {
                focusedTileRef[0] = null;
                callout.setVisibility(View.INVISIBLE);
                OnyxSounds.playNav(a);
                Haptics.play(v, Haptics.Word.TICK);
            }
        });
        side.addView(nextSlot, PUi.fill());
        body.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Runnable refreshBadges = () -> {
            int n = selectedIds.size();
            countTv.setText(n + " / 200");
            nextBtn.setAlpha(n > 0 ? 1.0f : 0.45f);
            for (Map.Entry<String, TextView> en : badgeViews.entrySet()) {
                boolean sel = selectedIds.contains(en.getKey());
                TextView bv = en.getValue();
                if (sel) {
                    bv.setText("\u2713");
                    bv.setBackground(PUi.round(0xFF314FE6, PUi.dp(a, 99), 0, 0));
                } else {
                    bv.setText("");
                    bv.setBackground(PUi.round(0x38000000, PUi.dp(a, 99), 0xCCFFFFFF, PUi.dp(a, 1.5f)));
                }
                bv.setVisibility(View.VISIBLE);
                View wash = washViews.get(en.getKey());
                if (wash != null) wash.setVisibility(sel ? View.VISIBLE : View.GONE);
            }
        };

        Runnable proceedNext = () -> {
            if (selectedIds.isEmpty()) {
                Toast.makeText(a, "Select at least one software title first.", Toast.LENGTH_SHORT).show();
                return;
            }
            OnyxSounds.playClick(a);
            QlaunchKeyboard.show(a, "Enter a group name", "", name -> {
                String clean = name == null ? "" : name.trim();
                if (clean.isEmpty()) return;
                closing[0] = true;
                dlg.dismiss();
                if (onCreated != null) onCreated.accept(new Group(clean, new ArrayList<>(selectedIds)));
            });
        };
        nextSlot.setOnClickListener(v -> proceedNext.run());

        int cols = landscape ? 6 : 3;
        int gridDp = Math.max(200, Math.round(wDp * 0.67f));
        int tileDp = Math.max(58, (gridDp / cols) - 12);
        int tilePx = PUi.dp(a, tileDp);

        rebuildGrid[0] = () -> {
            gridBox.removeAllViews();
            badgeViews.clear();
            washViews.clear();
            focusedTileRef[0] = null;
            firstRowRef[0] = null;
            callout.setVisibility(View.INVISIBLE);

            // Right-aligned Switch sort caption above the grid (matches grp_60s.png "By Time Last Played")
            TextView sortCaption = new TextView(a);
            sortCaption.setText(sortByTitle[0] ? "By Title" : "By Time Last Played");
            sortCaption.setTextSize(13f);
            sortCaption.setTextColor(pal.fg2);
            sortCaption.setTypeface(swFont);
            sortCaption.setGravity(Gravity.END);
            sortCaption.setPadding(PUi.dp(a, 4), 0, PUi.dp(a, 6), PUi.dp(a, 6));
            gridBox.addView(sortCaption, PUi.fill());

            String q = keyword[0].trim().toLowerCase(Locale.ROOT);
            List<QlaunchHome.Item> filtered = new ArrayList<>();
            for (QlaunchHome.Item it : allItems) {
                if (q.isEmpty() || (it.name != null && it.name.toLowerCase(Locale.ROOT).contains(q))) {
                    filtered.add(it);
                }
            }
            if (sortByTitle[0]) {
                filtered.sort((x, y) -> String.valueOf(x.name).compareToIgnoreCase(String.valueOf(y.name)));
            }
            List<View> gridSlots = new ArrayList<>();
            View firstTile = null;
            for (int i = 0; i < filtered.size(); i += cols) {
                LinearLayout row = PUi.row(a);
                row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                if (firstRowRef[0] == null) firstRowRef[0] = row;
                for (int k = 0; k < cols && i + k < filtered.size(); k++) {
                    final QlaunchHome.Item item = filtered.get(i + k);
                    final String idKey = item.titleId.toUpperCase(Locale.ROOT);
                    QlaunchHome.TileHolder th = QlaunchHome.buildSoftwareTile(a, item, tilePx, pal, null);
                    th.slot.setId(View.generateViewId());
                    frames.add(th.border);

                    // 1:1 Switch milky translucent white wash overlay on selected tiles (matches grp_72s.png)
                    View wash = new View(a);
                    wash.setBackgroundColor(0x66FFFFFF);
                    wash.setVisibility(View.GONE);
                    if (th.slot.getChildCount() > 0 && th.slot.getChildAt(0) instanceof ViewGroup) {
                        ((ViewGroup) th.slot.getChildAt(0)).addView(wash,
                                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    }
                    washViews.put(idKey, wash);

                    TextView badge = new TextView(a);
                    badge.setTextSize(13.5f);
                    badge.setTextColor(Color.WHITE);
                    badge.setTypeface(Typeface.create(Typeface.SANS_SERIF, 800, false));
                    badge.setIncludeFontPadding(false);
                    badge.setGravity(Gravity.CENTER);
                    badge.setBackground(PUi.round(0x38000000, PUi.dp(a, 99), 0xCCFFFFFF, PUi.dp(a, 1.5f)));
                    FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(PUi.dp(a, 24), PUi.dp(a, 24), Gravity.TOP | Gravity.END);
                    blp.setMargins(0, PUi.dp(a, 10), PUi.dp(a, 10), 0);
                    th.slot.addView(badge, blp);
                    badgeViews.put(idKey, badge);

                    th.slot.setOnFocusChangeListener((v, has) -> {
                        th.border.setActive(has);
                        if (has) {
                            focusedTileRef[0] = v;
                            boolean needsBuild = !item.ready && !item.building && item.supported;
                            callout.setTitle(item.name, needsBuild);
                            smoothFrameFocusedRow.run();
                            positionCallout.run();
                            if (v.getWidth() == 0) v.post(positionCallout);
                            OnyxSounds.playNav(a);
                            Haptics.play(v, Haptics.Word.TICK);
                        }
                    });
                    th.slot.setOnClickListener(v -> {
                        OnyxSounds.playClick(a);
                        Haptics.play(v, Haptics.Word.CLICK);
                        if (selectedIds.contains(idKey)) selectedIds.remove(idKey);
                        else if (selectedIds.size() < 200) selectedIds.add(idKey);
                        refreshBadges.run();
                    });
                    row.addView(th.slot, PUi.wrap());
                    gridSlots.add(th.slot);
                    if (firstTile == null) firstTile = th.slot;
                }
                gridBox.addView(row, PUi.fill());
            }
            gridBox.post(updateScrollThumb);
            // Deterministic D-pad focus graph between grid tiles and right-side Search / Next buttons
            int nSlots = gridSlots.size();
            for (int idx = 0; idx < nSlots; idx++) {
                View s = gridSlots.get(idx);
                int r = idx / cols, c = idx % cols;
                s.setNextFocusLeftId(c > 0 ? gridSlots.get(idx - 1).getId() : s.getId());
                if (c + 1 < cols && idx + 1 < nSlots) {
                    s.setNextFocusRightId(gridSlots.get(idx + 1).getId());
                } else {
                    s.setNextFocusRightId(r == 0 ? searchSlot.getId() : nextSlot.getId());
                }
                s.setNextFocusUpId(idx - cols >= 0 ? gridSlots.get(idx - cols).getId() : s.getId());
                if (idx + cols < nSlots) {
                    s.setNextFocusDownId(gridSlots.get(idx + cols).getId());
                } else if (r * cols + cols < nSlots) {
                    s.setNextFocusDownId(gridSlots.get(nSlots - 1).getId());
                } else {
                    s.setNextFocusDownId(s.getId());
                }
            }
            searchSlot.setNextFocusDownId(nextSlot.getId());
            searchSlot.setNextFocusUpId(searchSlot.getId());
            searchSlot.setNextFocusRightId(searchSlot.getId());
            nextSlot.setNextFocusUpId(searchSlot.getId());
            nextSlot.setNextFocusDownId(nextSlot.getId());
            nextSlot.setNextFocusRightId(nextSlot.getId());
            if (nSlots > 0) {
                View rightTop = gridSlots.get(Math.min(cols - 1, nSlots - 1));
                searchSlot.setNextFocusLeftId(rightTop.getId());
                nextSlot.setNextFocusLeftId(gridSlots.get(nSlots - 1).getId());
            }
            refreshBadges.run();
            if (firstTile != null) {
                final View ft = firstTile;
                ft.post(ft::requestFocus);
            } else {
                searchSlot.post(searchSlot::requestFocus);
            }
        };

        searchSlot.setOnClickListener(v -> {
            OnyxSounds.playClick(a);
            QlaunchKeyboard.show(a, "Search by Keyword", keyword[0], q -> {
                keyword[0] = q == null ? "" : q.trim();
                searchBtn.setText(keyword[0].isEmpty() ? "Search by Keyword" : "\"" + keyword[0] + "\"");
                rebuildGrid[0].run();
            });
        });

        // Footer
        View botLine = new View(a);
        botLine.setBackgroundColor(pal.hairline);
        root.addView(botLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, PUi.dp(a, 1))));

        LinearLayout footer = PUi.row(a);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.setPadding(PUi.dp(a, 6), PUi.dp(a, 8), PUi.dp(a, 6), PUi.dp(a, 2));

        ImageView cg = new ImageView(a);
        cg.setImageResource(pal.dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        cg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        footer.addView(cg, new LinearLayout.LayoutParams(PUi.dp(a, 28), PUi.dp(a, 28)));
        footer.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));

        Runnable cancelPicker = () -> {
            if (closing[0]) return;
            closing[0] = true;
            OnyxSounds.playBack(a);
            root.animate().cancel();
            root.animate().alpha(0f).scaleX(0.985f).scaleY(0.985f).setDuration(125).setInterpolator(SWITCH_EASE)
                    .withEndAction(() -> {
                        try { dlg.dismiss(); } catch (Throwable ignored) {}
                        if (onCancel != null) onCancel.run();
                    }).start();
        };

        footer.addView(footerChip(a, pal, "B", "Back", swFont, v -> cancelPicker.run()), PUi.wrap());
        LinearLayout okChip = footerChip(a, pal, "A", "OK", swFont, null);
        LinearLayout.LayoutParams olp = PUi.wrap();
        olp.setMarginStart(PUi.dp(a, 20));
        footer.addView(okChip, olp);
        root.addView(footer, PUi.fill());

        dlg.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dlg.setOnKeyListener((d, rawCode, rawEv) -> {
            KeyEvent ev = OnyxTheme.appKeyEvent(a, rawEv);
            int code = ev.getKeyCode();
            if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) {
                if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    cancelPicker.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_R1) {
                    togglePickerSort.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BUTTON_START) {
                    proceedNext.run();
                    return true;
                }
            }
            return false;
        });
        dlg.setOnDismissListener(d -> {
            groupScroller.cancel();
            for (QlaunchHome.PulsingFrameDrawable f : frames) f.stop();
        });

        applyDialogWindow(dlg);
        dlg.show();
        hideSystemBars(dlg);
        rebuildGrid[0].run();
        root.setAlpha(0f);
        root.setScaleX(0.985f);
        root.setScaleY(0.985f);
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(145).setInterpolator(SWITCH_EASE).start();
    }

    private static LinearLayout footerChip(Activity a, QlaunchHome.Palette pal, String glyph, String label,
                                           Typeface font, View.OnClickListener click) {
        LinearLayout wrap = PUi.row(a);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        if (click != null) {
            wrap.setOnClickListener(click);
        }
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

    private static void applyDialogWindow(Dialog dlg) {
        Window w = dlg.getWindow();
        if (w != null) {
            w.setWindowAnimations(0);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    private static void hideSystemBars(Dialog dlg) {
        Window w = dlg.getWindow();
        if (w == null) return;
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        try {
            w.setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                ctrl.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } catch (Throwable ignored) {}
    }

    /** Exact 1:1 Switch Groups empty-state diagram (4x3 grid with blue selected tiles -> blue arrow -> grouped row). */
    private static final class GroupsIntroDiagramView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path arrow = new Path();
        private final boolean dark;

        GroupsIntroDiagramView(Context c, QlaunchHome.Palette pal) {
            super(c);
            this.dark = pal.dark;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            int cardBg = dark ? 0xFF383A40 : 0xFFF2F2F4;
            int cardBorder = dark ? 0xFF565A64 : 0xFFC4C6CC;
            int grayCell = dark ? 0xFF525660 : 0xFFCBCED4;
            int switchBlue = 0xFF2B4AF0;

            float boxW = w * 0.40f;
            float boxH = h * 0.90f;
            float top = (h - boxH) * 0.5f;

            // Left mini All Software card
            drawMiniCard(canvas, 0f, top, boxW, boxH, cardBg, cardBorder, grayCell, switchBlue, false);
            // Right mini Grouped card
            drawMiniCard(canvas, w - boxW, top, boxW, boxH, cardBg, cardBorder, grayCell, switchBlue, true);

            // Center blue arrow
            float cx = w * 0.5f, cy = h * 0.5f;
            float aw = w * 0.085f, ah = h * 0.24f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(switchBlue);
            arrow.reset();
            arrow.moveTo(cx - aw * 0.55f, cy - ah * 0.28f);
            arrow.lineTo(cx, cy - ah * 0.28f);
            arrow.lineTo(cx, cy - ah * 0.60f);
            arrow.lineTo(cx + aw * 0.62f, cy);
            arrow.lineTo(cx, cy + ah * 0.60f);
            arrow.lineTo(cx, cy + ah * 0.28f);
            arrow.lineTo(cx - aw * 0.55f, cy + ah * 0.28f);
            arrow.close();
            canvas.drawPath(arrow, p);
        }

        private void drawMiniCard(Canvas canvas, float x, float y, float w, float h,
                                  int bg, int border, int grayCell, int blueCell, boolean grouped) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(bg);
            rf.set(x, y, x + w, y + h);
            canvas.drawRoundRect(rf, 4f, 4f, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(border);
            canvas.drawRoundRect(rf, 4f, 4f, p);

            // Mini header & footer rules
            float headY = y + h * 0.18f;
            float footY = y + h * 0.88f;
            canvas.drawLine(x + w * 0.06f, headY, x + w * 0.94f, headY, p);
            canvas.drawLine(x + w * 0.06f, footY, x + w * 0.94f, footY, p);

            // 6x3 mini grid
            float padX = w * 0.08f;
            float padY = h * 0.06f;
            float gw = w - padX * 2f;
            float gh = (footY - headY) - padY * 2f;
            int cols = 6, rows = 3;
            float gap = 3f;
            float cw = (gw - gap * (cols - 1)) / cols;
            float ch = (gh - gap * (rows - 1)) / rows;
            p.setStyle(Paint.Style.FILL);
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    boolean isBlue = grouped
                            ? (r == 0 && c < 4)
                            : ((r == 0 && c == 4) || (r == 1 && (c == 2 || c == 5)) || (r == 2 && c == 1));
                    if (grouped && !isBlue) continue;
                    p.setColor(isBlue ? blueCell : grayCell);
                    float cx = x + padX + c * (cw + gap);
                    float cy = headY + padY + r * (ch + gap);
                    canvas.drawRect(cx, cy, cx + cw, cy + ch, p);
                }
            }
        }
    }
}

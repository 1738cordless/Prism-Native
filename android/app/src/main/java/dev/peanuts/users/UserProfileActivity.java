package dev.peanuts.users;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.nxnative.android.R;
import dev.nxnative.android.UserSaves;
import dev.onyx.ui.OnyxSounds;
import dev.onyx.ui.OnyxTheme;
import dev.onyx.ui.QlaunchHome;
import dev.onyx.ui.SwitchMotion;
import dev.peanuts.launch.PlayLedger;
import dev.peanuts.launch.PlayTime;
import dev.peanuts.ui.Feel;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.Library;
import dev.peanuts.ui.PUi;

/**
 * Native Nintendo Switch Horizon OS User Page ("<Name>'s Page"):
 * - Left Switch sidebar (Profile, Play Activity, User Settings) with Switch Blue active bar & breathing cyan cursor
 * - Right detail pane showing large framed avatar, stats strip (total play time, games played, saves),
 *   Switch Play Activity list with game cover art, play-time bars, last played dates, and quick User Settings.
 */
public final class UserProfileActivity extends Activity {
    public static final String EXTRA_UID = "dev.peanuts.user.uid";
    public static final String EXTRA_INDEX = "dev.peanuts.user.index";

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private String uid;
    private int userIndex;
    private int activeTab = 0;   // 0 = Profile, 1 = Play Activity, 2 = User Settings

    private boolean dark;
    private Typeface font;
    private int bg, sideBg, text, quiet, ink, bar, frame, frameBright, fill, rule, hairline, trackCol, cyanBar;
    private float scale;
    private final List<RowSurface> surfaces = new ArrayList<>();
    private List<GameStat> cachedStats = Collections.emptyList();
    private long totalSaveBytes = 0;
    private int totalSavesCount = 0;
    private boolean statsLoaded = false;
    private boolean exiting = false;

    private View mountedTop, mountedSide, mountedDivider, mountedOptions;

    public static void open(Activity a, String uid, int index) {
        Intent i = new Intent(a, UserProfileActivity.class);
        i.putExtra(EXTRA_UID, uid);
        i.putExtra(EXTRA_INDEX, index);
        a.startActivity(i);
    }

    private static final class GameStat {
        final String titleId, name;
        final long playMs, lastPlayed, lastRunMs, saveBytes;
        final boolean hasSave;
        GameStat(String titleId, String name, long playMs, long lastPlayed, long lastRunMs, boolean hasSave, long saveBytes) {
            this.titleId = titleId; this.name = name;
            this.playMs = playMs; this.lastPlayed = lastPlayed; this.lastRunMs = lastRunMs;
            this.hasSave = hasSave; this.saveBytes = saveBytes;
        }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        OnyxTheme.applyWindow(this);
        uid = getIntent().getStringExtra(EXTRA_UID);
        userIndex = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (saved != null) activeTab = saved.getInt("tab", 0);
        initTheme();
        buildUi();
        loadStatsAsync();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", activeTab);
    }

    @Override protected void onResume() {
        super.onResume();
        if (statsLoaded) {
            // Refresh avatar/name if user returned from PictureActivity or Rename
            buildUi();
        }
    }

    @Override protected void onDestroy() {
        stopAnimations();
        super.onDestroy();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent ev) {
        if (ev.getAction() == KeyEvent.ACTION_UP && ev.getKeyCode() == KeyEvent.KEYCODE_BUTTON_B) {
            exitWithFade();
            return true;
        }
        return super.dispatchKeyEvent(ev);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        exitWithFade();
    }

    private void initTheme() {
        dark = OnyxTheme.dark(this);
        font = OnyxTheme.switchFont(this);
        bg = OnyxTheme.bg(this);
        sideBg = OnyxTheme.style(this) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        text = dark ? 0xFFF7F7F7 : 0xFF232323;
        quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        ink = dark ? 0xFF56E2D8 : 0xFF3150F0;
        bar = ink;
        frame = SwitchMotion.SWITCH_CYAN_BASE;
        frameBright = SwitchMotion.SWITCH_CYAN_BRIGHT;
        fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        trackCol = dark ? 0xFF47494F : 0xFFDADCE2;
        cyanBar = dark ? 0xFF56E2D8 : 0xFF00B8D4;

        Rect full = QlaunchHome.fullDisplayBounds(this);
        float d = Math.max(1f, getResources().getDisplayMetrics().density);
        float wDp = full.width() / d;
        float hDp = full.height() / d;
        scale = Math.max(0.78f, Math.min(1.25f, Math.min(wDp / 960f, hDp / 540f)));
    }

    private int px(float units) { return PUi.dp(this, units * scale); }
    private static int optionsStart(int width) { return Math.round(width * 0.367f); }
    private static int optionsEnd(int width) { return Math.round(width * 0.929f); }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
    }

    private TextView label(CharSequence name, float size, int color) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setTypeface(font);
        t.setTextSize(size * scale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private View line(boolean strong) {
        View v = new View(this);
        v.setBackgroundColor(strong ? rule : hairline);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    private void stopAnimations() {
        for (RowSurface s : surfaces) s.stopPulse();
        surfaces.clear();
    }

    private void exitWithFade() {
        if (exiting) return;
        exiting = true;
        OnyxSounds.playBack(this);
        stopAnimations();
        if (mountedOptions == null) { finish(); return; }
        for (View p : new View[] { mountedTop, mountedSide, mountedDivider, mountedOptions }) {
            if (p == null) continue;
            p.animate().cancel();
            if (p == mountedOptions) {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE)
                        .withEndAction(() -> { QlaunchHome.requestEntranceFade(); finish(); }).start();
            } else {
                p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE).start();
            }
        }
    }

    private UsersPort.User currentUser() {
        List<UsersPort.User> all = UsersPort.list(this);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).uid.equals(uid)) {
                userIndex = i;
                return all.get(i);
            }
        }
        return all.isEmpty() ? null : all.get(0);
    }

    private void loadStatsAsync() {
        final Context app = getApplicationContext();
        final String targetUid = uid;
        new Thread(() -> {
            Map<String, PlayLedger.Entry> play = PlayTime.all(app);
            List<UserSaves.Saved> saves = UserSaves.of(app, targetUid);
            Map<String, UserSaves.Saved> saveById = new LinkedHashMap<>();
            Map<String, Long> saveBytesMap = new LinkedHashMap<>();
            long sumBytes = 0;
            for (UserSaves.Saved s : saves) {
                String k = s.titleId.toUpperCase(Locale.ROOT);
                saveById.put(k, s);
                long b = UserSaves.bytes(s.dir);
                saveBytesMap.put(k, b);
                sumBytes += b;
            }
            Map<String, GameStat> merged = new LinkedHashMap<>();
            for (Map.Entry<String, PlayLedger.Entry> e : play.entrySet()) {
                String tid = e.getKey().toUpperCase(Locale.ROOT);
                PlayLedger.Entry pe = e.getValue();
                UserSaves.Saved sv = saveById.get(tid);
                String name = sv != null && !sv.name.isEmpty() && !sv.name.equalsIgnoreCase(tid) ? sv.name : Library.knownTitleName(app, tid);
                merged.put(tid, new GameStat(tid, name, pe.ms, pe.last, pe.lastRun, sv != null, saveBytesMap.getOrDefault(tid, 0L)));
            }
            for (UserSaves.Saved sv : saves) {
                String tid = sv.titleId.toUpperCase(Locale.ROOT);
                if (!merged.containsKey(tid)) {
                    String name = !sv.name.isEmpty() && !sv.name.equalsIgnoreCase(tid) ? sv.name : Library.knownTitleName(app, tid);
                    merged.put(tid, new GameStat(tid, name, 0L, 0L, 0L, true, saveBytesMap.getOrDefault(tid, 0L)));
                }
            }
            List<GameStat> list = new ArrayList<>(merged.values());
            Collections.sort(list, (x, y) -> {
                int c = Long.compare(y.playMs, x.playMs);
                if (c != 0) return c;
                c = Long.compare(y.lastPlayed, x.lastPlayed);
                if (c != 0) return c;
                return x.name.compareToIgnoreCase(y.name);
            });
            final long finalSum = sumBytes;
            final int finalSaves = saves.size();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                cachedStats = list;
                totalSaveBytes = finalSum;
                totalSavesCount = finalSaves;
                statsLoaded = true;
                buildUi();
            });
        }, "pn-user-profile").start();
    }

    private void buildUi() {
        stopAnimations();
        UsersPort.User u = currentUser();
        if (u == null) { finish(); return; }
        UserPictures.Picture pic = UserPictures.of(getFilesDir(), u.uid, userIndex);
        boolean isActive = u.uid.equals(UsersPort.defaultUid(this));
        List<UsersPort.User> allUsers = UsersPort.list(this);

        FrameLayout host = new FrameLayout(this);
        host.setBackgroundColor(bg);

        ScrollView options = new ScrollView(this);
        options.setBackgroundColor(bg);
        options.setClipToPadding(true);
        options.setFocusable(false);
        dev.onyx.ui.SwitchScrollFocus.attach(options, px(48));
        options.setVerticalScrollBarEnabled(false);
        options.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FrameLayout optionsContainer = new FrameLayout(this);
        options.addView(optionsContainer, new FrameLayout.LayoutParams(MATCH, WRAP));

        ScrollView side = new ScrollView(this);
        side.setBackgroundColor(sideBg);
        side.setClipToPadding(true);
        side.setFocusable(false);
        dev.onyx.ui.SwitchScrollFocus.attach(side, px(44));
        side.setVerticalScrollBarEnabled(false);
        side.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout sideCol = new LinearLayout(this);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setPadding(0, px(27), 0, px(18));
        side.addView(sideCol, new FrameLayout.LayoutParams(MATCH, WRAP));

        View sideDivider = new View(this);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);

        // Top Switch Header ("<Name>'s Page")
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(bg);
        LinearLayout titleRow = PUi.row(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(px(27), 0, px(22), 0);

        int avHeaderDp = Math.max(28, Math.round(36 * scale));
        FrameLayout headAv = UserFace.box(this, u.name, pic, avHeaderDp, avHeaderDp / 2, false);
        titleRow.addView(headAv, new LinearLayout.LayoutParams(PUi.dp(this, avHeaderDp), PUi.dp(this, avHeaderDp)));

        TextView title = label(u.name + "'s Page", 24, text);
        title.setAccessibilityHeading(true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(px(14), 0, px(10), 0);
        titleRow.addView(title, PUi.weight());

        TextView badge = label(isActive ? "Active Profile" : "User Profile", 14, isActive ? ink : quiet);
        badge.setPadding(px(12), px(5), px(12), px(5));
        badge.setBackground(PUi.round(fill, px(99), hairline, 1));
        titleRow.addView(badge, PUi.wrap());

        top.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(65)));
        top.addView(line(true));

        // Build the 3 Switch pages
        LinearLayout[] pages = {
                buildProfileOverviewPage(u, pic, isActive),
                buildPlayActivityPage(u),
                buildUserSettingsPage(u, isActive, allUsers.size())
        };
        String[] labels = { "Profile", "Play Activity", "User Settings" };
        TextView[] entries = new TextView[labels.length];

        java.util.function.IntConsumer selectTab = idx -> {
            activeTab = idx;
            for (int i = 0; i < entries.length; i++) {
                entries[i].setSelected(i == idx);
                entries[i].setFocusedByDefault(i == idx);
                entries[i].setTextColor(i == idx ? ink : text);
            }
            optionsContainer.removeAllViews();
            LinearLayout page = pages[idx];
            if (page.getParent() instanceof ViewGroup) ((ViewGroup) page.getParent()).removeView(page);
            optionsContainer.addView(page, new FrameLayout.LayoutParams(MATCH, WRAP));
            options.scrollTo(0, 0);
        };

        Runnable focusRight = () -> {
            View first = findFirstFocusable(pages[activeTab]);
            if (first != null) first.requestFocus();
        };

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            if (i == 2) {
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, 1);
                dlp.topMargin = px(8);
                dlp.bottomMargin = px(8);
                sideCol.addView(line(false), dlp);
            }
            TextView entry = label(labels[i], 18, text);
            entry.setMinHeight(px(53));
            entry.setPadding(px(19), px(4), px(6), px(4));
            entry.setFocusable(true);
            entry.setClickable(true);
            ownFocus(entry);
            RowSurface surf = new RowSurface(false, true, false);
            surfaces.add(surf);
            entry.setBackground(surf);
            entries[i] = entry;
            sideCol.addView(entry, new LinearLayout.LayoutParams(MATCH, WRAP));

            entry.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    OnyxSounds.playDock(this);
                    if (activeTab != idx) selectTab.accept(idx);
                }
            });
            entry.setOnClickListener(v -> {
                OnyxSounds.playClick(this);
                Haptics.play(v, Haptics.Word.CLICK);
                if (activeTab != idx) selectTab.accept(idx);
                if (!v.isInTouchMode()) focusRight.run();
            });
            entry.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    OnyxSounds.playNav(this);
                    focusRight.run();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP && idx == 0) return true;
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && idx == labels.length - 1) return true;
                return false;
            });
        }

        // Pressing Left from the right pane smoothly returns to the selected sidebar tab
        View.OnKeyListener leftToSidebar = (v, code, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                View nextL = android.view.FocusFinder.getInstance().findNextFocus(optionsContainer, v, View.FOCUS_LEFT);
                if (nextL == null || nextL == v) {
                    OnyxSounds.playDock(this);
                    entries[activeTab].requestFocus();
                    return true;
                }
            }
            return false;
        };
        for (LinearLayout p : pages) attachKeyListener(p, leftToSidebar);

        // Bottom Switch Footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));
        LinearLayout hints = PUi.row(this);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(px(27), 0, px(22), 0);
        ImageView pad = new ImageView(this);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(34), px(34)));
        hints.addView(PUi.spacer(this));
        hints.addView(prompt("B", "Back", this::exitWithFade));
        hints.addView(prompt("A", "OK", () -> {
            View f = host.findFocus();
            if (f != null && f.isClickable() && f.isEnabled()) f.performClick();
        }));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(53)));

        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(0, MATCH, Gravity.TOP | Gravity.LEFT);
        FrameLayout.LayoutParams divLp = new FrameLayout.LayoutParams(1, MATCH, Gravity.TOP | Gravity.LEFT);
        host.addView(options, new FrameLayout.LayoutParams(MATCH, MATCH));
        host.addView(side, leftLp);
        host.addView(sideDivider, divLp);
        host.addView(top, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        host.addView(footer, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));

        options.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int width = Math.max(1, QlaunchHome.fullDisplayBounds(this).width() - safe.left - safe.right);
            int edge = Math.round(width * 0.024f);
            top.setPadding(safe.left + edge, safe.top, safe.right + edge, 0);
            footer.setPadding(safe.left + edge, 0, safe.right + edge, safe.bottom);
            leftLp.leftMargin = safe.left;
            leftLp.width = Math.round(width * 0.322f);
            leftLp.topMargin = safe.top + px(65) + 1;
            leftLp.bottomMargin = safe.bottom + px(53) + 1;
            side.setLayoutParams(leftLp);
            side.setPadding(Math.round(width * 0.058f), 0, Math.round(width * 0.024f), 0);
            divLp.leftMargin = safe.left + leftLp.width;
            divLp.topMargin = leftLp.topMargin;
            divLp.bottomMargin = leftLp.bottomMargin;
            sideDivider.setLayoutParams(divLp);
            options.setPadding(safe.left + optionsStart(width), leftLp.topMargin,
                    safe.right + width - optionsEnd(width), leftLp.bottomMargin);
            return in;
        });

        mountedTop = top;
        mountedSide = side;
        mountedDivider = sideDivider;
        mountedOptions = options;
        setContentView(host);
        OnyxTheme.applyWindow(this);
        host.requestApplyInsets();

        selectTab.accept(activeTab);
        if (!statsLoaded) {
            for (View p : new View[] { top, side, sideDivider, options }) {
                p.setAlpha(0f);
                p.animate().alpha(1f).setStartDelay(35).setDuration(225).setInterpolator(SwitchMotion.SWITCH_EASE).start();
            }
        }
        final View focusTarget = entries[activeTab];
        dev.onyx.ui.SwitchFocus.ensureOnWindowReady(getWindow(), () -> focusTarget);
    }

    private LinearLayout makePage() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(0, px(24), 0, px(28));
        return p;
    }

    private LinearLayout buildProfileOverviewPage(UsersPort.User u, UserPictures.Picture pic, boolean isActive) {
        LinearLayout p = makePage();

        // 1. Switch Hero Card (Large Avatar + Name + Icon Source + Quick Change Picture tap)
        LinearLayout hero = PUi.row(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(px(18), px(18), px(18), px(18));
        hero.setBackground(PUi.round(fill, px(4), hairline, 1));

        int avDp = Math.max(76, Math.round(98 * scale));
        FrameLayout avWrap = new FrameLayout(this);
        avWrap.setFocusable(true);
        avWrap.setClickable(true);
        ownFocus(avWrap);
        RowSurface avSurf = new RowSurface(false, false, false, true);
        surfaces.add(avSurf);
        avWrap.setForeground(avSurf);
        int avPad = px(4);
        avWrap.setPadding(avPad, avPad, avPad, avPad);
        avWrap.addView(UserFace.box(this, u.name, pic, avDp, 10, false),
                new FrameLayout.LayoutParams(PUi.dp(this, avDp), PUi.dp(this, avDp)));
        avWrap.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(this); });
        avWrap.setOnClickListener(v -> {
            OnyxSounds.playClick(this);
            Haptics.play(v, Haptics.Word.CLICK);
            startActivity(new Intent(this, PictureActivity.class)
                    .putExtra(PictureActivity.EXTRA_UID, u.uid)
                    .putExtra(PictureActivity.EXTRA_INDEX, userIndex));
        });
        hero.addView(avWrap, PUi.wrap());

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(px(20), 0, px(8), 0);

        TextView nameTv = label(u.name, 26, text);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nameTv, new LinearLayout.LayoutParams(MATCH, WRAP));

        String picKind = pic.switchIcon() != null ? "Switch Icon" + (pic.hasFrame() ? " · Framed" : "")
                : pic.mii() != null ? "Custom Mii" + (pic.hasFrame() ? " · Framed" : "")
                : pic.firmware() != null ? "Switch Firmware Icon" + (pic.hasFrame() ? " · Framed" : "")
                : "Default Letter Icon";
        TextView sub = label((isActive ? "Playing now" : "Prism Native User") + "  ·  " + picKind, 14, quiet);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = px(6);
        info.addView(sub, slp);

        TextView tip = label("Select avatar to change icon & color", 12.5f, ink);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = px(8);
        info.addView(tip, tlp);

        hero.addView(info, PUi.weight());
        p.addView(hero, new LinearLayout.LayoutParams(MATCH, WRAP));

        // 2. 3-Column Switch Stats Strip
        long totalMs = 0;
        int playedCount = 0;
        for (GameStat g : cachedStats) {
            totalMs += g.playMs;
            if (g.playMs > 0 || g.hasSave) playedCount++;
        }
        LinearLayout statsRow = PUi.row(this);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        srlp.topMargin = px(14);
        statsRow.addView(statTile("Total Play Time", totalMs > 0 ? PlayLedger.compact(totalMs) : "0m",
                totalMs > 0 ? PlayLedger.text(totalMs) : "No play time yet"), statLp(0));
        statsRow.addView(statTile("Titles Played", String.valueOf(playedCount),
                Library.libraryCount() > 0 ? "of " + Library.libraryCount() + " in library" : "Switch Library"), statLp(px(10)));
        statsRow.addView(statTile("Save Data", totalSavesCount == 1 ? "1 title" : totalSavesCount + " titles",
                totalSaveBytes > 0 ? UserSaves.size(totalSaveBytes) + " total" : "No saves yet"), statLp(px(10)));
        p.addView(statsRow, srlp);

        // 3. Recent Play Activity section
        TextView h = label("Play Activity", 15, quiet);
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), px(22), px(4), px(8));
        p.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
        p.addView(line(false));

        if (!statsLoaded) {
            TextView loading = label("Loading play activity…", 14.5f, quiet);
            loading.setPadding(px(12), px(18), px(12), px(18));
            p.addView(loading, new LinearLayout.LayoutParams(MATCH, WRAP));
        } else if (cachedStats.isEmpty()) {
            TextView empty = label("Games you play and save data for " + u.name + " will appear here.", 14.5f, quiet);
            empty.setPadding(px(12), px(18), px(12), px(18));
            p.addView(empty, new LinearLayout.LayoutParams(MATCH, WRAP));
        } else {
            long maxMs = Math.max(1L, cachedStats.get(0).playMs);
            int limit = Math.min(6, cachedStats.size());
            for (int i = 0; i < limit; i++) {
                p.addView(playActivityRow(u, cachedStats.get(i), maxMs), new LinearLayout.LayoutParams(MATCH, WRAP));
            }
        }
        return p;
    }

    private LinearLayout.LayoutParams statLp(int startMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        lp.setMarginStart(startMargin);
        return lp;
    }

    private View statTile(String caption, String bigValue, String subText) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(px(14), px(12), px(14), px(12));
        tile.setBackground(PUi.round(fill, px(4), hairline, 1));

        TextView cap = label(caption, 12.5f, quiet);
        tile.addView(cap, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView val = label(bigValue, 22, ink);
        val.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        vlp.topMargin = px(4);
        tile.addView(val, vlp);

        TextView sub = label(subText, 12, quiet);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = px(3);
        tile.addView(sub, slp);
        return tile;
    }

    private LinearLayout buildPlayActivityPage(UsersPort.User u) {
        LinearLayout p = makePage();
        TextView h = label("All Play Activity & Saves (" + cachedStats.size() + ")", 15, quiet);
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), px(4), px(4), px(8));
        p.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
        p.addView(line(false));

        if (!statsLoaded) {
            TextView loading = label("Loading play activity…", 14.5f, quiet);
            loading.setPadding(px(12), px(18), px(12), px(18));
            p.addView(loading, new LinearLayout.LayoutParams(MATCH, WRAP));
        } else if (cachedStats.isEmpty()) {
            TextView empty = label("No play activity recorded yet. Launch any title from Switch Home to start tracking play time.", 14.5f, quiet);
            empty.setLineSpacing(0f, 1.25f);
            empty.setPadding(px(12), px(18), px(12), px(18));
            p.addView(empty, new LinearLayout.LayoutParams(MATCH, WRAP));
        } else {
            long maxMs = Math.max(1L, cachedStats.get(0).playMs);
            for (GameStat g : cachedStats) {
                p.addView(playActivityRow(u, g, maxMs), new LinearLayout.LayoutParams(MATCH, WRAP));
            }
        }
        return p;
    }

    private View playActivityRow(UsersPort.User u, GameStat g, long maxMs) {
        LinearLayout row = PUi.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), px(12), px(14), px(12));
        row.setFocusable(true);
        row.setClickable(true);
        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);

        // Square game cover icon
        int artPx = px(54);
        FrameLayout art = new FrameLayout(this);
        art.setBackgroundColor(dark ? 0xFF3A3C44 : 0xFFD8DCE2);
        final float rad = px(3);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); }
        });
        art.setClipToOutline(true);
        Bitmap icon = Library.cachedIcon(g.titleId);
        if (icon != null && !icon.isRecycled()) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(icon);
            art.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        } else {
            String letter = g.name.isEmpty() ? "?" : g.name.substring(0, 1).toUpperCase(Locale.ROOT);
            TextView fb = label(letter, 22, ink);
            fb.setGravity(Gravity.CENTER);
            art.addView(fb, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        row.addView(art, new LinearLayout.LayoutParams(artPx, artPx));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(px(16), 0, px(8), 0);

        TextView title = label(g.name, 16.5f, text);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title, new LinearLayout.LayoutParams(MATCH, WRAP));

        StringBuilder meta = new StringBuilder();
        if (g.playMs > 0) meta.append("Played for ").append(PlayLedger.text(g.playMs));
        else meta.append("Save data present");
        if (g.lastPlayed > 0) meta.append("  ·  ").append(formatDate(g.lastPlayed));
        if (g.hasSave && g.saveBytes > 0) meta.append("  ·  Save: ").append(UserSaves.size(g.saveBytes));
        TextView sub = label(meta.toString(), 13, quiet);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = px(4);
        info.addView(sub, slp);

        // Subtle Switch cyan activity proportion bar
        if (g.playMs > 0) {
            FrameLayout barTrack = new FrameLayout(this);
            barTrack.setBackground(PUi.round(trackCol, px(2), 0, 0));
            float frac = Math.max(0.05f, Math.min(1f, (float) g.playMs / (float) maxMs));
            View barFill = new View(this);
            barFill.setBackground(PUi.round(cyanBar, px(2), 0, 0));
            barTrack.addView(barFill, new FrameLayout.LayoutParams(Math.max(px(12), Math.round(px(220) * frac)), MATCH));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(px(220), Math.max(4, px(4.5f)));
            blp.topMargin = px(6);
            info.addView(barTrack, blp);
        }
        row.addView(info, PUi.weight());

        row.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(this); });
        row.setOnClickListener(v -> {
            OnyxSounds.playClick(this);
            Haptics.play(v, Haptics.Word.CLICK);
            if (g.hasSave && UserSaves.open(this, g.titleId, u.uid)) {
                finish();
            } else {
                String msg = g.name + (g.playMs > 0 ? " · " + PlayLedger.text(g.playMs) : "")
                        + (g.lastRunMs > 0 ? " (last session: " + PlayLedger.text(g.lastRunMs) + ")" : "");
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
        return row;
    }

    private LinearLayout buildUserSettingsPage(UsersPort.User u, boolean isActive, int userCount) {
        LinearLayout p = makePage();
        TextView h = label("Profile Actions", 15, quiet);
        h.setAccessibilityHeading(true);
        h.setPadding(px(4), px(4), px(4), px(8));
        p.addView(h, new LinearLayout.LayoutParams(MATCH, WRAP));
        p.addView(line(false));

        p.addView(actionRow("Change Icon & Background", "Choose a Switch Icon, Mii, Background, or Frame", () ->
                startActivity(new Intent(this, PictureActivity.class)
                        .putExtra(PictureActivity.EXTRA_UID, u.uid)
                        .putExtra(PictureActivity.EXTRA_INDEX, userIndex))));

        p.addView(actionRow("Change Nickname", "Currently: " + u.name, () -> openRenameDialog(u)));

        p.addView(actionRow("Export Profile & Saves", "Save a backup .zip of this user's profile and game saves", () ->
                dev.nxnative.android.ProfileTransfer.exportProfile(this, u.uid, u.name, this::buildUi)));

        if (!isActive && userCount > 1) {
            p.addView(actionRow("Set as Active User", "Launch games as " + u.name + " by default", () -> {
                UsersPort.setDefault(this, u.uid);
                Toast.makeText(this, "Switched active user to " + u.name, Toast.LENGTH_SHORT).show();
                buildUi();
            }));
        }
        return p;
    }

    private View actionRow(String titleText, String descText, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(px(62));
        row.setPadding(px(16), px(14), px(16), px(14));
        row.setFocusable(true);
        row.setClickable(true);
        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);
        row.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(this); });
        row.setOnClickListener(v -> {
            OnyxSounds.playClick(this);
            Haptics.play(v, Haptics.Word.CLICK);
            onClick.run();
        });
        row.addView(label(titleText, 17, text), new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView d = label(descText, 13.5f, quiet);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.topMargin = px(4);
        row.addView(d, dlp);
        return row;
    }

    private void openRenameDialog(UsersPort.User u) {
        EditText f = new EditText(this);
        f.setSingleLine(true);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        f.setText(u.name);
        f.setSelection(f.getText().length());
        f.setHint("Name");
        AlertDialog d = PUi.sheet(this, "Change Nickname", f)
                .setPositiveButton("OK", Feel.confirm((x, w) -> {
                    String n = UsersPort.clean(f.getText().toString());
                    if (n.isEmpty()) { Toast.makeText(this, "A user needs a name", Toast.LENGTH_SHORT).show(); return; }
                    UsersPort.rename(this, u.uid, n);
                    buildUi();
                }))
                .setNegativeButton("Cancel", null)
                .create();
        Feel.dialog(d);
        d.show();
    }

    private static String formatDate(long epochMs) {
        long diffDays = (System.currentTimeMillis() - epochMs) / 86_400_000L;
        if (diffDays <= 0) return "Today";
        if (diffDays == 1) return "Yesterday";
        return new SimpleDateFormat("MMM d", Locale.getDefault()).format(new Date(epochMs));
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(this);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(this, key, text, bg);
        touch.addView(badge, new LinearLayout.LayoutParams(px(21), px(21)));
        TextView hint = label(word, 17, text);
        hint.setPadding(px(8), 0, px(4), 0);
        touch.addView(hint, PUi.wrap());
        touch.setContentDescription(word);
        touch.setOnClickListener(v -> { if (action != null) action.run(); });
        touch.setFocusable(false);
        touch.setFocusableInTouchMode(false);
        return touch;
    }

    private static void attachKeyListener(View v, View.OnKeyListener l) {
        if (v.isFocusable()) v.setOnKeyListener(l);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) attachKeyListener(g.getChildAt(i), l);
        }
    }

    private static View findFirstFocusable(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable() && v.isEnabled()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findFirstFocusable(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Exact Switch System Settings breathing cyan cursor surface. */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, category, framed, hollow;
        boolean focused, selected;
        float pulsePhase, fadeAlpha;
        ValueAnimator pulseAnim, fadeAnim;

        RowSurface(boolean divide, boolean category, boolean framed) {
            this(divide, category, framed, false);
        }

        RowSurface(boolean divide, boolean category, boolean framed, boolean hollow) {
            this.divide = divide; this.category = category; this.framed = framed; this.hollow = hollow;
        }

        void startPulse() {
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            fadeAlpha = 1f;
            if (pulseAnim != null && pulseAnim.isRunning()) return;
            pulseAnim = ValueAnimator.ofFloat((float) (Math.PI * 0.67), (float) (Math.PI * 2.67));
            pulseAnim.setDuration(1000);
            pulseAnim.setInterpolator(new LinearInterpolator());
            pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnim.addUpdateListener(an -> {
                pulsePhase = 0.5f - 0.5f * (float) Math.cos((float) an.getAnimatedValue());
                invalidateSelf();
            });
            pulseAnim.start();
        }

        void startFadeOut() {
            if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            fadeAlpha = 0f;
            pulsePhase = 0f;
            invalidateSelf();
        }

        void stopPulse() {
            if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            pulsePhase = 0f; fadeAlpha = 0f;
        }

        private int blendColor(int c0, int c1, float t) {
            int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
            int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
            int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
            return Color.rgb(r, g, b);
        }

        @Override public boolean isStateful() { return true; }
        @Override public boolean hasFocusStateSpecified() { return true; }

        @Override protected boolean onStateChange(int[] states) {
            boolean f = false, s = false, pressed = false;
            for (int state : states) {
                f |= state == android.R.attr.state_focused;
                s |= state == android.R.attr.state_selected;
                pressed |= state == android.R.attr.state_pressed;
            }
            f |= pressed;
            if (focused == f && selected == s) return false;
            focused = f; selected = s;
            if (focused) startPulse();
            else startFadeOut();
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            if (framed) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(hairline);
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                paint.setColor(fill);
                c.drawRect(r.left + 1, r.top + 1, r.right - 1, r.bottom - 1, paint);
            }
            if (divide) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(hairline);
                c.drawRect(r.left, r.bottom - 1, r.right, r.bottom, paint);
            }
            if (focused || fadeAlpha > 0.01f) {
                float a = focused ? 1f : fadeAlpha;
                int a255 = Math.max(0, Math.min(255, Math.round(a * 255f)));
                int col = blendColor(frame, frameBright, pulsePhase);
                int stroke = Math.max(2, px(2.9f));
                if (hollow) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(stroke);
                    paint.setColor((a255 << 24) | (col & 0x00FFFFFF));
                    float half = stroke * 0.5f;
                    c.drawRect(r.left + half, r.top + half, r.right - half, r.bottom - half, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor((a255 << 24) | (col & 0x00FFFFFF));
                    c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                    paint.setColor((a255 << 24) | (fill & 0x00FFFFFF));
                    c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
                }
            }
            if (category && selected) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(bar);
                int left = r.left + px(9), inset = Math.min(px(9), r.height() / 4);
                c.drawRect(left, r.top + inset, left + Math.max(2, px(3.2f)), r.bottom - inset, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

package dev.onyx.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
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
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import dev.nxnative.android.R;
import dev.peanuts.build.BuildHistory;
import dev.peanuts.build.BuildPipeline;
import dev.peanuts.build.BuildTime;
import dev.peanuts.ui.BuildLogUi;
import dev.peanuts.ui.BuildSteps;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.PUi;

/**
 * 1:1 Nintendo Switch Horizon OS "Building Software" screen, matching {@code QlaunchSettings}:
 * - Exact Switch Basic White (#EBEBEB) / Basic Black (#2D2D2D) / OLED palette, Switch Blue (#3150F0) /
 *   Aqua-Cyan (#56E2D8) active indicators, 1 px header/footer rules, and Switch typography
 * - Split-pane System Settings layout: left category sidebar (Building Now / Build Queue / Stopped /
 *   Display & Power) with Switch Blue left bar and right detail pane hosting live restyled build cards
 * - Square breathing cyan Switch cursor ({@link RowSurface}, #13B9CC <-> #5AFEDC) on every focusable
 *   control, flat Switch aqua-cyan progress bar, and zero leftover Peanuts/Material styling
 * - Stationary bottom Switch footer with pure 130 ms / 95 ms cross-fade enter/exit transitions.
 */
public final class QlaunchBuilding {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** Preserves the active sidebar tab across live refreshes (e.g. dismissing a Build History item stays in Build History). */
    private static String lastSectionKey;

    private final Activity a;
    private final boolean dark;
    private final Typeface font;
    private final int bg, sideBg, text, quiet, ink, bar, frame, frameBright, fill, rule, hairline, danger, readyCol, trackCol, progCol;
    private final float scale;
    private final List<RowSurface> surfaces = new ArrayList<>();

    private QlaunchBuilding(Activity a) {
        this.a = a;
        this.dark = OnyxTheme.dark(a);
        this.font = OnyxTheme.switchFont(a);
        this.bg = OnyxTheme.bg(a);
        this.sideBg = OnyxTheme.style(a) == OnyxTheme.Style.OLED ? bg : dark ? 0xFF323232 : 0xFFF2F2F2;
        this.text = dark ? 0xFFF7F7F7 : 0xFF232323;
        this.quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        this.ink = dark ? 0xFF56E2D8 : 0xFF3150F0;
        this.bar = ink;
        this.frame = SwitchMotion.SWITCH_CYAN_BASE;
        this.frameBright = SwitchMotion.SWITCH_CYAN_BRIGHT;
        this.fill = dark ? 0xFF3E3E3E : 0xFFFFFFFF;
        this.rule = dark ? 0xFFAEAEAE : 0xFF5E5E5E;
        this.hairline = dark ? 0xFF535353 : 0xFFD0D0D0;
        this.danger = dark ? 0xFFFF6B6B : 0xFFD93025;
        this.readyCol = dark ? 0xFF56E2D8 : 0xFF1A8F5C;
        this.trackCol = dark ? 0xFF47494F : 0xFFD4D6DC;
        this.progCol = dark ? 0xFF56E2D8 : 0xFF00B8D4;

        Rect full = QlaunchHome.fullDisplayBounds(a);
        float d = Math.max(1f, a.getResources().getDisplayMetrics().density);
        float wDp = full.width() / d;
        float hDp = full.height() / d;
        this.scale = Math.max(0.78f, Math.min(1.25f, Math.min(wDp / 960f, hDp / 540f)));
    }

    public static View build(Activity a, List<View> cards, Runnable onScreensOff, Runnable onBack) {
        return new QlaunchBuilding(a).buildView(cards, null, null, null, onScreensOff, onBack);
    }

    public static View build(Activity a, List<View> cards, Map<String, Bitmap> icons,
                             Consumer<String> onRetry, Consumer<String> onRefresh,
                             Runnable onScreensOff, Runnable onBack) {
        return new QlaunchBuilding(a).buildView(cards, icons, onRetry, onRefresh, onScreensOff, onBack);
    }

    private int px(float units) { return PUi.dp(a, units * scale); }

    private static int optionsStart(int width) { return Math.round(width * 0.367f); }
    private static int optionsEnd(int width) { return Math.round(width * 0.929f); }

    private void ownFocus(View v) {
        v.setTag(QlaunchHome.OWN_FOCUS_TAG);
        v.setDefaultFocusHighlightEnabled(false);
    }

    private TextView label(CharSequence name, float size, int color) {
        TextView t = new TextView(a);
        t.setText(name);
        face(t, size, color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void face(TextView t, float size, int color) {
        t.setTypeface(font);
        t.setTextSize(size * scale);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
    }

    private View line(boolean strong) {
        View v = new View(a);
        v.setBackgroundColor(strong ? rule : hairline);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    private View groupHeading(String name) {
        TextView t = label(name, 15, quiet);
        t.setAccessibilityHeading(true);
        t.setPadding(px(4), px(4), px(4), px(8));
        return t;
    }

    private TextView categoryEntry(String title) {
        TextView t = label(title, 18, text);
        t.setMinHeight(px(53));
        t.setMaxLines(2);
        t.setPadding(px(19), px(4), px(6), px(4));
        t.setFocusable(true);
        t.setClickable(true);
        ownFocus(t);
        RowSurface surf = new RowSurface(false, true, false);
        surfaces.add(surf);
        t.setBackground(surf);
        return t;
    }

    private void selectCategory(TextView entry, boolean selected) {
        entry.setSelected(selected);
        entry.setFocusedByDefault(selected);
        entry.setTextColor(selected ? ink : text);
    }

    private TextView headerAction(String word, String desc, Runnable click) {
        TextView t = label(word, 15, text);
        t.setContentDescription(desc);
        t.setPadding(px(11), 0, px(11), 0);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        ownFocus(t);
        RowSurface surf = new RowSurface(false, false, false);
        surfaces.add(surf);
        t.setBackground(surf);
        t.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(a); });
        t.setOnClickListener(v -> {
            OnyxSounds.playClick(a);
            Haptics.play(v, Haptics.Word.CLICK);
            click.run();
        });
        return t;
    }

    private View prompt(String key, String word, Runnable action) {
        LinearLayout touch = PUi.row(a);
        touch.setPadding(px(13), 0, 0, 0);
        touch.setMinimumHeight(px(48));
        QlaunchHome.SwitchButtonGlyphView badge = new QlaunchHome.SwitchButtonGlyphView(a, key, text, bg);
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

    private static final class Section {
        final String key, label;
        final LinearLayout page;
        final boolean dividerBefore;
        Section(String key, String label, LinearLayout page, boolean dividerBefore) {
            this.key = key;
            this.label = label;
            this.page = page;
            this.dividerBefore = dividerBefore;
        }
    }

    private View buildView(List<View> cards, Map<String, Bitmap> icons,
                           Consumer<String> onRetry, Consumer<String> onRefresh,
                           Runnable onScreensOff, Runnable onBack) {
        OnyxTheme.applyWindow(a);

        // Classify incoming live cards into Switch sidebar sections without altering any live view references.
        List<View> activeCards = new ArrayList<>();
        List<View> queueCards = new ArrayList<>();
        List<View> stoppedCards = new ArrayList<>();
        if (cards != null) {
            for (View card : cards) {
                if (card.getParent() instanceof ViewGroup) ((ViewGroup) card.getParent()).removeView(card);
                String kind = classifyCard(card);
                if ("queue".equals(kind)) queueCards.add(card);
                else if ("stopped".equals(kind)) stoppedCards.add(card);
                else activeCards.add(card);
            }
        }

        List<Section> sections = new ArrayList<>();
        if (!activeCards.isEmpty()) {
            LinearLayout p = makePage();
            p.addView(groupHeading(activeCards.size() == 1 ? "Active Build" : "Active Builds"));
            p.addView(line(false));
            for (int i = 0; i < activeCards.size(); i++) {
                View card = activeCards.get(i);
                restyleCard(card);
                p.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
                if (i < activeCards.size() - 1) p.addView(line(false));
            }
            sections.add(new Section("active", "Building Now", p, false));
        }
        if (!queueCards.isEmpty()) {
            LinearLayout p = makePage();
            p.addView(groupHeading("Queued Software"));
            p.addView(line(false));
            for (int i = 0; i < queueCards.size(); i++) {
                View card = queueCards.get(i);
                restyleCard(card);
                p.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
                if (i < queueCards.size() - 1) p.addView(line(false));
            }
            sections.add(new Section("queue", "Build Queue", p, false));
        }
        if (!stoppedCards.isEmpty()) {
            LinearLayout p = makePage();
            p.addView(groupHeading("Stopped Builds"));
            p.addView(line(false));
            for (int i = 0; i < stoppedCards.size(); i++) {
                View card = stoppedCards.get(i);
                restyleCard(card);
                p.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
                if (i < stoppedCards.size() - 1) p.addView(line(false));
            }
            sections.add(new Section("stopped", "Stopped (" + stoppedCards.size() + ")", p, false));
        }

        // 1:1 Switch-themed Build History section (always available right inside Building Software!)
        BuildHistory hist = BuildPipeline.history(a);
        List<BuildHistory.Record> records = hist == null ? new ArrayList<>() : hist.list();
        LinearLayout historyPage = buildHistoryPage(records, icons, onRetry, onRefresh);
        String histLabel = records.isEmpty() ? "Build History" : "Build History (" + records.size() + ")";
        sections.add(new Section("history", histLabel, historyPage, !sections.isEmpty()));

        // Display & Power utility section (exact QlaunchSettings row style, keeps "Screens Off" clean & out of the way)
        LinearLayout displayPage = makePage();
        displayPage.addView(groupHeading("Display & Background Builds"));
        displayPage.addView(line(false));
        if (onScreensOff != null) {
            displayPage.addView(settingsActionRow(
                    "Turn Screens Off",
                    "Dims the screen to save battery and reduce heat while builds continue in the background. Tap the screen or press any button to wake.",
                    () -> {
                        OnyxSounds.playClick(a);
                        onScreensOff.run();
                    }));
        }
        displayPage.addView(settingsInfoRow(
                "Automatic Completion",
                "When a build finishes, the software moves to the Switch HOME Menu automatically and is ready to play."));
        sections.add(new Section("display", "Display & Power", displayPage, true));

        FrameLayout host = new FrameLayout(a);
        host.setBackgroundColor(bg);
        host.setClipChildren(false);
        host.setClipToPadding(false);

        // Right scrolling detail pane (exact QlaunchSettings options pane)
        ScrollView options = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;   // SwitchScrollFocus owns buttery spring tracking with zero 1-frame snap jumps
            }
        };
        options.setBackgroundColor(bg);
        options.setClipToPadding(true);
        options.setFocusable(false);
        SwitchScrollFocus.attach(options, px(48));
        options.setVerticalScrollBarEnabled(false);
        options.setOverScrollMode(View.OVER_SCROLL_NEVER);
        FrameLayout optionsContainer = new FrameLayout(a);
        options.addView(optionsContainer, new FrameLayout.LayoutParams(MATCH, WRAP));

        // Left category sidebar (exact QlaunchSettings side pane)
        ScrollView side = new ScrollView(a) {
            @Override public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                return false;
            }
        };
        side.setBackgroundColor(sideBg);
        side.setClipToPadding(true);
        side.setFocusable(false);
        SwitchScrollFocus.attach(side, px(44));
        side.setVerticalScrollBarEnabled(false);
        side.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout sideCol = new LinearLayout(a);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setPadding(0, px(27), 0, px(18));
        side.addView(sideCol, new FrameLayout.LayoutParams(MATCH, WRAP));

        View sideDivider = new View(a);
        sideDivider.setBackgroundColor(dark ? 0xFF424242 : 0xFFDCDCDC);

        // Top Switch header bar (matches QlaunchSettings px(65) + 1 px strong rule)
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(bg);
        LinearLayout titleRow = PUi.row(a);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(px(27), 0, px(18), 0);

        QlaunchHome.CloudDownloadGlyph dlIcon = new QlaunchHome.CloudDownloadGlyph(a, text);
        titleRow.addView(dlIcon, new LinearLayout.LayoutParams(px(32), px(26)));

        TextView title = label("Building Software", 24, text);
        title.setAccessibilityHeading(true);
        title.setPadding(px(12), 0, px(8), 0);
        titleRow.addView(title, PUi.weight());

        final TextView screensOffHeaderBtn = onScreensOff != null
                ? headerAction("Screens Off", "Turn screens off while building", onScreensOff)
                : null;
        if (screensOffHeaderBtn != null) {
            titleRow.addView(screensOffHeaderBtn, new LinearLayout.LayoutParams(WRAP, px(42)));
        }
        top.addView(titleRow, new LinearLayout.LayoutParams(MATCH, px(65)));
        top.addView(line(true));

        // Exit animation (fades header/sidebar/options while bottom Switch footer stays stationary!)
        final boolean[] exiting = {false};
        Runnable exitAnimated = () -> {
            if (exiting[0]) return;
            exiting[0] = true;
            lastSectionKey = null;
            stopAnimations();
            View[] parts = { top, side, sideDivider, options };
            for (View p : parts) {
                p.animate().cancel();
                if (p == options) {
                    p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE)
                            .withEndAction(() -> {
                                QlaunchHome.requestEntranceFade("building");
                                if (onBack != null) onBack.run();
                            }).start();
                } else {
                    p.animate().alpha(0f).setDuration(185).setInterpolator(SwitchMotion.SWITCH_EASE).start();
                }
            }
        };
        Runnable backWithSound = () -> {
            OnyxSounds.playBack(a);
            exitAnimated.run();
        };

        // Wire sidebar categories <-> right pane pages (restore active tab across refreshes)
        final List<TextView> entries = new ArrayList<>();
        int initialIdx = 0;
        if (lastSectionKey != null) {
            for (int i = 0; i < sections.size(); i++) {
                if (lastSectionKey.equals(sections.get(i).key)) { initialIdx = i; break; }
            }
        }
        final int[] activeIdx = {initialIdx};

        Runnable[] showSection = new Runnable[1];
        java.util.function.IntConsumer selectIdx = idx -> {
            if (idx < 0 || idx >= sections.size()) return;
            activeIdx[0] = idx;
            lastSectionKey = sections.get(idx).key;
            for (int i = 0; i < entries.size(); i++) {
                selectCategory(entries.get(i), i == idx);
            }
            optionsContainer.removeAllViews();
            LinearLayout page = sections.get(idx).page;
            if (page.getParent() instanceof ViewGroup) ((ViewGroup) page.getParent()).removeView(page);
            optionsContainer.addView(page, new FrameLayout.LayoutParams(MATCH, WRAP));
            options.scrollTo(0, 0);
        };
        showSection[0] = () -> selectIdx.accept(activeIdx[0]);

        Runnable focusRightPrimary = () -> {
            LinearLayout page = sections.get(activeIdx[0]).page;
            View target = findPrimaryAction(page);
            if (target != null) target.requestFocus();
        };

        if (screensOffHeaderBtn != null) {
            screensOffHeaderBtn.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    // Go straight down into the active tab's content (never sideways into the left sidebar)
                    View target = findPrimaryAction(sections.get(activeIdx[0]).page);
                    if (target != null) {
                        OnyxSounds.playNav(a);
                        target.requestFocus();
                    } else if (!entries.isEmpty()) {
                        OnyxSounds.playNav(a);
                        entries.get(activeIdx[0]).requestFocus();
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (!entries.isEmpty()) {
                        OnyxSounds.playNav(a);
                        entries.get(activeIdx[0]).requestFocus();
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return true;
                }
                return false;
            });
        }

        for (int i = 0; i < sections.size(); i++) {
            final int idx = i;
            Section s = sections.get(i);
            if (s.dividerBefore) {
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, 1);
                dlp.topMargin = px(8);
                dlp.bottomMargin = px(8);
                sideCol.addView(line(false), dlp);
            }
            TextView entry = categoryEntry(s.label);
            entries.add(entry);
            sideCol.addView(entry, new LinearLayout.LayoutParams(MATCH, WRAP));
            entry.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    OnyxSounds.playNav(a);
                    if (activeIdx[0] != idx) selectIdx.accept(idx);
                }
            });
            entry.setOnClickListener(v -> {
                OnyxSounds.playClick(a);
                Haptics.play(v, Haptics.Word.CLICK);
                if (activeIdx[0] != idx) selectIdx.accept(idx);
                if (!v.isInTouchMode()) focusRightPrimary.run();
            });
            entry.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    View target = findPrimaryAction(sections.get(activeIdx[0]).page);
                    if (target != null) {
                        OnyxSounds.playNav(a);
                        target.requestFocus();
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP) {
                    if (idx > 0) {
                        entries.get(idx - 1).requestFocus();
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (idx < sections.size() - 1) {
                        entries.get(idx + 1).requestFocus();
                    }
                    return true;
                }
                return false;
            });
        }

        // Strict directional focus inside the right pane: Up/Down/Right stay locked inside the active tab
        // (never leaking sideways into the left sidebar); Left at the left edge jumps cleanly to the active sidebar category.
        View.OnKeyListener rightPaneNav = (v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                View nextUp = android.view.FocusFinder.getInstance().findNextFocus(optionsContainer, v, View.FOCUS_UP);
                if (nextUp != null && nextUp != v) {
                    nextUp.requestFocus();
                } else if (screensOffHeaderBtn != null) {
                    OnyxSounds.playNav(a);
                    screensOffHeaderBtn.requestFocus();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                View nextDown = android.view.FocusFinder.getInstance().findNextFocus(optionsContainer, v, View.FOCUS_DOWN);
                if (nextDown != null && nextDown != v) {
                    nextDown.requestFocus();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View nextRight = android.view.FocusFinder.getInstance().findNextFocus(optionsContainer, v, View.FOCUS_RIGHT);
                if (nextRight != null && nextRight != v) {
                    nextRight.requestFocus();
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                View nextLeft = android.view.FocusFinder.getInstance().findNextFocus(optionsContainer, v, View.FOCUS_LEFT);
                if (nextLeft != null && nextLeft != v) {
                    nextLeft.requestFocus();
                    return true;
                }
                if (!entries.isEmpty()) {
                    OnyxSounds.playNav(a);
                    entries.get(activeIdx[0]).requestFocus();
                }
                return true;
            }
            return false;
        };
        for (Section s : sections) {
            attachLeftToSidebar(s.page, rightPaneNav);
        }

        // Bottom Switch footer (exact QlaunchSettings px(53) + 1 px strong rule)
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(bg);
        footer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        footer.addView(line(true));
        LinearLayout hints = PUi.row(a);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(px(27), 0, px(22), 0);
        ImageView pad = new ImageView(a);
        pad.setImageResource(dark ? R.drawable.ic_sw_procon_dark : R.drawable.ic_sw_procon_light);
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hints.addView(pad, new LinearLayout.LayoutParams(px(34), px(34)));
        hints.addView(PUi.spacer(a));
        hints.addView(prompt("B", "Back", backWithSound));
        hints.addView(prompt("A", "OK", () -> {
            View f = host.findFocus();
            if (f != null && f.isClickable() && f.isEnabled()) f.performClick();
        }));
        footer.addView(hints, new LinearLayout.LayoutParams(MATCH, px(53)));

        // Assemble FrameLayout layers identically to QlaunchSettings.mount()
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(0, MATCH, Gravity.TOP | Gravity.LEFT);
        FrameLayout.LayoutParams divLp = new FrameLayout.LayoutParams(1, MATCH, Gravity.TOP | Gravity.LEFT);
        host.addView(options, new FrameLayout.LayoutParams(MATCH, MATCH));
        host.addView(side, leftLp);
        host.addView(sideDivider, divLp);
        host.addView(top, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        host.addView(footer, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));

        options.setOnApplyWindowInsetsListener((v, in) -> {
            Insets safe = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int width = Math.max(1, QlaunchHome.fullDisplayBounds(a).width() - safe.left - safe.right);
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
        host.requestApplyInsets();

        // Mount initial category
        showSection[0].run();

        // Lifecycle wiring: register smooth B Back & clean up animations on detach
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                QlaunchHome.setActiveOptionsAction(null);
                QlaunchHome.setActiveShoulderActions(null, null);
                QlaunchHome.setActiveBackAction(exitAnimated);
                dev.peanuts.ui.BottomScreen.hoverContext(a, "Building Software",
                        "Monitor active shader builds, queued titles, and build history.", "building");
                // Focus primary action ("Stop" / "Pause" / "Resume" / "Retry") first so Down never jumps to Screens Off
                View first = findPrimaryAction(sections.get(activeIdx[0]).page);
                if (first == null && !entries.isEmpty()) first = entries.get(activeIdx[0]);
                if (first != null) {
                    final View target = first;
                    target.post(() -> {
                        if (host.isAttachedToWindow() && host.findFocus() == null) SwitchFocus.focusNow(target);
                    });
                }
            }
            @Override public void onViewDetachedFromWindow(View v) {
                QlaunchHome.setActiveBackAction(null);
                stopAnimations();
                for (View p : new View[] { top, side, sideDivider, options }) p.animate().cancel();
            }
        });

        // 1:1 Switch Horizon OS pure alpha entrance fade (stationary bottom footer)
        for (View p : new View[] { top, side, sideDivider, options }) {
            p.setAlpha(0f);
            p.animate().alpha(1f).setStartDelay(35).setDuration(225).setInterpolator(SwitchMotion.SWITCH_EASE).start();
        }
        return host;
    }

    private LinearLayout makePage() {
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(0, px(24), 0, px(24));
        return p;
    }

    /** Builds the 1:1 Nintendo Switch-themed Build History pane right inside Building Software. */
    private LinearLayout buildHistoryPage(List<BuildHistory.Record> records, Map<String, Bitmap> icons,
                                          Consumer<String> onRetry, Consumer<String> onRefresh) {
        LinearLayout p = makePage();
        if (records == null || records.isEmpty()) {
            p.addView(groupHeading("Build History"));
            p.addView(line(false));
            p.addView(settingsInfoRow(
                    "No builds recorded yet",
                    "Completed and stopped software builds on this device will appear here with their duration, status, and shareable logs."));
            return p;
        }

        // Top overview bar with total count + Clear History action
        LinearLayout topBar = PUi.row(a);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(px(4), px(2), px(4), px(10));
        int totalReady = 0;
        for (BuildHistory.Record r : records) if (r.ready() || r.companionOnly()) totalReady++;
        TextView overview = label("Recent Builds  ·  " + totalReady + " of " + records.size() + " ready", 15, quiet);
        overview.setAccessibilityHeading(true);
        topBar.addView(overview, PUi.weight());

        TextView clearBtn = switchBtn("Clear All", false, () -> {
            for (BuildHistory.Record r : records) {
                BuildPipeline.dismiss(a, r);
                if (r.stopped()) BuildPipeline.clearStoppedFor(a, r.titleId);
            }
            if (onRefresh != null) onRefresh.accept(null);
        });
        topBar.addView(clearBtn, PUi.wrap());
        p.addView(topBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        String curDay = null;
        for (int k = 0; k < records.size(); k++) {
            final BuildHistory.Record r = records.get(k);
            String day = dayWords(r.ended);
            if (!day.equals(curDay)) {
                curDay = day;
                int dayReady = 0, dayTotal = 0;
                for (BuildHistory.Record x : records) {
                    if (dayWords(x.ended).equals(day)) {
                        dayTotal++;
                        if (x.ready() || x.companionOnly()) dayReady++;
                    }
                }
                LinearLayout dayRow = PUi.row(a);
                dayRow.setGravity(Gravity.CENTER_VERTICAL);
                dayRow.setPadding(px(4), k == 0 ? px(4) : px(18), px(4), px(8));
                TextView dayTv = label(day, 14.5f, text);
                dayTv.setTypeface(font, Typeface.BOLD);
                dayRow.addView(dayTv, PUi.weight());
                String sumStr = dayTotal == 1
                        ? (dayReady == 1 ? "1 ready" : "1 stopped")
                        : (dayReady + " of " + dayTotal + " ready");
                TextView sumTv = label(sumStr, 13f, quiet);
                dayRow.addView(sumTv, PUi.wrap());
                p.addView(dayRow, new LinearLayout.LayoutParams(MATCH, WRAP));
                p.addView(line(false));
            }
            p.addView(historyItemView(r, icons, onRetry, onRefresh), new LinearLayout.LayoutParams(MATCH, WRAP));
            p.addView(line(false));
        }
        return p;
    }

    private View historyItemView(BuildHistory.Record r, Map<String, Bitmap> icons,
                                 Consumer<String> onRetry, Consumer<String> onRefresh) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(px(8), px(14), px(8), px(14));

        // Main row: 56 dp framed square cover art + Title & Status Pill/Time + Right-aligned actions (for clean Ready items)
        LinearLayout topRow = PUi.row(a);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        int artSz = px(56);
        FrameLayout artBox = new FrameLayout(a);
        artBox.setBackground(PUi.round(dark ? 0xFF3E424C : 0xFFCBD2DC, PUi.dp(a, 4), hairline, 1));
        final float artRad = PUi.dp(a, 4);
        artBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), artRad);
            }
        });
        artBox.setClipToOutline(true);

        Bitmap bmp = icons != null && r.titleId != null ? icons.get(r.titleId) : null;
        if (bmp == null && icons != null && r.titleId != null) {
            bmp = icons.get(r.titleId.toUpperCase(Locale.ROOT));
        }
        if (bmp == null && r.titleId != null) {
            bmp = QlaunchSupported.loadCatalogArtSync(a, r.titleId);
        }
        if (bmp != null) {
            ImageView iv = new ImageView(a);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artBox.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        } else {
            String nm = r.name();
            TextView letter = label(nm.isEmpty() ? "?" : nm.substring(0, 1).toUpperCase(Locale.ROOT), 20, Color.WHITE);
            letter.setGravity(Gravity.CENTER);
            artBox.addView(letter, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(artSz, artSz);
        alp.setMarginEnd(px(14));
        topRow.addView(artBox, alp);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);

        TextView nameTv = label(r.mods ? r.name() + " (Mods)" : r.name(), 17.5f, text);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nameTv, new LinearLayout.LayoutParams(MATCH, WRAP));

        // Meta row: Colored Switch Status Pill + duration + time
        LinearLayout metaRow = PUi.row(a);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        mlp.topMargin = px(5);

        boolean isReady = r.ready() || r.companionOnly();
        int pillFg = isReady ? readyCol : danger;
        int pillBg = isReady
                ? (dark ? 0x2956E2D8 : 0x1F1A8F5C)
                : (dark ? 0x2BFF6B6B : 0x1FD93025);
        TextView badge = label(isReady ? "READY" : "STOPPED", 11.5f, pillFg);
        badge.setTypeface(font, Typeface.BOLD);
        badge.setPadding(px(8), px(2.5f), px(8), px(2.5f));
        badge.setBackground(PUi.round(pillBg, PUi.dp(a, 3), 0, 0));
        LinearLayout.LayoutParams blp = PUi.wrap();
        blp.setMarginEnd(px(10));
        metaRow.addView(badge, blp);

        long took = r.ended - r.started;
        StringBuilder meta = new StringBuilder();
        if (r.ended > 0) {
            meta.append(android.text.format.DateFormat.getTimeFormat(a).format(new Date(r.ended)));
        }
        if (isReady && took > 0 && r.started > 0) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append(BuildTime.about(took).replace("About ", ""));
        } else if (r.companionOnly()) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append("without companion");
        } else if (!isReady) {
            String shortC = BuildSteps.shortCause(r.code);
            if (shortC != null && !shortC.isEmpty()) {
                if (meta.length() > 0) meta.append("  ·  ");
                meta.append(shortC);
            }
        }
        if (meta.length() > 0) {
            TextView metaTv = label(meta.toString(), 13f, quiet);
            metaTv.setSingleLine(true);
            metaTv.setEllipsize(TextUtils.TruncateAt.END);
            metaRow.addView(metaTv, PUi.weight());
        }
        info.addView(metaRow, mlp);
        topRow.addView(info, PUi.weight());

        // For clean Ready items, place compact actions right-aligned on the same row
        boolean isStopped = r.stopped() && !r.companionOnly();
        if (!isStopped) {
            LinearLayout rightActs = PUi.row(a);
            rightActs.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = PUi.wrap();
            rlp.setMarginStart(px(12));
            rightActs.addView(switchBtn("Log", false, () -> BuildLogUi.shareLog(a, r.titleId, r.name(), null, null)), PUi.wrap());
            View dis = switchBtn("Dismiss", false, () -> {
                BuildPipeline.dismiss(a, r);
                if (onRefresh != null) onRefresh.accept(r.titleId);
            });
            LinearLayout.LayoutParams dlp = PUi.wrap();
            dlp.setMarginStart(px(8));
            rightActs.addView(dis, dlp);
            topRow.addView(rightActs, rlp);
        }

        wrap.addView(topRow, new LinearLayout.LayoutParams(MATCH, WRAP));

        // For Stopped items: compact left-accented cause note + clear action bar below
        if (isStopped) {
            String cause = BuildSteps.cause(r.code, r.message);
            if (cause != null && !cause.isEmpty()) {
                LinearLayout causeBox = PUi.row(a);
                causeBox.setBackground(PUi.round(dark ? 0x1AFF6B6B : 0x12D93025, PUi.dp(a, 3), 0, 0));
                causeBox.setPadding(px(10), px(8), px(12), px(8));
                View barV = new View(a);
                barV.setBackgroundColor(danger);
                LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(Math.max(3, px(3)), MATCH);
                vlp.setMarginEnd(px(10));
                causeBox.addView(barV, vlp);

                TextView causeTv = label(cause, 13f, dark ? 0xFFE5D4D4 : 0xFF4A2525);
                causeTv.setLineSpacing(0f, 1.22f);
                causeTv.setMaxLines(3);
                causeTv.setEllipsize(TextUtils.TruncateAt.END);
                causeBox.addView(causeTv, PUi.weight());

                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
                clp.topMargin = px(10);
                clp.setMarginStart(artSz + px(14));
                wrap.addView(causeBox, clp);
            }

            LinearLayout actions = PUi.row(a);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            actLp.topMargin = px(10);
            actLp.setMarginStart(artSz + px(14));

            if (onRetry != null) {
                actions.addView(switchBtn("Retry", true, () -> onRetry.accept(r.titleId)), PUi.wrap());
            }
            View shareBtn = switchBtn("Share Log", false, () -> BuildLogUi.shareLog(a, r.titleId, r.name(), null, null));
            LinearLayout.LayoutParams shLp = PUi.wrap();
            if (actions.getChildCount() > 0) shLp.setMarginStart(px(8));
            actions.addView(shareBtn, shLp);

            View dismissBtn = switchBtn("Dismiss", false, () -> {
                BuildPipeline.dismiss(a, r);
                BuildPipeline.clearStoppedFor(a, r.titleId);
                if (onRefresh != null) onRefresh.accept(r.titleId);
            });
            LinearLayout.LayoutParams disLp = PUi.wrap();
            disLp.setMarginStart(px(8));
            actions.addView(dismissBtn, disLp);

            wrap.addView(actions, actLp);
        }
        return wrap;
    }

    private TextView switchBtn(String labelText, boolean accent, Runnable onClick) {
        TextView b = label(labelText, 14.5f, accent ? ink : text);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(42));
        b.setPadding(px(16), px(6), px(16), px(6));
        b.setFocusable(true);
        b.setClickable(true);
        ownFocus(b);
        RowSurface surf = new RowSurface(false, false, true);
        surfaces.add(surf);
        b.setBackground(surf);
        b.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(a); });
        b.setOnClickListener(v -> {
            OnyxSounds.playClick(a);
            Haptics.play(v, Haptics.Word.CLICK);
            if (onClick != null) onClick.run();
        });
        return b;
    }

    private String dayWords(long t) {
        if (t <= 0) return "Earlier";
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(t);
        int days = (int) Math.round((startOfDay(now) - startOfDay(then)) / 86_400_000.0);
        if (days <= 0) return "Today";
        if (days == 1) return "Yesterday";
        if (days < 7) {
            String wd = then.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.getDefault());
            return wd != null ? wd : "Earlier";
        }
        return android.text.format.DateFormat.getMediumDateFormat(a).format(new Date(t));
    }

    private static long startOfDay(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.set(Calendar.HOUR_OF_DAY, 0);
        x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0);
        x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }

    private View settingsActionRow(String titleText, String descText, Runnable onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(px(62));
        row.setPadding(px(16), px(14), px(16), px(14));
        row.setFocusable(true);
        row.setClickable(true);
        ownFocus(row);
        RowSurface surf = new RowSurface(true, false, false);
        surfaces.add(surf);
        row.setBackground(surf);
        row.setOnFocusChangeListener((v, has) -> { if (has) OnyxSounds.playNav(a); });
        row.setOnClickListener(v -> {
            Haptics.play(v, Haptics.Word.CLICK);
            onClick.run();
        });

        TextView t = label(titleText, 17, text);
        row.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView d = label(descText, 13.5f, quiet);
        d.setLineSpacing(0f, 1.22f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.topMargin = px(4);
        row.addView(d, dlp);
        return row;
    }

    private View settingsInfoRow(String titleText, String descText) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(px(16), px(16), px(16), px(16));

        TextView t = label(titleText, 15.5f, text);
        row.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView d = label(descText, 13.5f, quiet);
        d.setLineSpacing(0f, 1.22f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.topMargin = px(4);
        row.addView(d, dlp);
        return row;
    }

    /** Classifies a card coming from Library/Ondevice without breaking live references. */
    private static String classifyCard(View card) {
        String allText = collectHeadText(card).toLowerCase(Locale.ROOT);
        if (allText.contains("up next") || allText.contains("build queue is paused")) return "queue";
        if (allText.contains("build stopped")) return "stopped";
        return "active";
    }

    private static String collectHeadText(View v) {
        StringBuilder sb = new StringBuilder();
        collectHeadText(v, sb, 0);
        return sb.toString();
    }

    private static void collectHeadText(View v, StringBuilder sb, int depth) {
        if (depth > 4 || sb.length() > 160) return;
        if (v instanceof TextView && !(v instanceof Button)) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null && cs.length() > 0) sb.append(cs).append(' ');
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectHeadText(g.getChildAt(i), sb, depth + 1);
        }
    }

    /**
     * Deeply transforms a live Library/Ondevice build card into pure Switch Horizon OS chrome
     * while preserving every live TextView, ProgressBar, Button, and OnClickListener.
     */
    private void restyleCard(View card) {
        card.setBackground(null);
        card.setElevation(0f);
        card.setPadding(px(8), px(16), px(8), px(18));
        restyleTree(card, 0);
    }

    private void restyleTree(View v, int depth) {
        if (v instanceof ProgressBar) {
            restyleProgressBar((ProgressBar) v);
            return;
        }
        if (v instanceof Button) {
            restyleButton((Button) v);
            return;
        }
        // Handle PUi.Action / Ui.Action (including disabled Play button with null click listener) or clickable Details row
        if (v instanceof LinearLayout && depth > 0
                && (v.getClass().getSimpleName().contains("Action") || (v.isClickable() && v.hasOnClickListeners()))) {
            restyleActionContainer((LinearLayout) v);
            return;
        }
        // Handle clickable ImageView / ImageButton (e.g. "⋯ Manage" button)
        if (v instanceof ImageView && v.isClickable()) {
            restyleIconButton((ImageView) v);
            return;
        }
        if (v instanceof TextView) {
            restyleTextView((TextView) v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                restyleTree(g.getChildAt(i), depth + 1);
            }
        }
    }

    private void restyleProgressBar(ProgressBar pb) {
        ViewGroup.LayoutParams lp = pb.getLayoutParams();
        int h = Math.max(px(7), PUi.dp(a, 6));
        if (lp != null) {
            lp.height = h;
            pb.setLayoutParams(lp);
        }
        pb.setMinimumHeight(h);

        float rad = PUi.dp(a, 2);
        GradientDrawable track = new GradientDrawable();
        track.setColor(trackCol);
        track.setCornerRadius(rad);

        GradientDrawable fillDraw = new GradientDrawable();
        fillDraw.setColor(progCol);
        fillDraw.setCornerRadius(rad);
        ClipDrawable clip = new ClipDrawable(fillDraw, Gravity.START, ClipDrawable.HORIZONTAL);

        LayerDrawable layers = new LayerDrawable(new Drawable[] { track, clip });
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        pb.setProgressDrawable(layers);
        pb.setProgressTintList(null);
        pb.setProgressBackgroundTintList(null);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(progCol));
        // Force redraw with current progress value
        int cur = pb.getProgress();
        pb.setProgress(0);
        pb.setProgress(cur);
    }

    private void restyleButton(Button b) {
        ownFocus(b);
        b.setAllCaps(false);
        b.setTypeface(font);
        b.setTextSize(15.5f * scale);
        b.setIncludeFontPadding(false);
        b.setStateListAnimator(null);
        b.setElevation(0f);
        b.setBackgroundTintList(null);

        String txt = b.getText() == null ? "" : b.getText().toString().trim().toLowerCase(Locale.ROOT);
        boolean accentText = txt.contains("resume") || txt.contains("retry") || txt.contains("go on") || txt.contains("play");
        int baseCol = accentText ? ink : text;
        int[][] states = { { -android.R.attr.state_enabled }, {} };
        int[] cols = { quiet, baseCol };
        b.setTextColor(new android.content.res.ColorStateList(states, cols));
        b.setAlpha(b.isEnabled() ? 1f : 0.45f);

        int minH = px(48);
        b.setMinHeight(minH);
        b.setMinimumHeight(minH);
        b.setPadding(px(18), px(6), px(18), px(6));

        RowSurface surf = new RowSurface(false, false, true);
        surfaces.add(surf);
        b.setBackground(surf);

        View.OnFocusChangeListener prev = b.getOnFocusChangeListener();
        b.setOnFocusChangeListener((v, has) -> {
            if (prev != null) prev.onFocusChange(v, has);
            if (has) OnyxSounds.playNav(a);
            v.setAlpha(v.isEnabled() ? 1f : 0.45f);
        });
    }

    private void restyleActionContainer(LinearLayout box) {
        // Check if this is PUi.Details / Ui.Details header or a PUi.Action button ("Play")
        boolean isActionButton = box.getClass().getSimpleName().contains("Action");
        ownFocus(box);
        box.setStateListAnimator(null);
        box.setElevation(0f);
        box.setBackgroundTintList(null);

        if (isActionButton) {
            int minH = px(48);
            box.setMinimumHeight(minH);
            box.setPadding(px(18), px(6), px(18), px(6));
            RowSurface surf = new RowSurface(false, false, true);
            surfaces.add(surf);
            box.setBackground(surf);
            box.setAlpha(box.isEnabled() ? 1f : 0.42f);
            for (int i = 0; i < box.getChildCount(); i++) {
                View c = box.getChildAt(i);
                if (c instanceof TextView) {
                    TextView tv = (TextView) c;
                    tv.setTypeface(font);
                    tv.setTextSize(15.5f * scale);
                    tv.setTextColor(box.isEnabled() ? ink : quiet);
                    tv.setIncludeFontPadding(false);
                } else if (c instanceof ImageView) {
                    ((ImageView) c).setColorFilter(box.isEnabled() ? ink : quiet);
                }
            }
        } else {
            // Details toggle or similar clickable LinearLayout
            RowSurface surf = new RowSurface(false, false, false);
            surfaces.add(surf);
            box.setBackground(surf);
            box.setPadding(px(8), px(8), px(8), px(8));
            for (int i = 0; i < box.getChildCount(); i++) {
                restyleTree(box.getChildAt(i), 2);
            }
        }
        View.OnFocusChangeListener prev = box.getOnFocusChangeListener();
        box.setOnFocusChangeListener((v, has) -> {
            if (prev != null) prev.onFocusChange(v, has);
            if (has) OnyxSounds.playNav(a);
        });
    }

    private void restyleIconButton(ImageView iv) {
        ownFocus(iv);
        iv.setStateListAnimator(null);
        iv.setElevation(0f);
        iv.setBackgroundTintList(null);
        iv.setColorFilter(text);
        int sz = px(42);
        ViewGroup.LayoutParams lp = iv.getLayoutParams();
        if (lp != null) {
            lp.width = sz;
            lp.height = sz;
            iv.setLayoutParams(lp);
        }
        int pad = px(9);
        iv.setPadding(pad, pad, pad, pad);
        RowSurface surf = new RowSurface(false, false, true);
        surfaces.add(surf);
        iv.setBackground(surf);
        View.OnFocusChangeListener prev = iv.getOnFocusChangeListener();
        iv.setOnFocusChangeListener((v, has) -> {
            if (prev != null) prev.onFocusChange(v, has);
            if (has) OnyxSounds.playNav(a);
        });
    }

    private void restyleTextView(TextView tv) {
        ViewGroup.LayoutParams lp = tv.getLayoutParams();
        float d = Math.max(1f, a.getResources().getDisplayMetrics().density);
        // Detect square cover art tile (PUi.tile / Ui.tile: 40 dp or 52 dp square TextView)
        boolean isSquareTile = lp != null && lp.width > 0 && lp.width == lp.height && lp.width >= Math.round(34 * d) && lp.width <= Math.round(76 * d);
        if (isSquareTile) {
            tv.setTypeface(font);
            final float radius = PUi.dp(a, 2.5f);
            tv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            tv.setClipToOutline(true);
            // If it has no bitmap icon yet (plain letter tile), give it Switch surface instead of Peanuts banana tint
            if (tv.getBackground() instanceof GradientDrawable) {
                tv.setBackground(PUi.round(fill, PUi.dp(a, 2.5f), hairline, 1));
                tv.setTextColor(ink);
            }
            return;
        }

        float sp = tv.getTextSize() / a.getResources().getDisplayMetrics().scaledDensity;
        String s = tv.getText() == null ? "" : tv.getText().toString().trim();
        String low = s.toLowerCase(Locale.ROOT);
        tv.setTypeface(font);
        tv.setIncludeFontPadding(false);

        if (sp >= 16.0f) {
            // Game title or section card title ("Up next", game name)
            tv.setTextSize(18.5f * scale);
            tv.setTextColor(text);
        } else if (low.startsWith("building") || low.startsWith("build stopped") || low.equals("ready") || low.contains("paused")) {
            tv.setTextSize(14.5f * scale);
            int col = low.contains("stopped") || low.contains("failed") ? danger
                    : low.equals("ready") ? readyCol
                    : ink;
            tv.setTextColor(col);
        } else if (s.endsWith("%") || low.contains("% ")) {
            tv.setTextSize(13.5f * scale);
            tv.setTextColor(ink);
            tv.setFontFeatureSettings("tnum");
        } else if (tv.isClickable()) {
            // Clickable text (e.g. "Details" expander)
            tv.setTextSize(14.0f * scale);
            tv.setTextColor(ink);
            ownFocus(tv);
            RowSurface surf = new RowSurface(false, false, false);
            surfaces.add(surf);
            tv.setBackground(surf);
            tv.setPadding(px(8), px(6), px(8), px(6));
            View.OnFocusChangeListener prev = tv.getOnFocusChangeListener();
            tv.setOnFocusChangeListener((v, has) -> {
                if (prev != null) prev.onFocusChange(v, has);
                if (has) OnyxSounds.playNav(a);
            });
        } else if (sp >= 14.2f) {
            tv.setTextSize(15.0f * scale);
            tv.setTextColor(text);
            tv.setLineSpacing(0f, 1.24f);
        } else {
            tv.setTextSize(13.5f * scale);
            tv.setTextColor(quiet);
            tv.setLineSpacing(0f, 1.22f);
        }
    }

    private void attachLeftToSidebar(View v, View.OnKeyListener listener) {
        if (v.isFocusable()) {
            v.setOnKeyListener(listener);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) attachLeftToSidebar(g.getChildAt(i), listener);
        }
    }

    /** Finds the first enabled Button or clickable Switch row inside a page ("Stop" / "Pause" / "Resume" / "Retry"). */
    private static View findPrimaryAction(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof Button && v.isEnabled()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findPrimaryAction(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        if (v.isFocusable() && v.isClickable() && v.isEnabled()) return v;
        return null;
    }

    private void stopAnimations() {
        for (RowSurface s : surfaces) s.stopPulse();
    }

    /**
     * Exact Switch System Settings cursor surface (identical to {@code QlaunchSettings.RowSurface}):
     * - Breathing cyan square border (#13B9CC <-> #5AFEDC, 1000 ms cosine breath, 55 ms fade-out)
     * - Clean flat Switch surface fill (#FFFFFF / #3E3E3E) with optional subtle 1 px hairline rim for action buttons
     * - Switch Blue (#3150F0 / #56E2D8) left vertical selection indicator on sidebar categories.
     */
    private final class RowSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean divide, category, framedButton;
        boolean focused, selected;
        float pulsePhase;
        float fadeAlpha;
        ValueAnimator pulseAnim;
        ValueAnimator fadeAnim;

        RowSurface(boolean divide, boolean category, boolean framedButton) {
            this.divide = divide;
            this.category = category;
            this.framedButton = framedButton;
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
                float p = (float) an.getAnimatedValue();
                pulsePhase = 0.5f - 0.5f * (float) Math.cos(p);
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
            pulsePhase = 0f;
            fadeAlpha = 0f;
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
            focused = f;
            selected = s;
            if (focused) startPulse();
            else startFadeOut();
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            if (framedButton) {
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
                paint.setStyle(Paint.Style.FILL);
                paint.setColor((a255 << 24) | (col & 0x00FFFFFF));
                c.drawRect(r.left, r.top, r.right, r.bottom, paint);
                int stroke = Math.max(2, px(2.9f));
                paint.setColor((a255 << 24) | (fill & 0x00FFFFFF));
                c.drawRect(r.left + stroke, r.top + stroke, r.right - stroke, r.bottom - stroke, paint);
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

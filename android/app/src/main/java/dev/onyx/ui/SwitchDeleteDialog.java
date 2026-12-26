package dev.onyx.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;

import dev.peanuts.PeanutsPrefs;
import dev.peanuts.launch.FrontendFolder;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.Library;
import dev.peanuts.ui.PUi;

/**
 * Native Nintendo Switch Horizon OS "Delete Software" confirmation dialog with
 * hold-to-confirm authentication (Hold A + Left D-Pad together for 2.5 seconds,
 * or press-and-hold the red Delete button on touchscreen).
 *
 * Deletes the compiled pack/shaders (and Prism Native's own generated .nup /
 * direct manifest folder inside app/build storage), removes the game from Home
 * and Frontend entries, and NEVER deletes save data or original user dumps.
 */
public final class SwitchDeleteDialog {
    private static final long HOLD_MS = 2500L;
    private static final long TICK_MS = 16L;

    private SwitchDeleteDialog() {}

    public static void show(Activity a, String titleId, String gameName,
                            File gameDir, File packDir, Bitmap cover,
                            Runnable onDeleted) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;

        boolean dark = OnyxTheme.dark(a);
        Typeface font = OnyxTheme.switchFont(a);
        int bg = OnyxTheme.style(a) == OnyxTheme.Style.OLED ? 0xFF121212 : (dark ? 0xFF2D2D2D : 0xFFF2F2F2);
        int wellBg = dark ? 0xFF232323 : 0xFFE5E5E5;
        int text = dark ? 0xFFF7F7F7 : 0xFF232323;
        int quiet = dark ? 0xFFBFBFBF : 0xFF616161;
        int rule = dark ? 0xFF4D4D4D : 0xFFCCCCCC;
        int danger = dark ? 0xFFFF5A5F : 0xFFD93025;
        int dangerTrack = dark ? 0xFF452426 : 0xFFE6C8C6;

        final Handler ui = new Handler(Looper.getMainLooper());
        final boolean[] aHeld = { false };
        final boolean[] leftHeld = { false };
        final boolean[] touchHeld = { false };
        final boolean[] deleting = { false };
        final long[] holdStart = { 0L };
        final int[] lastMilestone = { 0 };

        final Dialog[] dlgRef = new Dialog[1];
        final View[] barFillRef = new View[1];
        final FrameLayout[] barTrackRef = new FrameLayout[1];
        final TextView[] statusTvRef = new TextView[1];
        final TextView[] cancelBtnRef = new TextView[1];
        final TextView[] holdBtnRef = new TextView[1];

        final Runnable[] tickRef = new Runnable[1];

        Runnable performDelete = () -> {
            if (deleting[0]) return;
            deleting[0] = true;
            ui.removeCallbacks(tickRef[0]);
            OnyxSounds.playClick(a);
            if (dlgRef[0] != null && dlgRef[0].getWindow() != null) {
                Haptics.play(dlgRef[0].getWindow().getDecorView(), Haptics.Word.HEAVY);
            }
            if (statusTvRef[0] != null) {
                statusTvRef[0].setText("Deleting software…");
                statusTvRef[0].setTextColor(danger);
            }
            if (cancelBtnRef[0] != null) cancelBtnRef[0].setEnabled(false);
            if (holdBtnRef[0] != null) {
                holdBtnRef[0].setEnabled(false);
                holdBtnRef[0].setText("Deleting…");
            }
            final Context app = a.getApplicationContext();
            new Thread(() -> {
                uninstallBuiltGame(app, titleId, gameDir, packDir);
                ui.post(() -> {
                    if (dlgRef[0] != null && dlgRef[0].isShowing()) {
                        try { dlgRef[0].dismiss(); } catch (Exception ignored) {}
                    }
                    if (!a.isFinishing() && !a.isDestroyed()) {
                        Library.refreshAfterUninstall(a);
                        Toast.makeText(a, "Deleted " + gameName, Toast.LENGTH_SHORT).show();
                        if (onDeleted != null) onDeleted.run();
                    }
                });
            }, "onyx-delete-game").start();
        };

        Runnable updateHold = () -> {
            if (deleting[0]) return;
            boolean active = touchHeld[0] || (aHeld[0] && leftHeld[0]);
            if (active) {
                if (holdStart[0] == 0L) {
                    holdStart[0] = SystemClock.uptimeMillis();
                    lastMilestone[0] = 0;
                    if (dlgRef[0] != null && dlgRef[0].getWindow() != null) {
                        Haptics.play(dlgRef[0].getWindow().getDecorView(), Haptics.Word.TICK);
                    }
                }
                ui.removeCallbacks(tickRef[0]);
                ui.post(tickRef[0]);
            } else {
                boolean wasHolding = holdStart[0] != 0L;
                holdStart[0] = 0L;
                lastMilestone[0] = 0;
                ui.removeCallbacks(tickRef[0]);
                if (barFillRef[0] != null) {
                    ViewGroup.LayoutParams lp = barFillRef[0].getLayoutParams();
                    lp.width = 0;
                    barFillRef[0].setLayoutParams(lp);
                }
                if (statusTvRef[0] != null) {
                    if (aHeld[0] && !leftHeld[0]) {
                        statusTvRef[0].setText("Now also hold Left on the D-Pad…");
                        statusTvRef[0].setTextColor(text);
                    } else if (leftHeld[0] && !aHeld[0]) {
                        statusTvRef[0].setText("Now also hold A…");
                        statusTvRef[0].setTextColor(text);
                    } else if (wasHolding) {
                        statusTvRef[0].setText("Keep holding both buttons until the bar fills");
                        statusTvRef[0].setTextColor(quiet);
                    } else {
                        statusTvRef[0].setText("Hold both buttons together for 2.5 seconds");
                        statusTvRef[0].setTextColor(quiet);
                    }
                }
            }
        };

        tickRef[0] = () -> {
            if (deleting[0] || holdStart[0] == 0L) return;
            long elapsed = SystemClock.uptimeMillis() - holdStart[0];
            float frac = Math.max(0f, Math.min(1f, elapsed / (float) HOLD_MS));
            if (barTrackRef[0] != null && barFillRef[0] != null) {
                int w = barTrackRef[0].getWidth();
                if (w > 0) {
                    ViewGroup.LayoutParams lp = barFillRef[0].getLayoutParams();
                    lp.width = Math.round(w * frac);
                    barFillRef[0].setLayoutParams(lp);
                }
            }
            int pct = Math.round(frac * 100f);
            int milestone = pct / 25;
            if (milestone > lastMilestone[0] && milestone < 4) {
                lastMilestone[0] = milestone;
                if (dlgRef[0] != null && dlgRef[0].getWindow() != null) {
                    Haptics.play(dlgRef[0].getWindow().getDecorView(), Haptics.Word.TICK);
                }
            }
            if (statusTvRef[0] != null) {
                float leftSec = Math.max(0f, (HOLD_MS - elapsed) / 1000f);
                statusTvRef[0].setText(String.format(Locale.US, "Deleting in %.1fs… (%d%%)", leftSec, pct));
                statusTvRef[0].setTextColor(danger);
            }
            if (elapsed >= HOLD_MS) {
                performDelete.run();
            } else {
                ui.postDelayed(tickRef[0], TICK_MS);
            }
        };

        Dialog dlg = new Dialog(a) {
            @Override public boolean dispatchKeyEvent(KeyEvent raw) {
                KeyEvent ev = OnyxTheme.appKeyEvent(a, raw);
                int code = ev.getKeyCode();
                int act = ev.getAction();
                if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK) {
                    if (act == KeyEvent.ACTION_UP && !deleting[0]) {
                        OnyxSounds.playBack(a);
                        dismiss();
                    }
                    return true;
                }
                boolean isA = code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
                boolean isLeft = code == KeyEvent.KEYCODE_DPAD_LEFT;
                if (isA || isLeft) {
                    if (act == KeyEvent.ACTION_DOWN) {
                        if (isA) aHeld[0] = true;
                        if (isLeft) leftHeld[0] = true;
                        updateHold.run();
                    } else if (act == KeyEvent.ACTION_UP) {
                        if (isA) aHeld[0] = false;
                        if (isLeft) leftHeld[0] = false;
                        updateHold.run();
                    }
                    return true;
                }
                // Consume directional keys so focus never wanders while authenticating
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    return true;
                }
                return super.dispatchKeyEvent(ev) || ev != raw;
            }
        };
        dlgRef[0] = dlg;
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        int dp1 = PUi.dp(a, 1);
        int padH = PUi.dp(a, 24);
        int padV = PUi.dp(a, 20);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bg);
        cardBg.setCornerRadius(PUi.dp(a, 4));
        cardBg.setStroke(dp1, rule);
        card.setBackground(cardBg);

        // Header: cover + "Delete Software" + game name
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(padH, padV, padH, PUi.dp(a, 16));

        ImageView icon = new ImageView(a);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), PUi.dp(a, 3)); }
        });
        icon.setClipToOutline(true);
        icon.setBackgroundColor(dark ? 0xFF3E3E3E : 0xFFDDDDDD);
        if (cover != null) {
            icon.setBackgroundColor(Color.TRANSPARENT);
            icon.setImageBitmap(cover);
        }
        int iconSz = PUi.dp(a, 46);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(iconSz, iconSz);
        icLp.setMarginEnd(PUi.dp(a, 14));
        header.addView(icon, icLp);

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView heading = new TextView(a);
        heading.setText("Delete Software");
        heading.setTypeface(font, Typeface.BOLD);
        heading.setTextSize(19f);
        heading.setTextColor(danger);
        heading.setIncludeFontPadding(false);
        titleCol.addView(heading);

        TextView sub = new TextView(a);
        sub.setText(gameName);
        sub.setTypeface(font);
        sub.setTextSize(14.5f);
        sub.setTextColor(text);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setIncludeFontPadding(false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = PUi.dp(a, 4);
        titleCol.addView(sub, subLp);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(header);

        View topDiv = new View(a);
        topDiv.setBackgroundColor(rule);
        card.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp1));

        // Body
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padH, PUi.dp(a, 18), padH, PUi.dp(a, 18));

        TextView msg = new TextView(a);
        msg.setText("This will uninstall the built game pack and compiled shaders from Prism Native.");
        msg.setTypeface(font);
        msg.setTextSize(14.5f);
        msg.setTextColor(text);
        msg.setLineSpacing(0f, 1.25f);
        body.addView(msg);

        TextView sizeTv = new TextView(a);
        sizeTv.setText("Calculating space to free…");
        sizeTv.setTypeface(font);
        sizeTv.setTextSize(13f);
        sizeTv.setTextColor(quiet);
        LinearLayout.LayoutParams szLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        szLp.topMargin = PUi.dp(a, 8);
        body.addView(sizeTv, szLp);

        TextView safeNote = new TextView(a);
        safeNote.setText("Your save data and original game dumps will not be deleted.");
        safeNote.setTypeface(font);
        safeNote.setTextSize(13f);
        safeNote.setTextColor(dark ? 0xFF56E2D8 : 0xFF3150F0);
        LinearLayout.LayoutParams safeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        safeLp.topMargin = PUi.dp(a, 6);
        body.addView(safeNote, safeLp);

        // Hold-to-confirm authentication well
        LinearLayout well = new LinearLayout(a);
        well.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable wellDrawable = new GradientDrawable();
        wellDrawable.setColor(wellBg);
        wellDrawable.setCornerRadius(PUi.dp(a, 4));
        wellDrawable.setStroke(dp1, rule);
        well.setBackground(wellDrawable);
        well.setPadding(PUi.dp(a, 16), PUi.dp(a, 14), PUi.dp(a, 16), PUi.dp(a, 14));

        LinearLayout promptRow = new LinearLayout(a);
        promptRow.setOrientation(LinearLayout.HORIZONTAL);
        promptRow.setGravity(Gravity.CENTER);

        TextView p1 = makeSmall(a, "Hold  ", font, 14.5f, text);
        promptRow.addView(p1);
        QlaunchHome.SwitchButtonGlyphView glyphA = new QlaunchHome.SwitchButtonGlyphView(a, "A", text, wellBg);
        promptRow.addView(glyphA, new LinearLayout.LayoutParams(PUi.dp(a, 22), PUi.dp(a, 22)));
        TextView p2 = makeSmall(a, "  +  ", font, 14.5f, quiet);
        promptRow.addView(p2);
        QlaunchHome.SwitchButtonGlyphView glyphLeft = new QlaunchHome.SwitchButtonGlyphView(a, "◀", text, wellBg);
        promptRow.addView(glyphLeft, new LinearLayout.LayoutParams(PUi.dp(a, 22), PUi.dp(a, 22)));
        TextView p3 = makeSmall(a, "  together to delete", font, 14.5f, text);
        promptRow.addView(p3);
        well.addView(promptRow);

        // Progress bar track
        FrameLayout track = new FrameLayout(a);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(dangerTrack);
        trackBg.setCornerRadius(PUi.dp(a, 4));
        track.setBackground(trackBg);
        barTrackRef[0] = track;

        View fill = new View(a);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(danger);
        fillBg.setCornerRadius(PUi.dp(a, 4));
        fill.setBackground(fillBg);
        barFillRef[0] = fill;
        track.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PUi.dp(a, 10));
        trLp.topMargin = PUi.dp(a, 12);
        well.addView(track, trLp);

        TextView statusTv = makeSmall(a, "Hold both buttons together for 2.5 seconds", font, 12.5f, quiet);
        statusTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = PUi.dp(a, 8);
        well.addView(statusTv, stLp);
        statusTvRef[0] = statusTv;

        LinearLayout.LayoutParams wellLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wellLp.topMargin = PUi.dp(a, 16);
        body.addView(well, wellLp);
        card.addView(body);

        // Bottom buttons (Cancel | Hold to Delete for touch)
        View botDiv = new View(a);
        botDiv.setBackgroundColor(rule);
        card.addView(botDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp1));

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        TextView cancelBtn = new TextView(a);
        cancelBtn.setText("Cancel  (B)");
        cancelBtn.setTypeface(font);
        cancelBtn.setTextSize(15f);
        cancelBtn.setTextColor(text);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setPadding(PUi.dp(a, 12), PUi.dp(a, 15), PUi.dp(a, 12), PUi.dp(a, 15));
        cancelBtn.setOnClickListener(v -> {
            if (!deleting[0]) {
                OnyxSounds.playBack(a);
                dlg.dismiss();
            }
        });
        cancelBtnRef[0] = cancelBtn;
        actions.addView(cancelBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View midDiv = new View(a);
        midDiv.setBackgroundColor(rule);
        actions.addView(midDiv, new LinearLayout.LayoutParams(dp1, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView holdBtn = new TextView(a);
        holdBtn.setText("Hold to Delete");
        holdBtn.setTypeface(font, Typeface.BOLD);
        holdBtn.setTextSize(15f);
        holdBtn.setTextColor(danger);
        holdBtn.setGravity(Gravity.CENTER);
        holdBtn.setPadding(PUi.dp(a, 12), PUi.dp(a, 15), PUi.dp(a, 12), PUi.dp(a, 15));
        holdBtn.setOnTouchListener((v, ev) -> {
            if (deleting[0]) return true;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                touchHeld[0] = true;
                updateHold.run();
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                touchHeld[0] = false;
                updateHold.run();
                return true;
            }
            return false;
        });
        holdBtnRef[0] = holdBtn;
        actions.addView(holdBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.addView(actions);

        dlg.setContentView(card);
        dlg.setOnDismissListener(d -> ui.removeCallbacks(tickRef[0]));

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int maxW = Math.min(PUi.dp(a, 480), Math.round(screenW * 0.88f));
            w.setLayout(maxW, WindowManager.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.62f);
        }

        // Measure bytes to free asynchronously
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            long bytes = measureUninstallBytes(app, titleId, gameDir, packDir);
            String label = bytes > 0 ? "Frees about " + formatBytes(bytes) + " of storage." : "Removes this built game from Prism Native.";
            ui.post(() -> {
                if (dlg.isShowing()) sizeTv.setText(label);
            });
        }, "onyx-delete-size").start();

        OnyxSounds.playClick(a);
        dlg.show();
    }

    private static TextView makeSmall(Context c, String s, Typeface font, float sp, int color) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTypeface(font);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    /** True only when gameDir is Prism Native's own generated .nup or direct manifest folder (never a raw user dump or original NSP/XCI). */
    private static boolean isOwnedBuiltGameFile(Context c, File gameDir) {
        if (gameDir == null || !gameDir.exists()) return false;
        // Direct NSP/XCI manifest folder (tiny folder containing nsp-direct.tsv; original NSP/XCI live elsewhere)
        if (gameDir.isDirectory() && new File(gameDir, "nsp-direct.tsv").isFile()) return true;
        // Generated .nup living inside app storage or one of the user's configured Build folders
        if (gameDir.isFile() && gameDir.getName().toLowerCase(Locale.ROOT).endsWith(".nup")) {
            String path = gameDir.getAbsolutePath();
            File ext = c.getExternalFilesDir(null);
            if (ext != null && path.startsWith(ext.getAbsolutePath())) return true;
            if (path.startsWith(c.getFilesDir().getAbsolutePath())) return true;
            List<String> buildDirs = PeanutsPrefs.buildDirs(c);
            for (String bd : buildDirs) {
                if (bd != null && !bd.isEmpty() && path.startsWith(bd)) return true;
            }
        }
        return false;
    }

    private static long measureUninstallBytes(Context c, String titleId, File gameDir, File packDir) {
        long sum = 0;
        if (packDir != null && packDir.exists()) sum += dirBytes(packDir);
        if (isOwnedBuiltGameFile(c, gameDir)) sum += dirBytes(gameDir);
        File ext = c.getExternalFilesDir(null);
        if (ext != null && titleId != null && !titleId.isEmpty()) {
            File temp = new File(new File(ext, "temp"), titleId.toUpperCase(Locale.ROOT));
            if (temp.exists()) sum += dirBytes(temp);
        }
        return sum;
    }

    private static void uninstallBuiltGame(Context c, String titleId, File gameDir, File packDir) {
        // 1. Remove from Home's game list first
        Library.removeFromList(c, titleId, gameDir != null ? gameDir.getPath() : null);

        // 2. Delete compiled pack (shaders, rewritten NSOs, metadata)
        if (packDir != null && packDir.exists()) deleteRecursive(packDir);

        // 3. Delete generated .nup or direct manifest folder if owned by Prism Native
        if (isOwnedBuiltGameFile(c, gameDir)) {
            File parent = gameDir.getParentFile();
            deleteRecursive(gameDir);
            // Clean up empty <buildDir>/<titleId> wrapper folder if nothing remains
            if (parent != null && parent.isDirectory() && titleId != null
                    && parent.getName().equalsIgnoreCase(titleId)) {
                String[] rest = parent.list();
                if (rest != null && rest.length == 0) parent.delete();
            }
        }

        // 4. Clean up per-title shader pipeline cache in temp/<titleId>
        File ext = c.getExternalFilesDir(null);
        if (ext != null && titleId != null && !titleId.isEmpty()) {
            File temp = new File(new File(ext, "temp"), titleId.toUpperCase(Locale.ROOT));
            if (temp.exists()) deleteRecursive(temp);
        }

        // 5. Sync Frontend folder (.nutshell removal)
        FrontendFolder.changed(c);
    }

    private static long dirBytes(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long sum = 0;
        File[] list = f.listFiles();
        if (list != null) for (File ch : list) sum += dirBytes(ch);
        return sum;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) for (File ch : list) deleteRecursive(ch);
        }
        f.delete();
    }

    private static String formatBytes(long bytes) {
        if (bytes >= (1L << 30)) return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
        if (bytes >= (1L << 20)) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        return String.format(Locale.US, "%.0f KB", Math.max(1.0, bytes / 1024.0));
    }
}

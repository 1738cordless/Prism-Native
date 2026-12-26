"""JVM fallback for Qlaunch's real Dialog key dispatch with a small View/KeyEvent model.

Run: python -B -m unittest discover -s peanuts/tests -p test_qlaunch_input.py -v
The model deliberately starts in touch mode with no focused child; it does not simulate Android layout.
"""
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
UI = REPO / 'android/app/src/main/java/dev/onyx/ui'
HARNESS = REPO / 'android/app/src/jvmtest/java/dev/onyx/ui/QlaunchInputJvmTest.java'
LOCAL_JDK = REPO / '.tools/jdk21/bin'
JAVAC = str(LOCAL_JDK / 'javac.exe') if (LOCAL_JDK / 'javac.exe').is_file() else shutil.which('javac')
JAVA = str(LOCAL_JDK / 'java.exe') if (LOCAL_JDK / 'java.exe').is_file() else shutil.which('java')
SDK_ROOT = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or REPO / '.tools/android-sdk')
SDK_JAR = SDK_ROOT / 'platforms/android-35/android.jar'

# Only out-of-scope app classes and generated resource names are stubbed for the SDK compile.
APP_STUBS = {
    'dev/nxnative/android/R.java': '''package dev.nxnative.android;
        public final class R { public static final class drawable {
            public static final int ic_sw_procon_dark=1, ic_sw_procon_light=2, ic_sw_eshop=3;
        }}''',
    'dev/peanuts/ui/PUi.java': '''package dev.peanuts.ui;
        import android.content.Context; import android.graphics.drawable.GradientDrawable;
        import android.view.View; import android.widget.LinearLayout;
        public final class PUi {
            public static int dp(Context c, float val) { return 0; }
            public static GradientDrawable round(int f, float rad, int s, int px) { return null; }
            public static LinearLayout row(Context c) { return null; }
            public static LinearLayout.LayoutParams fill() { return null; }
            public static LinearLayout.LayoutParams wrap() { return null; }
            public static LinearLayout.LayoutParams weight() { return null; }
            public static <V extends View> V add(LinearLayout p, V v, int gap) { return v; }
        }''',
    'dev/peanuts/ui/Haptics.java': '''package dev.peanuts.ui;
        import android.view.View;
        public final class Haptics {
            public enum Word { CLICK, TICK, HEAVY }
            public static void play(View v, Word w) {}
        }''',
    'dev/onyx/ui/OnyxTheme.java': '''package dev.onyx.ui;
        import android.app.Activity; import android.content.Context; import android.graphics.Typeface;
        final class OnyxTheme {
            static Typeface switchFont(Context c) { return null; }
            static void applyWindow(Activity a) {}
        }''',
    'dev/onyx/ui/OnyxSounds.java': '''package dev.onyx.ui;
        import android.content.Context;
        final class OnyxSounds {
            static void playBack(Context c) {} static void playNav(Context c) {}
            static void playClick(Context c) {} static void playEnter(Context c) {}
        }''',
    'dev/onyx/ui/QlaunchGroups.java': '''package dev.onyx.ui;
        import android.app.Activity; import java.util.List; import java.util.function.Consumer;
        final class QlaunchGroups {
            static class Group { String name; List<String> titleIds; }
            static Group find(Activity a, String s) { return null; }
            static void show(Activity a, List<QlaunchHome.Item> items, String name,
                             Consumer<String> selected, Runnable onR1, Runnable onDismiss) {}
        }''',
    'dev/onyx/ui/QlaunchHome.java': '''package dev.onyx.ui;
        import android.app.Activity; import android.content.Context; import android.graphics.*;
        import android.graphics.drawable.ColorDrawable; import android.view.*; import android.widget.*;
        import java.util.Map;
        final class QlaunchHome {
            static final String OWN_FOCUS_TAG = "own";
            static class Palette {
                boolean dark; int bg, fg, fg2, cyan, cyanBright, hairline;
                Palette(Context c) {}
            }
            static class Item {
                String titleId, name, actionLabel; boolean ready, supported, building; Bitmap icon;
                Runnable onStart, onOptions;
            }
            static class PulsingFrameDrawable extends ColorDrawable {
                PulsingFrameDrawable(Context c, int a, int b, boolean oval) {}
                void setActive(boolean active) {} boolean isActive() { return false; } void stop() {}
            }
            static class GridGlyphView extends View { GridGlyphView(Context c, int color) { super(c); } }
            static class CloudDownloadGlyph extends View { CloudDownloadGlyph(Context c, int color) { super(c); } }
            static class TileHolder { FrameLayout slot; PulsingFrameDrawable border; ImageView artImage; }
            static int safeCornerInsetPx(WindowInsets in, int extraPx) { return 0; }
            static void setActiveOptionsAction(Runnable r) {}
            static void setActiveShoulderActions(Runnable l, Runnable r) {}
            static TileHolder buildSoftwareTile(Activity a, Item i, int px, Palette p, Map<String,ImageView> m) { return null; }
            static LinearLayout buildFooter(Context c, Palette p, TextView[] text, View[] opt,
                                            Runnable onOptions, Runnable onStart, String leftText, Runnable onBack) { return null; }
        }''',
}


def method(source, signature):
    """Copy the production method verbatim, including its braces."""
    pos = source.index(signature)
    start = source.index('{', pos)
    depth = 1
    end = start + 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[pos:end]


@unittest.skipUnless(JAVA and JAVAC, 'no JDK')
class Input(unittest.TestCase):
    def test_keyboard_tap_open_to_controller(self):
        self.jvm('keyboard')

    def test_menu_down_to_filter_and_confirm(self):
        self.jvm('menu')

    def test_opening_button_release_cannot_activate_new_dialog(self):
        self.jvm('release')

    def test_touch_release_clicks_an_unfocused_key_or_row(self):
        self.jvm('touch')

    def test_keyboard_focus_after_live_results_are_rebuilt(self):
        self.jvm('results')

    def test_grid_navigation_at_a_short_group_row(self):
        self.jvm('grid')

    @unittest.skipUnless(SDK_JAR.is_file(), 'no Android SDK 35 platform jar')
    def test_android_sdk_compile(self):
        scratch = REPO / '.tools/tmp'
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix='qlaunch-sdk-', dir=scratch) as work:
            work = Path(work)
            env = dict(os.environ, TEMP=str(work), TMP=str(work), TMPDIR=str(work))
            sources = []
            for name, source in APP_STUBS.items():
                path = work / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(source, encoding='utf-8')
                sources.append(str(path))
            sources.extend(str(UI / f'Qlaunch{name}.java') for name in ('Keyboard', 'Menu', 'AllSoftware'))
            cmd = subprocess.run([JAVAC, '--release', '17', '-encoding', 'UTF-8', '-classpath', str(SDK_JAR),
                                  '-d', str(work), *sources], env=env, capture_output=True, text=True)
            self.assertEqual(cmd.returncode, 0, cmd.stdout + cmd.stderr)

    def jvm(self, scenario):
        key = (UI / 'QlaunchKeyboard.java').read_text(encoding='utf-8')
        menu = (UI / 'QlaunchMenu.java').read_text(encoding='utf-8')
        grid = (UI / 'QlaunchAllSoftware.java').read_text(encoding='utf-8')
        template = HARNESS.read_text(encoding='utf-8')
        src = template.replace('/* KEYBOARD_DISPATCH */', method(key, '@Override public boolean dispatchKeyEvent(KeyEvent ev)'))
        listener = method(menu, 'dlg.setOnKeyListener((d, code, ev) ->')
        src = src.replace('/* MENU_LISTENER */', listener[listener.index('{'):].replace('QlaunchKeyboard.pairedRelease', 'pairedRelease'))
        src = src.replace('/* PAIRED_RELEASE */', method(key, 'static boolean pairedRelease('))
        src = src.replace('/* TOUCH_TARGET */', method(key, 'static void focusableTouchTarget('))
        links = key.split('// Wire focus between live search result cards', 1)[1].split('\n        };', 1)[0].split('\n', 1)[1]
        src = src.replace('/* RESULT_LINKS */', links)
        links = grid.split('// Deterministic D-pad wiring:', 1)[1].split('\n        scroll.addView', 1)[0].split('\n', 1)[1]
        src = src.replace('/* GRID_LINKS */', links)
        scratch = REPO / '.tools/tmp'
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix='qlaunch-jvm-', dir=scratch) as work:
            work = Path(work)
            env = dict(os.environ, TEMP=str(work), TMP=str(work), TMPDIR=str(work))
            test = work / HARNESS.name
            test.write_text(src, encoding='utf-8')
            cmd = subprocess.run([JAVAC, '-encoding', 'UTF-8', '-d', str(work), str(test)], env=env, capture_output=True, text=True)
            self.assertEqual(cmd.returncode, 0, cmd.stdout + cmd.stderr)
            cmd = subprocess.run([JAVA, '-cp', str(work), 'QlaunchInputJvmTest', scenario], env=env, capture_output=True, text=True)
            self.assertEqual(cmd.returncode, 0, cmd.stdout + cmd.stderr)
            self.assertIn(f'ok {scenario}', cmd.stdout)

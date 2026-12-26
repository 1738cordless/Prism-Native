"""The Home caption tracks its cover during scrolling; a dock selection owns its own caption."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
UI = ROOT / 'android/app/src/main/java/dev/onyx/ui'
JVM = ROOT / 'android/app/src/jvmtest/java/dev/onyx/ui'


class HomeWiring(unittest.TestCase):
    def test_world_position_follows_live_scroll(self):
        home = (UI / 'QlaunchHome.java').read_text(encoding='utf-8')
        self.assertTrue('hsv.setOnScrollChangeListener' in home, 'carousel does not reposition on scroll')
        self.assertTrue('QlaunchHomeGeometry.captionX' in home, 'cover is not the caption anchor')

    def test_dock_selection_only_shows_its_own_caption(self):
        home = (UI / 'QlaunchHome.java').read_text(encoding='utf-8')
        dock = home.split('final View badgeDot = buildDotView;', 1)[1]
        focus = dock.split('slot.setOnClickListener', 1)[0]
        self.assertIn('hideCarouselCaption.run();', focus)

    def test_returning_from_dock_preserves_the_all_software_selection(self):
        home = (UI / 'QlaunchHome.java').read_text(encoding='utf-8')
        dock = home.split('final View badgeDot = buildDotView;', 1)[1]
        up = dock.split('code == KeyEvent.KEYCODE_DPAD_UP', 1)[1].split('return false;', 1)[0]
        self.assertIn('carouselSelection[0]', up)
        self.assertNotIn('tileSlots[targetIdx]', up)


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class HomeGeometryJvm(unittest.TestCase):
    def test_caption_tracking_and_cover_proportions(self):
        geometry = UI / 'QlaunchHomeGeometry.java'
        self.assertTrue(geometry.is_file(), 'Home geometry is not implemented')
        with tempfile.TemporaryDirectory() as classes:
            subprocess.run(['javac', '-encoding', 'UTF-8', '-Xlint:all', '-Werror', '-d', classes,
                            str(geometry), str(JVM / 'QlaunchHomeGeometryJvmTest.java')], check=True)
            subprocess.run(['java', '-cp', classes, 'dev.onyx.ui.QlaunchHomeGeometryJvmTest'], check=True)


if __name__ == '__main__':
    unittest.main()

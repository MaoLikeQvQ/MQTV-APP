"""Native-only live selection extras must not be supplied by another application."""
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

class ManifestPolicyTest(unittest.TestCase):
    def test_live_selection_host_is_internal(self):
        root = Path(__file__).resolve().parents[2]
        name = '{http://schemas.android.com/apk/res/android}name'
        exported = '{http://schemas.android.com/apk/res/android}exported'
        for flavor in ('mobile', 'leanback'):
            with self.subTest(flavor=flavor):
                app = ET.parse(root / f'app/src/{flavor}/AndroidManifest.xml').getroot().find('application')
                live = next(activity for activity in app.findall('activity') if activity.get(name) == '.ui.activity.LiveActivity')
                self.assertEqual(live.get(exported), 'false')
                launcher = next(activity for activity in app.findall('activity') if activity.get(name) == '.webui.NativeAppActivity')
                self.assertEqual(launcher.get(exported), 'true')

if __name__ == '__main__':
    unittest.main()

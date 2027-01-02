import importlib.util
from pathlib import Path
import unittest
import tempfile
import json

spec = importlib.util.spec_from_file_location("home_verify", Path(__file__).with_name("verify.py"))
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)


class VerificationGuardsTest(unittest.TestCase):
    def test_android_randomized_apk_directories_are_accepted_without_shell_text(self):
        self.assertEqual("/data/app/~~abc-12==/com.gathin.tvhome-random==/base.apk",
                         verify.installed_apk_path("package:/data/app/~~abc-12==/com.gathin.tvhome-random==/base.apk"))
        for value in ["", "package:/data/app/ok/base.apk;touch bad", "package:/sdcard/base.apk"]:
            with self.assertRaises(RuntimeError): verify.installed_apk_path(value)

    def test_wrong_device_and_sony_sku_are_rejected(self):
        verify.check_identity("chromecast", "Chromecast")
        verify.check_identity("sony", "BRAVIA 4K VH22", "KM-55X85L")
        with self.assertRaises(RuntimeError): verify.check_identity("chromecast", "BRAVIA 4K VH22")
        with self.assertRaises(RuntimeError): verify.check_identity("sony", "BRAVIA 4K VH22", "other")

    def test_user_settings_or_order_changes_are_detected(self):
        before = {"settings_fingerprint": "prefs", "order_fingerprint": "order"}
        verify.same_settings(before, dict(before))
        for key in before:
            changed = dict(before); changed[key] = "changed"
            with self.assertRaises(RuntimeError): verify.same_settings(before, changed)

    def test_discovery_only_refreshes_the_configured_paired_service(self):
        entry = {"host": "old:5555", "mdns_name": "paired-tv"}
        text = "other-tv _adb-tls-connect._tcp wrong:1234\npaired-tv _adb-tls-connect._tcp new:6789\n"
        self.assertEqual("new:6789", verify.resolve_endpoint(entry, text))
        self.assertEqual("old:5555", verify.resolve_endpoint(entry, "other-tv _adb-tls-connect._tcp wrong:1234"))
        self.assertEqual("old:5555", verify.resolve_endpoint(entry, "paired-tv _adb-tls-pairing._tcp wrong:1234"))

    def test_recovery_journal_survives_a_failed_restore_and_clears_only_after_success(self):
        with tempfile.TemporaryDirectory() as folder:
            device = object.__new__(verify.Device)
            device.pending = Path(folder) / "pending.json"
            device.target = verify.TARGETS["chromecast"]
            verify.write_json(device.pending, {"model": "Chromecast", "theme": 0})
            def disconnected(index): raise RuntimeError("Disconnected")
            device.choose_library_theme = disconnected
            with self.assertRaises(RuntimeError): device.recover()
            self.assertTrue(device.pending.exists())
            device.choose_library_theme = lambda index: ("original", {"theme": ""})
            device.recover()
            self.assertFalse(device.pending.exists())

    def test_a_paused_device_is_rejected_before_any_connection_is_resolved(self):
        config = {"devices": {"sony": {"host": "tv:5555", "paused": True}, "chromecast": {"host": "cc:1234"}}}
        with self.assertRaisesRegex(RuntimeError, "paused"): verify.configured_device(config, "sony")
        self.assertEqual("cc:1234", verify.configured_device(config, "chromecast")["host"])

    def test_settings_in_effect_are_compared_and_each_tvs_own_are_left_out(self):
        profiles = {"chromecast": {"theme": {"dock_glass": True, "app_keys": ["a"]}, "preferences": {"personal_idle_style": 0, "dock_opacity": 40}},
                    "sony": {"theme": {"dock_opacity": 70}, "preferences": {"dock_opacity": 30}}}
        defaults = {"chromecast": {}, "sony": {"dock_glass": True}}
        self.assertEqual(verify.setting_differences(profiles, defaults), {"dock_opacity": {"chromecast": 40, "sony": 30}})
        self.assertEqual(verify.setting_differences(profiles, {"chromecast": {}, "sony": {}})["dock_glass"], {"chromecast": True, "sony": None})
        self.assertIs(verify.built_in("sony")["app_glow"], True)

    def test_a_menu_at_the_edge_is_found_but_a_full_page_is_not(self):
        def page(bounds): return verify.ET.fromstring('<hierarchy><node bounds="%s" /></hierarchy>' % bounds)
        self.assertTrue(verify.outside(page("[1260,220][1918,560]"), 1920))
        self.assertFalse(verify.outside(page("[733,220][1392,560]"), 1920))
        self.assertFalse(verify.outside(page("[0,0][1920,1080]"), 1920))

    def test_one_tv_can_be_quick_while_the_other_is_checked_in_full(self):
        self.assertEqual([verify.is_quick(choice, name) for choice in (None, "all", "sony") for name in ("chromecast", "sony")],
                         [False, False, True, True, False, True])

    def test_versions_are_taken_from_each_actual_project(self):
        self.assertGreater(verify.expected_version("chromecast"), 17)
        self.assertGreater(verify.expected_version("sony"), 13)


if __name__ == "__main__": unittest.main()

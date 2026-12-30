#!/usr/bin/env python3
"""Build and verify both personal launchers; device addresses stay in work/tv-verification.json."""
import argparse
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.gathin.tvhome"
TARGETS = {
    "chromecast": {"project": "chromecast-font-home", "model": "Chromecast", "home": "FontHomeActivity", "settings": "FontSettingsActivity"},
    "sony": {"project": "sony-video-home", "model": "BRAVIA 4K VH22", "sku": "KM-55X85L", "home": "VideoHomeActivity", "settings": "VideoLauncherSettingsActivity"},
}


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    stage = path.with_suffix(path.suffix + ".part")
    stage.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    stage.replace(path)


def expected_version(name):
    source = (ROOT / "personal" / TARGETS[name]["project"] / "app/build.gradle").read_text()
    match = re.search(r"versionCode\s+(\d+)", source)
    require(match is not None, "No versionCode in project " + name)
    return int(match[1])


def check_identity(name, model, sku=""):
    require(model == TARGETS[name]["model"], "Wrong model for " + name + "; stopped before making changes")
    if "sku" in TARGETS[name]:
        require(sku == TARGETS[name]["sku"], "Wrong Sony SKU; stopped before making changes")



def installed_apk_path(output):
    require(output.startswith("package:"), "Home is not installed or its APK path is unavailable")
    path = output.splitlines()[0].removeprefix("package:")
    require(re.fullmatch(r"/data/app/[A-Za-z0-9_./=+~\-]+\.apk", path) is not None, "Unexpected APK path")
    return path


def configured_device(config, name):
    entry = config.get("devices", {}).get(name, {})
    require(not entry.get("paused", False), name + " is paused in the private configuration; no device command was sent")
    require(isinstance(entry.get("host"), str) and entry["host"], "Missing private device host for " + name + "; see config.example.json")
    return entry


def resolve_endpoint(entry, mdns):
    """Only refresh the endpoint of the explicitly configured paired service."""
    wanted = entry.get("mdns_name")
    if wanted:
        for line in mdns.splitlines():
            parts = line.split()
            if len(parts) == 3 and parts[0] == wanted and parts[1].rstrip(".") == "_adb-tls-connect._tcp":
                return parts[2]
    return entry.get("host", "")


def same_settings(before, after):
    for key in ("settings_fingerprint", "order_fingerprint"):
        require(before[key] == after[key], "Test did not restore " + key)


class Device:
    def __init__(self, name, output):
        # One process per TV so tools/tv.py's environment-based target cannot leak to another TV.
        sys.path.insert(0, str(ROOT / "tools"))
        import tv
        import theme_restart
        self.tv, self.maintenance = tv, theme_restart
        self.dev = tv.connect()
        self.name, self.target, self.output = name, TARGETS[name], output
        self.pending = ROOT / "work/tv-verification-pending" / (name + ".json")
        self.checks = []

    def shell(self, command):
        return self.maintenance.shell(self.dev, command)

    def key(self, value):
        require(re.fullmatch(r"KEYCODE_[A-Z_0-9]+", value) is not None, "Invalid test key")
        self.shell("input keyevent " + value)
        time.sleep(.12)

    def state(self):
        state = json.loads(self.shell("content read --uri content://com.gathin.tvhome.diagnostics/snapshot.json"))
        require(state.get("schema") == 1 and state.get("model") == self.target["model"], "Unexpected diagnostics schema or model")
        return state

    def focus(self):
        text = self.shell("dumpsys window")
        return "\n".join(line for line in text.splitlines() if "mCurrentFocus=" in line)

    def wait_screen(self, screen):
        alternatives = [screen]
        if screen == self.target["home"]: alternatives.append(".MainActivity")
        if screen == self.target["settings"]: alternatives.append(".LauncherSettingsActivity")
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            focus = self.focus()
            if PACKAGE in focus and any(item in focus for item in alternatives): return
            time.sleep(.2)
        raise RuntimeError("Screen not reached: " + screen)

    def home(self):
        self.shell("am start -W -n " + PACKAGE + "/.MainActivity -a android.intent.action.MAIN -c android.intent.category.HOME")
        self.wait_screen(self.target["home"])
        return self.state()

    def tree(self):
        remote = "/data/local/tmp/cyt-verification-ui.xml"
        self.shell("uiautomator dump --compressed " + remote + " >/dev/null")
        try: return ET.fromstring(self.shell("cat " + remote))
        finally: self.shell("rm -f " + remote)

    def selected(self, tree, suffix=None):
        return [n.attrib for n in tree.iter("node") if (suffix is None or n.get("resource-id", "").endswith(suffix))
                and (n.get("focused") == "true" or n.get("selected") == "true")]

    def shot(self, name):
        require(self.tv.screenshot(self.dev, str(self.output / (name + ".png"))) == 0, "Screenshot failed")

    def open_settings(self, through_remote=False):
        self.home()
        if through_remote:
            self.key("KEYCODE_DPAD_UP")
            for _ in range(10):
                if self.selected(self.tree(), "/btnSettings"): break
                self.key("KEYCODE_DPAD_RIGHT")
            else: raise RuntimeError("Settings pill not reachable with D-pad")
            self.key("KEYCODE_DPAD_CENTER")
        else:
            self.shell("am start -W -n " + PACKAGE + "/.MainActivity -a com.gathin.tvhome.action.LAUNCHER_SETTINGS")
        self.wait_screen(self.target["settings"])

    # Chromecast's settings are categories on the left; which one holds each row.
    PAGES = {"/personalFontChoice": 0, "/personalShowcaseChoice": 1,
             "/personalGalleryChoice": 2, "/personalTransferChoice": 2, "/personalWeatherChoice": 1, "/personalPlaceChoice": 1,
             "/personalThemesChoice": 3, "/personalInfoChoice": 5, "/personalBackupChoice": 5}
    NAV = ("Look", "Clock", "Wallpaper", "Apps", "Remote", "System")

    def settings_page(self, index):
        self.open_settings()
        for _ in range(index): self.key("KEYCODE_DPAD_DOWN")
        require(self.selected(self.tree(), "/settingsNav" + self.NAV[index]), "Settings category not reachable: " + self.NAV[index])

    def goto_row(self, suffix):
        self.settings_page(self.PAGES[suffix])
        self.key("KEYCODE_DPAD_RIGHT")
        for _ in range(12):
            tree = self.tree()
            if self.selected(tree, suffix): return tree
            self.key("KEYCODE_DPAD_DOWN")
        raise RuntimeError("Settings row not reachable: " + suffix)

    def open_row(self, suffix):
        if self.name == "chromecast":
            self.goto_row(suffix)
            self.key("KEYCODE_DPAD_CENTER")
            return self.tree()
        self.open_settings()
        for _ in range(45):
            if self.selected(self.tree(), suffix): break
            self.key("KEYCODE_DPAD_DOWN")
        else: raise RuntimeError("Settings row not reachable: " + suffix)
        self.key("KEYCODE_DPAD_CENTER")
        return self.tree()

    def feature_menus(self):
        if self.name == "chromecast":
            def options(node): return [n for n in node.iter("node") if n.get("resource-id", "").endswith("/settingsOption")]
            for index, name in enumerate(self.NAV):
                self.settings_page(index)
                self.shot("settings-" + name.lower())
            for suffix, count in [("/personalFontChoice", 2), ("/personalShowcaseChoice", 3)]:
                row = next(n for n in self.goto_row(suffix).iter("node") if n.get("resource-id", "").endswith(suffix))
                require(len(options(row)) == count, "Missing choices in " + suffix)
            require(len(options(self.open_row("/personalPlaceChoice"))) > 1, "Missing choices in weather places")
            self.shot("place-picker")
            self.key("KEYCODE_BACK")
            require(self.selected(self.tree(), "/personalPlaceChoice"), "Back from a picker lost its row")
            self.key("KEYCODE_BACK")
            require(self.selected(self.tree(), "/settingsNavClock"), "Back from a row did not return to its category")
            # Past the last row Down must stay there, not land on a category and switch the page.
            self.settings_page(1)
            self.key("KEYCODE_DPAD_RIGHT")
            for _ in range(6): self.key("KEYCODE_DPAD_DOWN")
            require(not any(self.selected(self.tree(), "/settingsNav" + name) for name in self.NAV),
                    "Down past the last row left the settings page")
            # Only opened and left with Back: nothing is picked or confirmed.
            for name, category, row in [("remote-picker", 4, 0), ("restore-confirm", 5, 2)]:
                self.settings_page(category)
                self.key("KEYCODE_DPAD_RIGHT")
                for _ in range(row): self.key("KEYCODE_DPAD_DOWN")
                self.key("KEYCODE_DPAD_CENTER")
                require(not any(self.selected(self.tree(), "/settingsNav" + nav) for nav in self.NAV), "Page did not open: " + name)
                self.shot(name)
                self.key("KEYCODE_BACK")
            self.open_row("/personalGalleryChoice")
            self.wait_screen("WallpaperGalleryActivity")
            time.sleep(1.5)
            self.shot("wallpaper-gallery")
            self.key("KEYCODE_BACK")
            if self.shell("pm path com.gathin.tvhome.helper").startswith("package:"):
                self.open_row("/personalTransferChoice")
                self.wait_screen("com.gathin.tvhome.helper")
                self.shot("phone-transfer")
                self.key("KEYCODE_BACK")
            self.goto_row("/personalBackupChoice")
            self.open_row("/personalInfoChoice")
            self.wait_screen("SystemInfoActivity")
            text = "\n".join(n.get("text", "") for n in self.tree().iter("node"))
            require(self.state()["version_name"] in text, "System information shows the wrong launcher version")
            self.key("KEYCODE_DPAD_CENTER")
            self.shot("system-info-refreshed")
            for package, row in [("org.videolan.vlc", "/personalNasShortcut"),
                                 ("com.tailscale.ipn", "/personalTailscaleShortcut"),
                                 ("com.adguard.android", "/personalAdguardShortcut")]:
                if not self.shell("pm path " + package).startswith("package:"):
                    continue
                for _ in range(5):
                    if self.selected(self.tree(), row): break
                    self.key("KEYCODE_DPAD_DOWN")
                else: raise RuntimeError("Installed app shortcut not reachable: " + package)
            self.shot("system-info-shortcuts")
            self.key("KEYCODE_BACK")
            profile = json.loads(self.shell("content read --uri content://com.gathin.tvhome.profile/snapshot.json"))
            require(isinstance(profile["wallpapers"], list), "Chromecast wallpaper inventory is invalid")
            self.checks.append("Font, place, gallery, phone transfer, backup, system information refresh and wallpaper inventory available")
        else:
            tree = self.open_row("/remoteKeysChoice")
            require(len([n for n in tree.iter("node") if n.get("resource-id") == "android:id/text1"]) == 6,
                    "Sony six-button menu is incomplete")
            self.shot("six-shortcuts")
            self.key("KEYCODE_BACK")
            self.open_row("/personalVideoChoice")
            self.wait_screen("VideoSettingsActivity")
            self.shot("video-settings")
            self.key("KEYCODE_BACK")
            self.checks.append("Sony six-button and local video settings available without changing them")

    def recover(self):
        if not self.pending.exists(): return
        journal = json.loads(self.pending.read_text())
        require(journal["model"] == self.target["model"], "Invalid test recovery journal")
        if "theme" in journal:
            print("Restoring the original theme", flush=True)
            self.choose_library_theme(journal["theme"])
        self.pending.unlink()

    def theme_library(self):
        self.open_row("/personalThemesChoice")
        self.wait_screen("ThemeLibraryActivity")
        return self.tree()

    def choose_library_theme(self, index):
        tree = self.theme_library()
        label = next(n.get("text") for n in tree.iter("node") if n.get("resource-id", "").endswith("/themeActive"))
        active = label.split(" · ", 1)[-1]
        current = int(active.split()[0]) if active.split()[0].isdigit() else 0
        steps = abs(index - current)
        if steps:
            key = "KEYCODE_DPAD_DOWN" if index > current else "KEYCODE_DPAD_UP"
            for _ in range(steps):
                self.key(key)
        tree = self.tree()
        name = next(n.get("text") for n in tree.iter("node") if n.get("resource-id", "").endswith("/themeName"))
        self.key("KEYCODE_DPAD_CENTER")
        self.wait_screen(self.target["home"])
        deadline = time.monotonic() + 15
        expected = name if index else ""
        while time.monotonic() < deadline:
            state = self.state()
            if state["theme"] == expected:
                return name, state
            time.sleep(.2)
        raise RuntimeError("Selected theme did not become active: " + name)

    def check_wallpaper_showcase(self, before):
        if self.name != "chromecast" or before["wallpapers"] == 0:
            return
        profile = json.loads(self.shell("content read --uri content://com.gathin.tvhome.profile/snapshot.json"))
        if not profile["preferences"].get("wallpaper_showcase_enabled", True):
            return
        view = "/idleScreen" if profile["preferences"].get("personal_up_idle") else "/wallpaperShowcase"
        def visible():
            time.sleep(1)
            return any(n.get("resource-id", "").endswith(view) for n in self.tree().iter("node"))
        for exit_key in ("KEYCODE_DPAD_DOWN", "KEYCODE_BACK"):
            self.home()
            self.key("KEYCODE_DPAD_UP")
            self.key("KEYCODE_DPAD_UP")
            require(visible(), "Up from the top bar did not open " + view)
            if exit_key == "KEYCODE_DPAD_DOWN": self.shot("wallpaper-showcase")
            self.key(exit_key)
            require(not visible(), view + " did not close with " + exit_key)
        self.checks.append(view + " opens with extra Up and closes with Down or Back")

    def check_dock_title(self):
        """The big name above the dock shows for a dock app only, not while a top button has the focus."""
        if self.name != "chromecast": return
        def shown():
            time.sleep(.6)
            return any(n.get("resource-id", "").endswith("/heroName") for n in self.tree().iter("node"))
        self.home()
        require(shown(), "Dock app has no name above it")
        self.key("KEYCODE_DPAD_UP")
        require(not shown(), "Dock app name stayed while a top button had the focus")
        self.shot("top-buttons")
        self.key("KEYCODE_DPAD_DOWN")
        require(shown(), "Dock app name did not return")
        self.checks.append("Name above the dock leaves with the focus and returns")

    def check_top_menus(self):
        """Wi-Fi and VPN open a menu, the running-apps screen opens and leaves; nothing in them is pressed."""
        if self.name != "chromecast": return
        for button, name in (("/btnWifi", "wifi-menu"), ("/btnVpn", "vpn-menu"), ("/btnTasks", "running-apps")):
            self.home()
            self.key("KEYCODE_DPAD_UP")
            for _ in range(6):
                if self.selected(self.tree(), button): break
                self.key("KEYCODE_DPAD_RIGHT")
            else: raise RuntimeError("Top button not reachable: " + button)
            self.key("KEYCODE_DPAD_CENTER")
            time.sleep(1.5)
            require(not self.selected(self.tree(), button), "Nothing opened from " + button)
            self.shot(name)
            self.key("KEYCODE_BACK")
            time.sleep(.6)
            require(self.selected(self.tree(), button), "Back did not return to " + button)
        self.checks.append("Wi-Fi menu, VPN menu and running apps open and close")

    def check_header(self):
        """The clock leaves with the page below the dock and comes back with it."""
        if self.name != "chromecast": return
        def clock():
            time.sleep(1)
            return any(n.get("resource-id", "").endswith("/clock") for n in self.tree().iter("node"))
        self.home()
        require(clock(), "Home has no clock")
        self.key("KEYCODE_DPAD_DOWN")
        require(not clock(), "Clock stayed over the apps below the dock")
        self.shot("below-dock")
        self.key("KEYCODE_DPAD_UP")
        require(clock(), "Clock did not return with the dock")
        self.checks.append("Clock and top buttons leave below the dock and return")

    def check_idle_clock(self):
        """Leaves Home alone until its clock opens: a crash there once looped every idle period."""
        if self.name != "chromecast": return
        profile = json.loads(self.shell("content read --uri content://com.gathin.tvhome.profile/snapshot.json"))
        minutes = profile["preferences"].get("home_idle_clock_minutes", profile["theme"].get("home_idle_clock_minutes", 0))
        if not minutes: return
        self.home()
        pid = self.shell("pidof " + PACKAGE).strip()
        deadline = time.monotonic() + minutes * 60 + 20
        def clock(): return any(n.get("resource-id", "").endswith("/idleScreen") for n in self.tree().iter("node"))
        while not clock():
            require(self.shell("pidof " + PACKAGE).strip() == pid, "Home crashed while opening the idle clock")
            require(time.monotonic() < deadline, "Idle clock did not open")
            time.sleep(2)
        time.sleep(5)
        self.shot("idle-clock")
        require(clock() and self.shell("pidof " + PACKAGE).strip() == pid, "Idle clock crashed")
        self.key("KEYCODE_BACK")
        time.sleep(1)
        require(not clock(), "A key did not close the idle clock")
        self.wait_screen(self.target["home"])
        self.checks.append("Idle clock opens over the wallpaper and returns to Home without a crash")

    def check_theme_library(self, before, catalog):
        tree = self.theme_library()
        label = next(n.get("text") for n in tree.iter("node") if n.get("resource-id", "").endswith("/themeActive"))
        active = label.split(" · ", 1)[-1]
        original = int(active.split()[0]) if active.split()[0].isdigit() else 0
        self.shot("theme-library")
        self.key("KEYCODE_BACK")
        self.key("KEYCODE_BACK")
        write_json(self.pending, {"model": self.target["model"], "theme": original})
        try:
            # Cover photo and color-only packs and verify that the last bundled pack is reachable.
            indices = {item["id"]: index for index, item in enumerate(catalog, 1)}
            for index in dict.fromkeys((indices["midnight-glass"], indices["onyx"], len(catalog))):
                entry = catalog[index - 1]
                expected = entry["id"]
                has_photo = entry["count"] > 0
                name, state = self.choose_library_theme(index)
                require(name == expected, "Unexpected theme at catalog index " + str(index))
                require((state["wallpapers"] > 0) == has_photo, "Unexpected wallpaper availability in " + expected)
                require(state["order_fingerprint"] == before["order_fingerprint"], "Theme changed saved App order")
                self.shot("theme-" + expected)
        finally:
            self.recover()
        same_settings(before, self.home())
        self.checks.append("Theme gallery reaches the last pack, applies photo and color-only packs, and restores the prior selection")

    def backup(self):
        backup = ROOT / "backup" / self.output.parent.name / self.name
        backup.mkdir(parents=True, exist_ok=True)
        for filename, command in {
            "packages.txt": "pm list packages", "disabled.txt": "pm list packages -d", "getprop.txt": "getprop",
            "secure.txt": "settings list secure", "global.txt": "settings list global", "system.txt": "settings list system",
            "theme.json": "content read --uri content://com.gathin.tvhome.theme/config.json",
            "package.txt": "dumpsys package " + PACKAGE,
        }.items():
            (backup / filename).write_text(self.shell(command), encoding="utf-8")
        path = installed_apk_path(self.shell("pm path " + PACKAGE))
        self.dev.pull(path, str(backup / "previous.apk"), read_timeout_s=90)
        # App-only external files include current photos/video; VLC/NAS data are outside this directory.
        self.dev.pull("/sdcard/Android/data/" + PACKAGE + "/files", str(backup / "files"), read_timeout_s=180)
        if self.name == "chromecast":
            (backup / "profile.json").write_text(self.shell("content read --uri content://com.gathin.tvhome.profile/snapshot.json"))
        return str(backup.relative_to(ROOT))

    def apk_matches(self, apk):
        path = installed_apk_path(self.shell("pm path " + PACKAGE))
        return self.shell("md5sum " + path).split()[0] == hashlib.md5(apk.read_bytes()).hexdigest()

    def install(self, apk):
        backup = self.backup()
        user = self.shell("am get-current-user")
        require(user.isdecimal(), "Unknown Android user")
        flag = self.shell("settings --user " + user + " get secure accessibility_enabled")
        saved = self.maintenance.components(self.shell("settings --user " + user + " get secure enabled_accessibility_services"))
        remote = "/data/local/tmp/cyt-verified-home.apk"
        try:
            self.dev.push(str(apk), remote, read_timeout_s=90)
            require(self.shell("md5sum " + remote).split()[0] == hashlib.md5(apk.read_bytes()).hexdigest(), "APK upload checksum failed")
            result = self.shell("pm install -r " + remote)
            require(result.strip() == "Success", "TV refused installation: " + result)
        finally: self.shell("rm -f " + remote)
        if saved:
            current = self.maintenance.components(self.shell("settings --user " + user + " get secure enabled_accessibility_services"))
            saved.update(current)
            self.shell(self.maintenance.settings_command(int(user), saved, 1 if flag == "1" else 0))
        self.maintenance.restart(self.dev)
        require(self.apk_matches(apk), "Installed APK is different from the tested build")
        return backup

    def verify(self, catalog):
        self.shell("input keyevent KEYCODE_WAKEUP")
        self.home()
        self.recover()
        before = self.state()
        theme = self.shell("content read --uri content://com.gathin.tvhome.theme/config.json")
        disabled = self.shell("pm list packages -d")
        user = self.shell("am get-current-user")
        helpers = self.maintenance.components(self.shell("settings --user " + user + " get secure enabled_accessibility_services"))
        self.open_settings(through_remote=True)
        self.shot("settings")
        settings = self.tree()
        require(not any(n.get("resource-id", "").endswith("/personalDepthChoice") for n in settings.iter("node")),
                "Retired wallpaper settings still visible")
        self.checks.append("D-pad settings entry available and retired wallpaper settings absent")
        self.feature_menus()
        self.check_wallpaper_showcase(before)
        self.check_dock_title()
        self.check_top_menus()
        self.check_header()
        self.check_idle_clock()
        # Right after an update Android only verifies Home; with the use recorded above it compiles the hot code.
        compiled = self.shell("cmd package compile -m speed -f " + PACKAGE)
        require("Success" in compiled, "TV refused to compile Home: " + compiled)
        if catalog:
            self.check_theme_library(before, catalog)
        else:
            require(not before["theme"], "Pack-free build retained an active theme")
            self.checks.append("Pack-free custom Home available")
        after = self.home()
        same_settings(before, after)
        require(self.shell("content read --uri content://com.gathin.tvhome.theme/config.json") == theme, "Test changed the theme")
        require(self.shell("pm list packages -d") == disabled, "Test changed enabled packages")
        current = self.maintenance.components(self.shell("settings --user " + user + " get secure enabled_accessibility_services"))
        require(helpers.keys() <= current.keys(), "Enabled key helper was removed")
        bound = self.maintenance.bound_services(self.shell("dumpsys activity services " + PACKAGE), int(user))
        require({key for key in helpers if key.startswith(PACKAGE + "/")} <= bound, "Home key helper is not bound")
        self.shot("home-restored")
        self.checks.append("Original settings, order, theme, disabled apps and key helpers preserved")
        return {"status": "passed", "version_code": after["version_code"], "checks": self.checks,
                "theme": after["theme"]}


def worker(name, output, install, theme=None):
    result = {"status": "failed"}
    device = None
    try:
        output.mkdir(parents=True, exist_ok=True)
        device = Device(name, output)
        model = device.shell("getprop ro.product.model")
        sku = device.shell("getprop ro.boot.product.hardware.sku") if "sku" in TARGETS[name] else ""
        check_identity(name, model, sku)
        apk = ROOT / "personal" / TARGETS[name]["project"] / "app/build/outputs/apk/release/app-release.apk"
        require(apk.is_file(), "Build the personal APK before device verification")
        backup = None
        if not device.apk_matches(apk):
            require(install, "Installed APK is stale; rerun with --install to back up and install the tested build")
            backup = device.install(apk)
        require(device.state()["version_code"] == expected_version(name), "Installed version does not match source")
        with ZipFile(apk) as archive:
            catalog = json.loads(archive.read("assets/library/index.json"))
        verified = device.verify(catalog)
        if theme:
            selected = next((i for i, item in enumerate(catalog, 1) if item["id"] == theme), None)
            require(selected is not None, "Theme not found in packaged catalog")
            before = device.state()
            _, applied = device.choose_library_theme(selected)
            require(applied["theme"] == theme, "Requested theme did not apply")
            require(before["order_fingerprint"] == applied["order_fingerprint"], "Theme changed saved App order")
            verified.update(theme=theme, wallpapers=applied["wallpapers"],
                            rotation_minutes=applied["rotation_minutes"], rotation_order=applied["rotation_order"])
            device.shot("selected-theme")
        result = verified
        if backup: result["backup"] = backup
    except Exception as error:
        result["error"] = str(error)
        if error.__context__ is not None: result["earlier_error"] = str(error.__context__)
        if device:
            result["checks_completed"] = device.checks
            result["pending_restore"] = device.pending.exists()
    finally:
        if device: device.dev.close()
        write_json(output / "result.json", result)
    print(name + ": " + result["status"] + (" · " + result.get("error", "") if result.get("error") else ""), flush=True)
    return 0 if result["status"] == "passed" else 1


def command(log, args, env=None, cwd=ROOT):
    print("Running " + log.stem, flush=True)
    with log.open("w") as stream:
        completed = subprocess.run(args, cwd=cwd, env=env, stdout=stream, stderr=subprocess.STDOUT, timeout=1800)
    require(completed.returncode == 0, "Failed " + log.stem + "; see " + str(log))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--device", choices=["all", *TARGETS], default="chromecast")
    parser.add_argument("--config", type=Path, default=ROOT / "work/tv-verification.json")
    parser.add_argument("--offline", action="store_true", help="build and host tests only; no TV contact")
    parser.add_argument("--skip-build", action="store_true", help="reuse local APKs; device checks still require the exact installed APK")
    parser.add_argument("--skip-host-tests", action="store_true", help="skip repository and profile Python tests")
    parser.add_argument("--install", action="store_true", help="back up and install a stale APK before device checks")
    parser.add_argument("--theme", help="apply this bundled theme after device verification")
    parser.add_argument("--worker", choices=TARGETS, help=argparse.SUPPRESS)
    parser.add_argument("--output", type=Path, help=argparse.SUPPRESS)
    args = parser.parse_args()
    if args.worker: return worker(args.worker, args.output, args.install, args.theme)
    selected = list(TARGETS) if args.device == "all" else [args.device]
    stamp = "verification-" + dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    output = ROOT / "work/verification" / stamp
    output.mkdir(parents=True, exist_ok=True)
    config = json.loads(args.config.read_text()) if args.config.exists() else {}
    env = os.environ.copy()
    for key, value in config.get("build_env", {}).items():
        require(key in {"JAVA_HOME", "ANDROID_HOME"}, "Unsupported build environment setting")
        env[key] = value
    report = {"status": "failed", "devices_requested": selected, "hardware": "not run" if args.offline else {}, "output": str(output.relative_to(ROOT))}
    try:
        if not args.skip_host_tests:
            command(output / "repository-tests.log", [sys.executable, "personal/verification/repository_tests.py"], env)
            for name, directory, pattern in [("profile-tests", "personal/device-profiles", "test_*.py"), ("verification-tests", "personal/verification", "test_*.py")]:
                command(output / (name + ".log"), [sys.executable, "-m", "unittest", "discover", "-s", directory, "-p", pattern, "-v"], env)
            report["host_tests"] = "passed"
        else: report["host_tests"] = "not run"
        report["builds"] = {}
        for name in selected:
            project = ROOT / "personal" / TARGETS[name]["project"]
            if not args.skip_build:
                command(output / (name + "-build.log"), [str(project / "gradlew"), "--no-daemon", "--no-watch-fs", "--max-workers=2", "testReleaseUnitTest", "lintRelease", "assembleRelease", "--console=plain"], env, project)
                report["builds"][name] = "passed"
            else: report["builds"][name] = "not run"
        if not args.offline:
            for name in selected:
                entry = configured_device(config, name)
                binary = config.get("adb") or env.get("TV_ADB_BINARY") or shutil.which("adb") or "/opt/homebrew/share/android-commandlinetools/platform-tools/adb"
                mdns = subprocess.run([binary, "mdns", "services"], capture_output=True, text=True, timeout=15).stdout if entry.get("mdns_name") else ""
                endpoint = resolve_endpoint(entry, mdns)
                connected = subprocess.run([binary, "connect", endpoint], capture_output=True, text=True, timeout=20)
                require(connected.returncode == 0, "Could not connect to " + name + "; check Wireless debugging")
                device_env = env.copy()
                device_env.update(TV_HOST=endpoint, TV_ADB_BINARY=binary)
                device_env.pop("TV_PORT", None)
                child = [sys.executable, "-I", str(Path(__file__).resolve()), "--worker", name, "--output", str(output / name)]
                if args.install: child.append("--install")
                if args.theme: child.extend(["--theme", args.theme])
                try: command(output / (name + "-device.log"), child, device_env)
                except RuntimeError:
                    report["hardware"][name] = json.loads((output / name / "result.json").read_text()) if (output / name / "result.json").exists() else {"status": "failed", "error": "Worker failed; see device log"}
                else: report["hardware"][name] = json.loads((output / name / "result.json").read_text())
            require(all(item["status"] == "passed" for item in report["hardware"].values()), "Device verification failed")
        report["status"] = "passed"
    except Exception as error:
        report["error"] = str(error)
    finally:
        write_json(output / "result.json", report)
        (ROOT / "work/verification-latest.txt").write_text(str(output.relative_to(ROOT)) + "\n")
    print("Result " + report["status"] + " · " + str(output / "result.json"), flush=True)
    if report.get("error"): print(report["error"], file=sys.stderr)
    return 0 if report["status"] == "passed" else 1


if __name__ == "__main__":
    raise SystemExit(main())

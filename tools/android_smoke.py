"""Exercise a fresh offline install on a disposable Android emulator."""
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.atb00ker.stargazer"
DUMP = "/data/local/tmp/stargazer-window.xml"


def adb(*arguments):
    return subprocess.check_output(["adb", "-e", *arguments], text=True, timeout=35).strip()


def find(label, tap=False, view_class=None):
    for _ in range(5):
        adb("shell", "uiautomator", "dump", DUMP)
        tree = ET.fromstring(adb("exec-out", "cat", DUMP))
        for node in tree.iter("node"):
            if view_class and node.get("class") != view_class:
                continue
            if any(label.casefold() in node.get(attribute, "").casefold() for attribute in ("text", "content-desc")):
                if tap:
                    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                return node
        time.sleep(0.5)
    raise AssertionError(f"Missing screen text: {label}")


def back():
    adb("shell", "input", "keyevent", "4")


def check_disabled_location(button):
    if int(adb("shell", "getprop", "ro.build.version.sdk")) < 30:
        return
    old = adb("shell", "cmd", "location", "is-location-enabled")
    if old not in {"true", "false"}:
        raise AssertionError(f"Unexpected Android location state: {old}")
    try:
        adb("shell", "cmd", "location", "set-location-enabled", "false")
        find("Choose Location", tap=True, view_class=button)
        find("Turn On Device Location", tap=True, view_class=button)
        for _ in range(5):
            activities = adb("shell", "dumpsys", "activity", "activities")
            if any("com.android.settings" in line for line in activities.splitlines()
                   if "ResumedActivity" in line):
                break
            time.sleep(0.5)
        else:
            raise AssertionError("The system Location Settings screen did not open")
        back()
        find("Turn On Device Location", view_class=button)
        find("Close", tap=True, view_class=button)
    finally:
        adb("shell", "cmd", "location", "set-location-enabled", old)


def main(apk):
    if adb("shell", "getprop", "sys.boot_completed") != "1":
        raise RuntimeError("Wait for the disposable emulator to finish booting")
    adb("shell", "svc", "wifi", "disable")
    adb("shell", "svc", "data", "disable")
    adb("install", "-r", apk)
    adb("shell", "pm", "clear", PACKAGE)
    adb("shell", "input", "keyevent", "82")
    startup = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    if "Status: ok" not in startup:
        raise AssertionError(startup)
    print(startup)
    button = "android.widget.Button"
    assert find("Open Camera", view_class=button).get("enabled") == "false"
    find("Field Guide", tap=True, view_class=button)
    find("Find a constellation or star")
    back()
    check_disabled_location(button)
    find("Choose Location", tap=True, view_class=button)
    find("Search for a city", tap=True)
    adb("shell", "input", "text", "Tokyo")
    find("Tokyo,", tap=True)
    find("Tokyo,")
    assert find("Open Camera", view_class=button).get("enabled") == "false"
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA")
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    assert find("Open Camera", view_class=button).get("enabled") == "true"
    find("Open Camera", tap=True, view_class=button)
    find("AR off")
    find("Location", tap=True, view_class=button)
    find("Tokyo,")
    find("Enter Coordinates Manually", tap=True)
    find("Latitude")
    find("Longitude")
    find("Back", tap=True)
    find("Close", tap=True)
    find("AR off", tap=True)
    find("AR on")
    find("Field guide", tap=True)
    find("Find a constellation or star", tap=True)
    adb("shell", "input", "text", "Orion")
    find("Orion", tap=True, view_class="android.widget.TextView")
    find("Line figure of Orion")
    find("Chapter and Stories ↓", tap=True, view_class=button)
    story_table = Path(__file__).resolve().parents[1] / "app/src/main/assets/stories.tsv"
    chapter = next(row.split("\t") for row in story_table.read_text(encoding="utf-8").splitlines()
                   if row.startswith("Ori\tchapter\t"))
    title = chapter[2]
    sections = [part[3:] for part in chapter[3].split(r"\n\n") if part.startswith("## ")]
    find(title, tap=True)
    find("Play Story", tap=True, view_class=button)
    find("Pause Story", tap=True, view_class=button)
    find("Resume Story", view_class=button)
    find("Contents", tap=True, view_class=button)
    find(sections[-2], tap=True)
    find(sections[-2])
    back()
    find(title, tap=True)
    find(sections[-2])
    back()
    find(title)
    back()
    find("Orion", view_class="android.widget.TextView")
    back()
    find("AR on")
    back()
    find("Open Camera", view_class=button)
    permissions = adb("shell", "dumpsys", "package", PACKAGE)
    if "android.permission.INTERNET" in permissions:
        raise AssertionError("The installed APK requests Internet permission")
    print("Offline setup, camera readiness, city selection, toggle, search and article passed.")


if __name__ == "__main__":
    main(sys.argv[1])

"""Exercise a fresh offline install on a disposable Android emulator."""
import argparse
from contextlib import contextmanager
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.atb00ker.stargazer"
DUMP = "/data/local/tmp/stargazer-window.xml"
ACTIVITY = PACKAGE + "/.MainActivity"


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def adb(*arguments):
    return subprocess.check_output(["adb", "-e", *arguments], text=True, timeout=35).strip()


def find(label, tap=False, view_class=None):
    for _ in range(5):
        if DUMP not in adb("shell", "uiautomator", "dump", DUMP):
            continue
        tree = ET.fromstring(adb("exec-out", "cat", DUMP))
        for node in tree.iter("node"):
            if view_class and node.get("class") != view_class:
                continue
            if any(label.casefold() in node.get(attribute, "").casefold() for attribute in ("text", "content-desc")):
                if tap:
                    left, top, right, bottom = bounds(node)
                    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                return node
        time.sleep(0.5)
    raise AssertionError(f"Missing screen text: {label}")


def back():
    adb("shell", "input", "keyevent", "4")


def timestamp(label):
    seconds = 0
    for unit in find(label).get("text").split(":"):
        seconds = seconds * 60 + int(unit)
    return seconds


def seek_position(slider, fraction):
    left, top, right, bottom = bounds(slider)
    return str(round(left + fraction * (right - left))), str((top + bottom) // 2)


def check_narration(button):
    play = find("Play Story", view_class=button)
    slider = find("Narration Position", view_class="android.widget.SeekBar")
    assert slider.get("enabled") == "true"
    assert not play.get("text"), "Playback should use an accessible icon"
    assert abs(sum(bounds(play)[::2]) - sum(bounds(slider)[::2])) <= 4, "Playback is off center"
    duration = timestamp("Recording Duration")
    assert duration > 60
    adb("shell", "input", "tap", *seek_position(slider, 0.26))
    before_play = timestamp("Elapsed Time")
    assert 0.17 < before_play / duration < 0.36
    find("Play Story", tap=True, view_class=button)
    find("Pause Story", view_class=button)
    assert timestamp("Elapsed Time") >= before_play - 1
    adb("shell", "input", "swipe", *seek_position(slider, 0.27), *seek_position(slider, 0.53), "600")
    left, top, right, bottom = bounds(play)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    find("Resume Story", view_class=button)
    assert 0.44 < timestamp("Elapsed Time") / duration < 0.65
    adb("shell", "input", "swipe", *seek_position(slider, 0.54), *seek_position(slider, 0.74), "600")
    assert 0.65 < timestamp("Elapsed Time") / duration < 0.84


@contextmanager
def device_location(enabled, sdk):
    if sdk >= 31:
        old = adb("shell", "cmd", "location", "is-location-enabled")
        command = ("shell", "cmd", "location", "set-location-enabled")
        mode = "true" if enabled else "false"
    else:
        old = adb("shell", "settings", "get", "secure", "location_mode")
        command = ("shell", "settings", "put", "secure", "location_mode")
        mode = "3" if enabled else "0"
    if old not in {"true", "false", "0", "1", "2", "3"}:
        raise AssertionError(f"Unexpected Android location state: {old}")
    adb(*command, mode)
    try:
        yield
    finally:
        adb(*command, old)


def check_disabled_location(button, sdk):
    if sdk < 30:
        return
    with device_location(False, sdk):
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


def check_gps_handoff(probe_apk, sdk):
    with device_location(True, sdk):
        adb("shell", "pm", "clear", PACKAGE)
        adb("install", "--no-streaming", "-r", probe_apk)
        for permission in ("CAMERA", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION"):
            adb("shell", "pm", "grant", PACKAGE, "android.permission." + permission)
        adb("shell", "appops", "set", PACKAGE, "android:mock_location", "allow")
        try:
            result = adb("shell", "am", "instrument", "-w", "-r", f"{PACKAGE}.test/{PACKAGE}.GpsHandoffProbe")
            if "INSTRUMENTATION_CODE: -1" not in result:
                raise AssertionError(result)
            print(result)
        finally:
            adb("shell", "appops", "set", PACKAGE, "android:mock_location", "default")


def main(apk, gps_probe_apk=None):
    if adb("shell", "getprop", "sys.boot_completed") != "1":
        raise RuntimeError("Wait for the disposable emulator to finish booting")
    adb("shell", "svc", "wifi", "disable")
    adb("shell", "svc", "data", "disable")
    adb("install", "--no-streaming", "-r", apk)
    adb("shell", "pm", "clear", PACKAGE)
    adb("shell", "input", "keyevent", "82")
    startup = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    if "Status: ok" not in startup:
        raise AssertionError(startup)
    print(startup)
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk"))
    button = "android.widget.Button"
    find("Allow Camera", view_class=button)
    find("Field Guide", tap=True, view_class=button)
    find("Find a constellation or star")
    back()
    check_disabled_location(button, sdk)
    find("Choose Location", tap=True, view_class=button)
    find("Search for a city", tap=True)
    adb("shell", "input", "text", "Tokyo")
    find("Tokyo,", tap=True)
    find("Tokyo,")
    find("Allow Camera", tap=True, view_class=button)
    if sdk >= 29:
        find("While using the app", tap=True)
    else:
        find("Allow", tap=True, view_class=button)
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
    check_narration(button)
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
    adb("shell", "input", "keyevent", "3")
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("Open Camera", view_class=button)
    permissions = adb("shell", "dumpsys", "package", PACKAGE)
    if "android.permission.INTERNET" in permissions:
        raise AssertionError("The installed APK requests Internet permission")
    if gps_probe_apk:
        check_gps_handoff(gps_probe_apk, sdk)
    print("Offline setup, automatic camera entry, guide navigation and narration scrubbing passed.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--gps-probe", help="Test APK built with assembleDebugAndroidTest")
    arguments = parser.parse_args()
    main(arguments.apk, arguments.gps_probe)

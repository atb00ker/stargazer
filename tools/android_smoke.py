"""Exercise a fresh install on a disposable Android emulator."""
import argparse
from contextlib import contextmanager
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.atb00ker.stargazer"
DUMP = "/data/local/tmp/stargazer-window.xml"
ACTIVITY = PACKAGE + "/" + PACKAGE + ".MainActivity"


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def adb(*arguments):
    return subprocess.check_output(["adb", "-e", *arguments], text=True, timeout=35).strip()


def window():
    if DUMP not in adb("shell", "uiautomator", "dump", DUMP):
        return None
    return ET.fromstring(adb("exec-out", "cat", DUMP))


def find(label, tap=False, view_class=None, scroll=False, attempts=5):
    for _ in range(attempts):
        tree = window()
        if tree is None:
            continue
        for node in tree.iter("node"):
            if view_class and node.get("class") != view_class:
                continue
            if any(label.casefold().replace("’", "'") in node.get(attribute, "").casefold().replace("’", "'")
                   for attribute in ("text", "content-desc")):
                if tap:
                    left, top, right, bottom = bounds(node)
                    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                return node
        if scroll:
            article = next(tree.iterfind('.//node[@class="android.widget.ScrollView"]'), None)
            if article is not None:
                left, top, right, bottom = bounds(article)
                x = str((left + right) // 2)
                height = bottom - top
                adb("shell", "input", "swipe", x, str(top + height * 4 // 5),
                    x, str(top + height // 5), "350")
        time.sleep(0.5)
    raise AssertionError(f"Missing screen text: {label}")


def back():
    adb("shell", "input", "keyevent", "4")


def check_camera_controls(button):
    labels = ("AR On", "Align Moon", "Settings", "Hide Camera Controls")
    positions = [bounds(find(label, view_class=button)) for label in labels]
    assert all(rect[1::2] == positions[0][1::2] for rect in positions), "Camera controls are not in one row"
    assert all(left[2] < right[0] for left, right in zip(positions, positions[1:])), "Camera buttons touch"
    find("Hide Camera Controls", tap=True, view_class=button)
    reveal = find("Show Camera Controls")
    tree = window()
    assert tree is not None
    assert not any(node.get("text") in labels or node.get("content-desc") in labels
                   for node in tree.iter("node")), "Camera controls are still visible"
    left, top, right, bottom = bounds(reveal)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    find("Align Moon", view_class=button)
    find("Hide Camera Controls", tap=True, view_class=button)
    find("Show Camera Controls")
    back()
    find("AR On", view_class=button)
    print("Camera controls passed spacing, tap-to-reveal and Back checks.")


def timestamp(label):
    seconds = 0
    for unit in find(label).get("text").split(":"):
        seconds = seconds * 60 + int(unit)
    return seconds


def seek_position(slider, fraction):
    left, top, right, bottom = bounds(slider)
    return str(round(left + fraction * (right - left))), str((top + bottom) // 2)


def check_background_narration(button, title):
    before = timestamp("Elapsed Time")
    adb("shell", "input", "keyevent", "223")  # KEYCODE_SLEEP
    try:
        time.sleep(5)
        assert "mWakefulness=Asleep" in adb("shell", "dumpsys", "power"), "Screen did not go to sleep"
        service = adb("shell", "dumpsys", "activity", "services", PACKAGE)
        assert "NarrationService" in service and "isForeground=true" in service
    finally:
        adb("shell", "input", "keyevent", "224")  # KEYCODE_WAKEUP
        adb("shell", "wm", "dismiss-keyguard")
    find("Pause Story", view_class=button)
    after_lock = timestamp("Elapsed Time")
    assert after_lock >= before + 4, "Narration did not advance with the screen off"
    adb("shell", "input", "keyevent", "3")
    time.sleep(5)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("Pause Story", view_class=button)
    after_home = timestamp("Elapsed Time")
    assert after_home >= after_lock + 4, "Narration did not advance on Home"
    back()
    time.sleep(5)
    find(title, tap=True, scroll=True)
    find("Pause Story", view_class=button)
    assert timestamp("Elapsed Time") >= after_home + 4, "Leaving the story stopped narration"
    adb("shell", "cmd", "media_session", "dispatch", "pause")
    find("Resume Story", view_class=button)
    service = adb("shell", "dumpsys", "activity", "services", PACKAGE)
    assert "isForeground=true" not in service, "Paused narration left the foreground service running"


def check_narration(button, title, streaming=False, retry=False):
    if retry:
        adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
        try:
            find("Play Story", tap=True, view_class=button)
            find("Retry Narration", view_class=button, attempts=17)
            find("You can continue reading")
        finally:
            adb("shell", "cmd", "connectivity", "airplane-mode", "disable")
            adb("shell", "svc", "wifi", "enable")
            adb("shell", "svc", "data", "enable")
        wait_for_network()
        find("Retry Narration", tap=True, view_class=button)
    elif streaming:
        find("Play Story", tap=True, view_class=button)
    play = find("Pause Story" if streaming else "Play Story", view_class=button,
                attempts=12 if streaming else 5)
    slider = find("Narration Position", view_class="android.widget.SeekBar")
    assert slider.get("enabled") == "true"
    assert not play.get("text"), "Playback should use an accessible icon"
    assert abs(sum(bounds(play)[::2]) - sum(bounds(slider)[::2])) <= 4, "Playback is off center"
    duration = timestamp("Recording Duration")
    assert duration > 60
    if not streaming:
        adb("shell", "input", "tap", *seek_position(slider, 0.26))
        before_play = timestamp("Elapsed Time")
        assert 0.17 < before_play / duration < 0.36
        find("Resume Story", tap=True, view_class=button)
        find("Pause Story", view_class=button)
        assert timestamp("Elapsed Time") >= before_play - 1
    adb("shell", "input", "swipe", *seek_position(slider, 0.27), *seek_position(slider, 0.53), "600")
    left, top, right, bottom = bounds(play)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    find("Resume Story", view_class=button)
    assert 0.44 < timestamp("Elapsed Time") / duration < 0.65
    adb("shell", "input", "swipe", *seek_position(slider, 0.54), *seek_position(slider, 0.74), "600")
    assert 0.65 < timestamp("Elapsed Time") / duration < 0.84
    find("Resume Story", tap=True, view_class=button)
    find("Pause Story", view_class=button)
    check_background_narration(button, title)


def wait_for_network():
    for _ in range(25):
        state = adb("shell", "dumpsys", "connectivity")
        for line in state.splitlines():
            if "NetworkAgentInfo" in line and "INTERNET" in line and "VALIDATED" in line:
                return
        time.sleep(1)
    raise AssertionError("The emulator has no validated Internet connection")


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
        with device_location(True, sdk):
            back()
            find("Don't allow", tap=True)
            find("Location access is off")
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


def main(apk, gps_probe_apk=None, streaming=False, retry=False):
    global PACKAGE, ACTIVITY
    if streaming:
        PACKAGE += ".streaming"
        ACTIVITY = PACKAGE + "/io.github.atb00ker.stargazer.MainActivity"
    if adb("shell", "getprop", "sys.boot_completed") != "1":
        raise RuntimeError("Wait for the disposable emulator to finish booting")
    if streaming:
        adb("shell", "svc", "wifi", "enable")
        adb("shell", "svc", "data", "enable")
        wait_for_network()
    else:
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
    find("Settings", tap=True, view_class=button)
    assert find("Automatic Sky Tracking").get("checked") == "false"
    find("Location", tap=True, view_class=button)
    find("Tokyo,")
    find("Enter Coordinates Manually", tap=True)
    find("Latitude")
    find("Longitude")
    find("Back", tap=True)
    find("Close", tap=True)
    find("AR off", tap=True)
    find("AR on")
    check_camera_controls(button)
    find("Settings", tap=True, view_class=button)
    find("Automatic Sky Tracking", tap=True)
    back()
    time.sleep(2)
    find("AR On", tap=True, view_class=button)
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("AR Off", tap=True, view_class=button)
    find("Settings", tap=True, view_class=button)
    assert find("Automatic Sky Tracking", tap=True).get("checked") == "true"
    assert find("Automatic Sky Tracking").get("checked") == "false"
    find("Field guide", tap=True)
    find("Find a constellation or star", tap=True)
    adb("shell", "input", "text", "Orion")
    find("Orion", tap=True, view_class="android.widget.TextView")
    find("Line figure of Orion")
    story_table = Path(__file__).resolve().parents[1] / "app/src/main/assets/stories.tsv"
    stories = [row.split("\t") for row in story_table.read_text(encoding="utf-8").splitlines()
               if row.startswith("Ori\t")]
    chapter = next(story for story in stories if story[1] == "chapter")
    companion = next(story[2] for story in stories if story[1] != "chapter")
    title = chapter[2]
    sections = [part[3:] for part in chapter[3].split(r"\n\n") if part.startswith("## ")]
    find(title, tap=True, scroll=True)
    check_narration(button, title, streaming, retry)
    find("Contents", tap=True, view_class=button)
    find(sections[-2], tap=True)
    find(sections[-2])
    back()
    find(title, tap=True)
    find(sections[-2])
    back()
    find(companion, tap=True, scroll=True)
    find(companion)
    back()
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
    if ("android.permission.INTERNET" in permissions) != streaming:
        raise AssertionError("The APK has an unexpected Internet permission for its edition")
    if gps_probe_apk:
        check_gps_handoff(gps_probe_apk, sdk)
    print("Setup, automatic camera entry, guide navigation and narration scrubbing passed.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--gps-probe", help="Test APK built for the same edition")
    parser.add_argument("--streaming", action="store_true", help="Exercise playback over GitHub")
    parser.add_argument("--retry", action="store_true", help="Exercise playback recovery after airplane mode")
    arguments = parser.parse_args()
    if arguments.retry and not arguments.streaming:
        parser.error("--retry requires --streaming")
    main(arguments.apk, arguments.gps_probe, arguments.streaming, arguments.retry)

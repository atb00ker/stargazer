"""Exercise a fresh install on a disposable Android emulator."""
import argparse
from contextlib import contextmanager
import math
import os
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
    try:
        if DUMP not in adb("shell", "uiautomator", "dump", DUMP):
            return None
    except subprocess.CalledProcessError as error:
        if error.returncode != 137:
            raise
        print("Android killed the screen reader. Reading the screen again.")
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


def picture(name):
    """Keep a screenshot when a folder for them is given, because asserts cannot judge a drawing."""
    folder = os.environ.get("SCREENSHOTS")
    if folder:
        Path(folder).mkdir(parents=True, exist_ok=True)
        (Path(folder) / f"{name}.png").write_bytes(
            subprocess.check_output(["adb", "-e", "exec-out", "screencap", "-p"], timeout=35))


def check_night_mode(button):
    picture("camera")
    find("Turn On Night Mode", tap=True, view_class=button)
    find("Turn Off Night Mode", view_class=button)
    picture("night")
    find("Menu", tap=True, view_class=button)
    find("Automatic Sky Tracking")
    picture("night-menu")
    back()
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("Turn Off Night Mode", tap=True, view_class=button)
    find("Turn On Night Mode", view_class=button)
    print("Night mode passed switching and restart.")


def back():
    adb("shell", "input", "keyevent", "4")


def check_camera_controls(button):
    labels = ("AR On", "Switch to VR", "Menu", "Hide Camera Controls")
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
    find("Menu", view_class=button)
    find("Hide Camera Controls", tap=True, view_class=button)
    find("Show Camera Controls")
    back()
    find("AR On", view_class=button)
    print("Camera controls passed spacing, tap-to-reveal and Back checks.")


def audit(screen):
    """Every enabled control needs a spoken label and a 48 dp touch target."""
    tree = None
    while tree is None:
        tree = window()
    density = int(re.findall(r"\d+", adb("shell", "wm", "density"))[-1])
    minimum = 48 * density // 160 - 1
    parents = {child: parent for parent in tree.iter() for child in parent}
    checked = 0
    for node in tree.iter("node"):
        if node.get("clickable") != "true" or node.get("enabled") != "true" or node.get("package") != PACKAGE:
            continue
        label = next((part.get(attribute) for part in node.iter("node") for attribute in ("content-desc", "text")
                      if part.get(attribute)), "")
        assert label, f"Unlabelled control on {screen}: {ET.tostring(node)[:300]}"
        left, top, right, bottom = bounds(node)
        assert right - left >= minimum, f"Narrow control on {screen}: {label}"
        # Android 8 leaves the hidden navigation bar out of the screen that it reports.
        clipped = bottom == bounds(tree.find("node"))[3]
        parent = parents.get(node)
        while parent is not None and parent.get("bounds"):
            if parent.get("scrollable") == "true":
                clipped = clipped or top <= bounds(parent)[1] or bottom >= bounds(parent)[3]
            parent = parents.get(parent)
        assert clipped or bottom - top >= minimum, f"Short control on {screen}: {label}"
        checked += 1
    assert checked, f"No controls found on {screen}"
    print(f"{screen}: {checked} controls have labels and 48 dp targets.")


def camera_events(kind):
    return sum(re.search(rf"\b{kind} device", line) is not None and PACKAGE in line
               for line in adb("shell", "dumpsys", "media.camera").splitlines())


def toggle_ar(button, times):
    """Start and end with AR off. The camera must stay connected throughout."""
    before = camera_events("CONNECT")
    assert before, "The camera service did not record this app"
    for _ in range(times):
        find("AR Off", tap=True, view_class=button)
        find("AR On", tap=True, view_class=button)
    find("AR Off", view_class=button)
    assert camera_events("CONNECT") == before, "Switching AR reopened the camera"


def aim(heading, altitude):
    """Hold the virtual phone upright and point its rear camera, in degrees east of north and above the horizon."""
    turn, climb = math.radians(heading), math.radians(altitude)
    north, down = 30, 35  # Microtesla, close to the field in Tokyo.
    field = (-math.sin(turn) * north, -math.cos(turn) * math.sin(climb) * north - math.cos(climb) * down,
             -math.cos(turn) * math.cos(climb) * north + math.sin(climb) * down)
    weight = (0, 9.81 * math.cos(climb), -9.81 * math.sin(climb))
    adb("emu", "sensor", "set", "acceleration", ":".join(f"{part:.3f}" for part in weight))
    adb("emu", "sensor", "set", "magnetic-field", ":".join(f"{part:.3f}" for part in field))


def check_tour(button):
    """Follow the spoken directions until the tour introduces its first stop."""
    aim(180, 40)
    find("Menu", tap=True, view_class=button)
    picture("menu")
    find("Tours", tap=True, view_class=button)
    find("Everything here is above the horizon")
    audit("Tours")
    picture("tours")
    find("Tonight", tap=True, view_class=button)
    find("End Tour", view_class=button)
    audit("Tour stop")
    picture("tour-search")
    heading, altitude, turn, climb, last = 180, 40, 40, 20, ""
    for _ in range(25):
        time.sleep(3)
        shown = texts()
        if not shown:
            continue
        guidance = next((text for text in shown
                         if re.fullmatch(r"(Turn|Look|Almost|Hold|Finding)[^.]{0,30}[.…]", text)), None)
        if guidance is None:
            break
        lowered = guidance.lower()
        if last and ("right" in last) != ("right" in lowered):
            turn = max(6, turn / 2)
        if last and ("up" in last) != ("up" in lowered):
            climb = max(4, climb / 2)
        heading += turn if "right" in lowered or "around" in lowered else -turn if "left" in lowered else 0
        altitude += climb if "look up" in lowered else -climb if "look down" in lowered else 0
        altitude = max(-20, min(85, altitude))
        aim(heading, altitude)
        last = lowered
    else:
        raise AssertionError(f"The tour never arrived. It last said: {last}")
    picture("tour-arrived")
    find("Next", tap=True, view_class=button)
    find("Previous", view_class=button)
    find("End Tour", tap=True, view_class=button)
    find("Menu", view_class=button)
    print(f"Tour arrived facing {heading:.0f} degrees and {altitude:.0f} degrees up.")


def check_drawn_sky(button):
    """The drawn sky needs no camera, follows the phone and survives a restart."""
    find("Switch to VR", tap=True, view_class=button)
    find("Switch to Camera", view_class=button)
    for name, heading in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        aim(heading, 30)
        find("Pointing ")
        time.sleep(4)
        print("Drawn sky:", find("Pointing ").get("content-desc"))
        picture("drawn-" + name)
    memory = re.search(r"TOTAL(?: PSS:)? +(\d+)", adb("shell", "dumpsys", "meminfo", PACKAGE))
    print("Drawn sky memory:", f"{int(memory[1]) / 1024:.0f} MiB" if memory else "not reported")
    assert camera_events("DISCONNECT") == camera_events("CONNECT"), "The drawn sky kept the camera open"
    audit("Drawn sky")
    check_tour(button)
    find("Menu", tap=True, view_class=button)
    assert find("Constellation Figures").get("checked") == "true"
    back()
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("Switch to Camera", tap=True, view_class=button)
    find("AR Off", view_class=button)
    print("Drawn sky passed switching, turning and restart.")


def check_camera_lifecycle(button):
    toggle_ar(button, 4)
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    try:
        for rotation in ("1", "3", "0"):
            adb("shell", "settings", "put", "system", "user_rotation", rotation)
            time.sleep(2)
            left, top, right, bottom = bounds(find("Menu", view_class=button))
            screen = bounds(window().find("node"))
            assert (screen[2] > screen[3]) == (rotation != "0"), "The screen did not rotate"
            assert right <= screen[2] and bottom <= screen[3], "Rotation pushed the controls off screen"
    finally:
        adb("shell", "settings", "put", "system", "user_rotation", "0")
    adb("shell", "input", "keyevent", "223")
    try:
        time.sleep(3)
        assert camera_events("DISCONNECT") == camera_events("CONNECT"), "The camera stayed open on a locked phone"
    finally:
        adb("shell", "input", "keyevent", "224")
        adb("shell", "wm", "dismiss-keyguard")
    find("AR Off", view_class=button)
    adb("shell", "pm", "revoke", PACKAGE, "android.permission.CAMERA")
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("Allow Camera", view_class=button)
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA")
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("AR Off", view_class=button)
    print("Camera passed AR switching, rotation, lock and permission removal.")


def check_large_text(button):
    adb("shell", "settings", "put", "system", "font_scale", "1.3")
    try:
        adb("shell", "am", "force-stop", PACKAGE)
        adb("shell", "am", "start", "-W", "-n", ACTIVITY)
        find("AR Off", view_class=button)
        audit("Camera with large text")
        find("Menu", tap=True, view_class=button)
        find("Automatic Sky Tracking")
        audit("Menu with large text")
        find("Field Guide", tap=True)
        find("Find a constellation or star")
        audit("Field Guide with large text")
    finally:
        adb("shell", "settings", "put", "system", "font_scale", "1.0")


def texts():
    tree = window()
    return [] if tree is None else [node.get("text") for node in tree.iter("node") if node.get("text")]


def check_sky_taps(button):
    """Hold the virtual phone upright, so the upper half of the screen looks at the sky."""
    adb("emu", "sensor", "set", "acceleration", "0:9.81:0")
    adb("emu", "sensor", "set", "magnetic-field", "0:-40:-30")
    find("AR Off", tap=True, view_class=button)
    time.sleep(4)
    print("Sky status:", texts())
    find("Pointing ")
    picture("sky")
    _, _, width, height = bounds(window().find("node"))
    found = None
    for x, y in ((x, y) for y in range(20, 46, 5) for x in range(15, 90, 14)):
        adb("shell", "input", "tap", str(width * x // 100), str(height * y // 100))
        shown = texts()
        if "Identify" in shown:
            back()
        elif "Read Entry" in shown:
            found = shown[shown.index("Read Entry") - 2]
            break
    assert found, "No star or constellation could be selected"
    audit("Selected object")
    adb("emu", "sensor", "set", "magnetic-field", "15:-40:-26")
    time.sleep(2)
    assert found in texts(), "Turning the phone changed the selection"
    find("Read Entry", tap=True, view_class=button)
    assert find(found) is not None
    find("Back", tap=True, view_class=button)
    find("AR On", tap=True, view_class=button)
    find("AR Off", view_class=button)
    assert "Read Entry" not in texts(), "A selection stayed on screen with AR off"
    find("AR Off", tap=True, view_class=button)
    adb("emu", "sensor", "set", "acceleration", "0:0:9.81")
    adb("emu", "sensor", "set", "magnetic-field", "0:20:-40")
    time.sleep(4)
    adb("shell", "input", "tap", str(width // 2), str(height * 35 // 100))
    assert "Read Entry" not in texts(), "The ground was selectable"
    find("AR On", tap=True, view_class=button)
    print(f"Sky taps passed. Selected {found}, turned, read its entry and returned.")


def report_startup(apk):
    times = []
    for _ in range(5):
        adb("shell", "am", "force-stop", PACKAGE)
        time.sleep(1)
        launch = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
        times.append(int(re.search(r"TotalTime: (\d+)", launch)[1]))
    size = Path(apk).stat().st_size / 1_000_000
    print(f"APK {size:.1f} MB. Cold start on this emulator: median {sorted(times)[2]} ms of {times}.")


def timestamp(label):
    seconds = 0
    for unit in find(label).get("text").split(":"):
        seconds = seconds * 60 + int(unit)
    return seconds


def seek_position(slider, fraction):
    left, top, right, bottom = bounds(slider)
    return str(round(left + fraction * (right - left))), str((top + bottom) // 2)


def wait_for_playback():
    for _ in range(20):
        if re.search(r"PlaybackState \{state=(PLAYING\()?3", adb("shell", "dumpsys", "media_session")):
            return
        time.sleep(0.5)
    raise AssertionError("The story is not playing")


def check_playing(button):
    """Check that a story plays, then return its elapsed time and let it continue."""
    wait_for_playback()
    # The screen can only be read reliably while the slider is still.
    adb("shell", "input", "keyevent", "127")  # KEYCODE_MEDIA_PAUSE
    find("Resume Story", view_class=button)
    elapsed = timestamp("Elapsed Time")
    find("Resume Story", tap=True, view_class=button)
    wait_for_playback()
    return elapsed


def check_background_narration(button, title):
    before = check_playing(button)
    adb("shell", "input", "keyevent", "223")  # KEYCODE_SLEEP
    try:
        time.sleep(5)
        assert "mWakefulness=Asleep" in adb("shell", "dumpsys", "power"), "Screen did not go to sleep"
        service = adb("shell", "dumpsys", "activity", "services", PACKAGE)
        assert "NarrationService" in service and "isForeground=true" in service
    finally:
        adb("shell", "input", "keyevent", "224")  # KEYCODE_WAKEUP
        adb("shell", "wm", "dismiss-keyguard")
    after_lock = check_playing(button)
    assert after_lock >= before + 4, "Narration did not advance with the screen off"
    adb("shell", "input", "keyevent", "3")
    time.sleep(5)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    after_home = check_playing(button)
    assert after_home >= after_lock + 4, "Narration did not advance on Home"
    back()
    time.sleep(5)
    find(title, tap=True, scroll=True)
    assert check_playing(button) >= after_home + 4, "Leaving the story stopped narration"
    adb("shell", "input", "keyevent", "127")  # KEYCODE_MEDIA_PAUSE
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
        assert check_playing(button) >= before_play - 1
    adb("shell", "input", "swipe", *seek_position(slider, 0.27), *seek_position(slider, 0.53), "600")
    left, top, right, bottom = bounds(play)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    find("Resume Story", view_class=button)
    assert 0.44 < timestamp("Elapsed Time") / duration < 0.65
    adb("shell", "input", "swipe", *seek_position(slider, 0.54), *seek_position(slider, 0.74), "600")
    assert 0.65 < timestamp("Elapsed Time") / duration < 0.84
    find("Resume Story", tap=True, view_class=button)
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
    elif sdk < 28:
        providers = adb("shell", "settings", "get", "secure", "location_providers_allowed").split(",")
        old = "+gps" if "gps" in providers else "-gps"
        command = ("shell", "settings", "put", "secure", "location_providers_allowed")
        mode = "+gps" if enabled else "-gps"
    else:
        old = adb("shell", "settings", "get", "secure", "location_mode")
        command = ("shell", "settings", "put", "secure", "location_mode")
        mode = "3" if enabled else "0"
    if old not in {"true", "false", "+gps", "-gps", "0", "1", "2", "3"}:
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
    adb("install", "--no-streaming", "-r", probe_apk)
    probe_gps(sdk, ("CAMERA", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION"))
    if sdk >= 31:
        probe_gps(sdk, ("CAMERA", "ACCESS_COARSE_LOCATION"))


def probe_gps(sdk, permissions):
    with device_location(False, sdk):
        time.sleep(2)  # Android forgets earlier fixes, so the app has to ask for a new one.
    with device_location(True, sdk):
        adb("shell", "pm", "clear", PACKAGE)
        for permission in permissions:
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
    # Android explains full screen once, in a window above the app.
    adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
    startup = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    if "Status: ok" not in startup:
        raise AssertionError(startup)
    print(startup)
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk"))
    button = "android.widget.Button"
    find("Allow Camera", view_class=button)
    audit("Setup")
    find("Field Guide", tap=True, view_class=button)
    find("Find a constellation or star")
    audit("Field Guide")
    back()
    check_disabled_location(button, sdk)
    find("Choose Location", tap=True, view_class=button)
    find("Search for a city", tap=True)
    adb("shell", "input", "text", "Tokyo")
    find("Tokyo,")
    audit("Observing Location")
    find("Tokyo,", tap=True)
    find("Tokyo,")
    find("Allow Camera", tap=True, view_class=button)
    if sdk >= 29:
        find("While using the app", tap=True)
    else:
        find("Allow", tap=True, view_class=button)
    find("AR off")
    audit("Camera")
    report_startup(apk)
    check_night_mode(button)
    check_camera_lifecycle(button)
    check_sky_taps(button)
    check_drawn_sky(button)
    find("Menu", tap=True, view_class=button)
    audit("Menu")
    assert find("Automatic Sky Tracking").get("checked") == "true"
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
    find("Menu", tap=True, view_class=button)
    find("Automatic Sky Tracking", tap=True)
    back()
    time.sleep(2)
    find("AR On", tap=True, view_class=button)
    toggle_ar(button, 2)
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    find("AR Off", tap=True, view_class=button)
    find("Menu", tap=True, view_class=button)
    assert find("Automatic Sky Tracking", tap=True).get("checked") == "false"
    assert find("Automatic Sky Tracking").get("checked") == "true"
    find("Field guide", tap=True)
    find("Find a constellation or star", tap=True)
    adb("shell", "input", "text", "Big%sDipper")
    find("Ursa Major", view_class="android.widget.TextView")
    find("Clear Search", tap=True, view_class=button)
    find("Find a constellation or star", tap=True)
    adb("shell", "input", "text", "Orion")
    find("Orion", tap=True, view_class="android.widget.TextView")
    find("Line figure of Orion")
    audit("Constellation entry")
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
    find("Open Camera", tap=True, view_class=button)
    check_large_text(button)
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
    try:
        main(arguments.apk, arguments.gps_probe, arguments.streaming, arguments.retry)
    except BaseException:
        picture("failure")
        raise

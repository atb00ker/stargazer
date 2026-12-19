"""Exercise a fresh offline install on a disposable Android emulator."""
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


def main(apk):
    if adb("shell", "getprop", "sys.boot_completed") != "1":
        raise RuntimeError("Wait for the disposable emulator to finish booting")
    adb("shell", "svc", "wifi", "disable")
    adb("shell", "svc", "data", "disable")
    adb("install", "-r", apk)
    adb("shell", "pm", "clear", PACKAGE)
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA")
    adb("shell", "input", "keyevent", "82")
    startup = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    if "Status: ok" not in startup:
        raise AssertionError(startup)
    print(startup)
    find("AR off", tap=True)
    find("Search for a city", tap=True)
    adb("shell", "input", "text", "Tokyo")
    find("Tokyo,", tap=True)
    find("AR on")
    find("Location", tap=True)
    find("Tokyo,")
    find("Enter Coordinates Manually", tap=True)
    find("Latitude")
    find("Longitude")
    find("Back", tap=True)
    find("Close", tap=True)
    find("AR on", tap=True)
    find("AR off")
    find("Field guide", tap=True)
    find("Find a constellation or star", tap=True)
    adb("shell", "input", "text", "Orion")
    find("Orion", tap=True, view_class="android.widget.TextView")
    find("Line figure of Orion")
    find("Play Story")
    back()
    find("Orion", view_class="android.widget.TextView")
    back()
    find("AR off")
    permissions = adb("shell", "dumpsys", "package", PACKAGE)
    if "android.permission.INTERNET" in permissions:
        raise AssertionError("The installed APK requests Internet permission")
    print("Offline launch, city selection, toggle, search and article passed.")


if __name__ == "__main__":
    main(sys.argv[1])

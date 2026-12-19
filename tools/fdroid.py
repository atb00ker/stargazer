"""Check the packaged Android manifest or print F-Droid build metadata for HEAD."""

import argparse
import re
import subprocess
from pathlib import Path

PACKAGE = "io.github.atb00ker.stargazer"
REPO = "https://github.com/atb00ker/stargazer"
PERMISSIONS = {
    "android.permission.CAMERA",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.ACCESS_FINE_LOCATION",
}


def check_manifest(tree):
    requested = set()
    for element in re.split(r"(?m)^\s*E: ", tree):
        if not element.startswith("uses-permission"):
            continue
        name = re.search(r'A: android:name\([^)]*\)="([^"]+)"', element)
        if not name:
            raise ValueError(f"Unrecognized permission declaration: {element}")
        requested.add(name[1])
    if requested != PERMISSIONS:
        raise ValueError(f"Unexpected release permission set: {sorted(requested)}")
    print("Release permissions:", *sorted(requested))


def recipe():
    revision = subprocess.check_output(["git", "rev-parse", "--verify", "HEAD^{commit}"], text=True).strip()
    build = subprocess.check_output(["git", "show", f"{revision}:app/build.gradle"], text=True)
    name = re.search(r"(?m)^ +versionName '([0-9A-Za-z._-]+)'$", build)
    code = re.search(r"(?m)^ +versionCode ([0-9]+)$", build)
    if not name or not code or f"applicationId '{PACKAGE}'" not in build:
        raise ValueError("Check app/build.gradle for package or version changes")
    print(f"""Categories:
  - Science & Education
License: MIT
SourceCode: {REPO}
IssueTracker: {REPO}/issues

AutoName: Stargazer

RepoType: git
Repo: {REPO}.git

Builds:
  - versionName: {name[1]}
    versionCode: {code[1]}
    commit: {revision}
    subdir: app
    gradle:
      - yes

MaintainerNotes: |-
  MIT application code. The bundled sky tables, text and narration use
  CC-BY-SA-4.0. City coordinates are adapted from GeoNames under CC-BY-4.0.
  See docs/fdroid.md in the pinned source for credits and build details.

AutoUpdateMode: None
UpdateCheckMode: None
CurrentVersion: {name[1]}
CurrentVersionCode: {code[1]}""")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    verify = commands.add_parser("verify")
    verify.add_argument("aapt", type=Path)
    verify.add_argument("apk", type=Path)
    commands.add_parser("recipe")
    args = parser.parse_args()
    if args.action == "verify":
        check_manifest(subprocess.check_output(
            [args.aapt, "dump", "xmltree", args.apk, "AndroidManifest.xml"], text=True))
    else:
        recipe()

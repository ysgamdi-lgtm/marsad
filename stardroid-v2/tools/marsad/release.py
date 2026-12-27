#!/usr/bin/env python3
"""Builds the signed Marsad APK into dist/.

    python tools/marsad/release.py

Needs JAVA_HOME, ANDROID_HOME and app/no-checkin.properties (git-ignored) with the apk.* keys.

The APK is signed with Marsad's own key and carries a proof of rotation from this PC's debug
key, which signed the builds before 2.5.0. That is what lets it install over them without
uninstalling the app and losing the settings. Android 9 (our minSdk) and later honour it.
"""

import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WINDOWS = os.name == "nt"


def run(*cmd, env=None):
    result = subprocess.run([str(c) for c in cmd], cwd=ROOT, env=env)
    if result.returncode:
        sys.exit(f"failed ({result.returncode}): {Path(str(cmd[0])).name}")


def main():
    secrets_file = ROOT / "app" / "no-checkin.properties"
    if not secrets_file.is_file():
        sys.exit(f"missing {secrets_file}")
    lines = secrets_file.read_text(encoding="utf-8").splitlines()
    secrets = dict(line.split("=", 1) for line in lines if "=" in line and line[0] != "#")

    version = re.search(r'versionName = "([^":]+)', (ROOT / "app/build.gradle.kts").read_text("utf-8"))[1]
    gradlew = ROOT / ("gradlew.bat" if WINDOWS else "gradlew")
    run(gradlew, ":app:assembleFdroidRelease", *sys.argv[1:])

    tools = max(
        (Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir(),
        key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)],
    )
    apksigner = tools / ("apksigner.bat" if WINDOWS else "apksigner")
    keystore = Path(secrets["apk.keystore.path"])
    lineage = keystore.with_name("marsad-lineage.bin")
    # Passwords travel in the environment, so they never show in the process list.
    env = dict(os.environ, NEW_KS=secrets["apk.store-pwd"], NEW_KEY=secrets["apk.key-pwd"], OLD_KS="android")
    old = ["--ks", Path.home() / ".android/debug.keystore", "--ks-key-alias", "androiddebugkey",
           "--ks-pass", "env:OLD_KS", "--key-pass", "env:OLD_KS"]
    new = ["--ks", keystore, "--ks-key-alias", secrets["apk.keystore.alias"],
           "--ks-pass", "env:NEW_KS", "--key-pass", "env:NEW_KEY"]
    if not lineage.is_file():
        run(apksigner, "rotate", "--out", lineage, "--old-signer", *old, "--new-signer", *new, env=env)

    built = ROOT / "app/build/outputs/apk/fdroid/release/app-fdroid-release.apk"
    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    out = dist / f"Marsad-{version}.apk"
    shutil.copyfile(built, out)
    run(apksigner, "sign", *old, "--next-signer", *new, "--lineage", lineage,
        "--rotation-min-sdk-version", "28", "--v4-signing-enabled", "false", out, env=env)
    run(apksigner, "verify", "--verbose", "--print-certs", out)
    print(out)


if __name__ == "__main__":
    main()

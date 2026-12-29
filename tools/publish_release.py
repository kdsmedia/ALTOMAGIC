#!/usr/bin/env python3
"""Copy the build outputs into ALTOMEDIA/ and stamp every OTA channel.

A build is not a release until three things agree: the APK in ALTOMEDIA/, the SHA-256
the app checks, and the manifests the app polls. This script does that in one step:

    ./gradlew :app:assembleRelease :app:bundleRelease
    python3 tools/publish_release.py            # copy + stamp
    python3 tools/publish_release.py --check    # verify only, exit 1 on any mismatch

It copies app-release.apk to ALTOMEDIA/altomagic.apk and ALTOMAGIC-release.apk, the AAB
to ALTOMEDIA/ALTOMAGIC-release.aab, then writes version_name/version_code/sha256/
size_bytes into ALTOMEDIA/version.json and ota/manifest.json. The bundled
assets/ota_manifest.json is only checked: it travels inside the APK, so it cannot carry
the hash of the APK that contains it.
"""
from __future__ import annotations

import datetime
import hashlib
import json
import os
import re
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APK_OUT = os.path.join(ROOT, "app/build/outputs/apk/release/app-release.apk")
AAB_OUT = os.path.join(ROOT, "app/build/outputs/bundle/release/app-release.aab")
APK = os.path.join(ROOT, "ALTOMEDIA/altomagic.apk")
APK_ALIAS = os.path.join(ROOT, "ALTOMEDIA/ALTOMAGIC-release.apk")
AAB = os.path.join(ROOT, "ALTOMEDIA/ALTOMAGIC-release.aab")
VERSION_JSON = os.path.join(ROOT, "ALTOMEDIA/version.json")
OTA_JSON = os.path.join(ROOT, "ota/manifest.json")
BUNDLED = os.path.join(ROOT, "app/src/main/assets/ota_manifest.json")
BASE_URL = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/"


def gradle_version() -> tuple[str, int]:
    text = open(os.path.join(ROOT, "app/build.gradle.kts")).read()
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", text).group(1))
    return name, code


def digest(path: str) -> tuple[str, int]:
    data = open(path, "rb").read()
    return hashlib.sha256(data).hexdigest(), len(data)


def load(path: str) -> dict:
    return json.load(open(path))


def save(path: str, data: dict) -> None:
    with open(path, "w") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def main() -> int:
    check = "--check" in sys.argv
    problems: list[str] = []
    name, code = gradle_version()
    print(f"gradle: {name} ({code})")

    if not check:
        for src in (APK_OUT, AAB_OUT):
            if not os.path.exists(src):
                print(f"missing build output: {src}\nrun ./gradlew :app:assembleRelease :app:bundleRelease")
                return 2
        for dst, src in ((APK, APK_OUT), (APK_ALIAS, APK_OUT), (AAB, AAB_OUT)):
            shutil.copyfile(src, dst)
            os.chmod(dst, 0o644)

    apk_sha, apk_size = digest(APK)
    aab_sha, aab_size = digest(AAB)
    alias_sha, _ = digest(APK_ALIAS)
    if alias_sha != apk_sha:
        problems.append(f"ALTOMAGIC-release.apk ({alias_sha[:12]}) != altomagic.apk ({apk_sha[:12]})")

    quick = {"version_name": name, "version_code": code, "latest": name,
             "sha256": apk_sha, "size_bytes": apk_size,
             "apk_url": BASE_URL + "altomagic.apk", "url": BASE_URL + "altomagic.apk",
             "apk": BASE_URL + "altomagic.apk"}
    today = datetime.date.today().isoformat()

    for path in (VERSION_JSON, OTA_JSON):
        data = load(path)
        before = {k: data.get(k) for k in quick}
        for k, v in quick.items():
            data[k] = v
        if data.get("release_date") != today:
            data["release_date"] = today
        # The title carries the version by convention ("ALTOMAGIC 1.5.45 - ..."), so a
        # forgotten bump shows up here instead of on the update sheet.
        if "title" in data and name not in str(data["title"]):
            problems.append(f"{os.path.basename(path)}: title still names another version: {data['title']!r}")
        if not check:
            save(path, data)
        for k, v in quick.items():
            if load(path).get(k) != v:
                problems.append(f"{os.path.basename(path)}: {k} is {before[k]!r}, expected {v!r}")

    bundled = load(BUNDLED)
    for key, want in (("latest", name), ("version_code", code)):
        if bundled.get(key) != want:
            problems.append(f"bundled ota_manifest.json: {key} is {bundled.get(key)!r}, expected {want!r} "
                            f"- patch it and rebuild, it lives inside the APK")
    if bundled.get("sha256", None) != "":
        problems.append("bundled ota_manifest.json must keep sha256 empty")

    for path in (VERSION_JSON, OTA_JSON):
        for pack in load(path).get("packs", []):
            local = os.path.join(ROOT, "ALTOMEDIA/packs", pack["url"].rsplit("/", 1)[-1])
            if not os.path.exists(local):
                problems.append(f"pack {pack['id']}: {local} is missing")
                continue
            sha, size = digest(local)
            if pack.get("sha256") and pack["sha256"] != sha:
                problems.append(f"pack {pack['id']}: sha256 does not match the file")

    print(f"APK  {apk_size:,} byte  {apk_sha}")
    print(f"AAB  {aab_size:,} byte  {aab_sha}")
    print(f"manifest: {os.path.relpath(VERSION_JSON, ROOT)} + {os.path.relpath(OTA_JSON, ROOT)}"
          f" -> {name} ({code})")
    if problems:
        print("\nFAILED")
        for p in problems:
            print("  -", p)
        return 1
    print("\nOK: artifacts copied, OTA channel stamped, hash agrees everywhere" if not check
          else "\nOK: every channel already agrees")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

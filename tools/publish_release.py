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
BUILD_DIR = os.path.join(ROOT, "PAKET RILIS APLIKASI/02-BUILD")
BASE_URL = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/"


def gradle_version() -> tuple[str, int]:
    text = open(os.path.join(ROOT, "app/build.gradle.kts")).read()
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", text).group(1))
    return name, code


def digest(path: str) -> tuple[str, int]:
    data = open(path, "rb").read()
    return hashlib.sha256(data).hexdigest(), len(data)


# The toolchain and the signing certificate change only when the project does, so they
# live here rather than being parsed out of a previous file.
BUILD_INFO = """ALTOMAGIC - INFORMASI BUILD
===========================

Nama aplikasi      : ALTOMAGIC - Gitar Multi-FX
Package name       : com.altomedia.altomagic
Version name       : {name}
Version code       : {code}
Tanggal build      : {date}
compileSdk         : 36 (Android 16)
targetSdk          : 36 (Android 16)
minSdk             : 26 (Android 8.0 Oreo)
ABI                : arm64-v8a, armeabi-v7a, x86_64

BERKAS
------
ALTOMAGIC-{name}-release.apk
  ukuran  : {apk_size} byte
  sha256  : {apk_sha}
  tanda tangan : v2, sertifikat ALTOMEDIA
  halaman : 16 KB (zipalign -c -P 16 sah, LOAD align 0x4000)

ALTOMAGIC-{name}-release.aab
  ukuran  : {aab_size} byte
  sha256  : {aab_sha}
  tanda tangan : JAR signing, sertifikat ALTOMEDIA
  salinan di repo : ALTOMEDIA/ALTOMAGIC-release.aab (berkas yang diunggah ke Play Console)

PERKAKAS
--------
JDK              : 21
Gradle           : 8.11.1
Android Gradle Plugin : 8.10.1
Build Tools      : 36.0.0
NDK              : 27.0.12077973
CMake            : 3.22.1

SERTIFIKAT
----------
Sertifikat DN: CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID
Sertifikat SHA-256 digest: a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830
Sertifikat SHA-1 digest: 30cd93d95ac8d5b1795aad6d6e59f08875a9ea66
Sertifikat MD5 digest: b96d6db84a3d62adc73a1a37353caa3b

CATATAN
-------
Kunci penandatanganan dan kata sandinya TIDAK disertakan dalam paket ini.
Lihat DOKUMENTASI-SIGNING.md untuk pengelolaannya.
"""


MONTHS_ID = {"January": "Januari", "February": "Februari", "March": "Maret", "April": "April",
             "May": "Mei", "June": "Juni", "July": "Juli", "August": "Agustus",
             "September": "September", "October": "Oktober", "November": "November",
             "December": "Desember"}


def today_id() -> str:
    day = datetime.date.today()
    return f"{day.day} {MONTHS_ID[day.strftime('%B')]} {day.year}"


# The sandbox clock is rolled back between sessions, so the release date comes from the
# caller (RELEASE_DATE=YYYY-MM-DD); today is only a fallback.
RELEASE_DATE = os.environ.get("RELEASE_DATE", "")


def release_date() -> str:
    return RELEASE_DATE or datetime.date.today().isoformat()


def _date_id(iso: str) -> str:
    day = datetime.date.fromisoformat(iso)
    return f"{day.day} {MONTHS_ID[day.strftime('%B')]} {day.year}"


def publish_build_folder(name: str, code: int, apk_sha: str, apk_size: int,
                         aab_sha: str, aab_size: int) -> None:
    """Keeps PAKET RILIS APLIKASI/02-BUILD on the current version, old files removed."""
    os.makedirs(BUILD_DIR, exist_ok=True)
    apk_dst = os.path.join(BUILD_DIR, f"ALTOMAGIC-{name}-release.apk")
    aab_dst = os.path.join(BUILD_DIR, f"ALTOMAGIC-{name}-release.aab")
    for old in os.listdir(BUILD_DIR):
        path = os.path.join(BUILD_DIR, old)
        if re.fullmatch(r"ALTOMAGIC-[0-9.]+-release\.(apk|aab)", old) and path not in (apk_dst, aab_dst):
            os.remove(path)
    shutil.copyfile(APK, apk_dst)
    shutil.copyfile(AAB, aab_dst)
    os.chmod(apk_dst, 0o644)
    os.chmod(aab_dst, 0o644)
    with open(os.path.join(BUILD_DIR, "BUILD-INFO.txt"), "w") as f:
        f.write(BUILD_INFO.format(
            name=name, code=code, date=_date_id(release_date()),
            apk_sha=apk_sha, apk_size=f"{apk_size:,}", aab_sha=aab_sha, aab_size=f"{aab_size:,}",
        ))


def check_build_folder(name: str, apk_sha: str, aab_sha: str, problems: list) -> None:
    apk_dst = os.path.join(BUILD_DIR, f"ALTOMAGIC-{name}-release.apk")
    aab_dst = os.path.join(BUILD_DIR, f"ALTOMAGIC-{name}-release.aab")
    info = os.path.join(BUILD_DIR, "BUILD-INFO.txt")
    for path, want, label in ((apk_dst, apk_sha, "APK"), (aab_dst, aab_sha, "AAB")):
        if not os.path.exists(path):
            problems.append(f"02-BUILD: {os.path.basename(path)} is missing (run publish_release.py)")
        elif digest(path)[0] != want:
            problems.append(f"02-BUILD: {label} does not match ALTOMEDIA/")
    if not os.path.exists(info) or f"Version name       : {name}" not in open(info).read():
        problems.append(f"02-BUILD: BUILD-INFO.txt does not name {name}")
    stale = [f for f in os.listdir(BUILD_DIR)
             if re.fullmatch(r"ALTOMAGIC-[0-9.]+-release\.(apk|aab)", f)
             and name not in f] if os.path.isdir(BUILD_DIR) else []
    if stale:
        problems.append(f"02-BUILD: old release files left behind: {stale}")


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
    today = release_date()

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

    if not check:
        publish_build_folder(name, code, apk_sha, apk_size, aab_sha, aab_size)
    check_build_folder(name, apk_sha, aab_sha, problems)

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

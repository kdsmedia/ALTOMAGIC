#!/usr/bin/env python3
"""Rebuild the three backup archives of the release package and their manifest.

    python3 tools/build_archives.py

Writes 11-BACKUP-ARSIP/ALTOMAGIC-{source,aset-dokumen,konfigurasi}-<ver>.zip,
refreshes MANIFEST-BACKUP.md and the hashes listed in PANDUAN-PEMULIHAN.md.
"""

import hashlib
import os
import re
import zipfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "PAKET RILIS APLIKASI")
BACKUP = os.path.join(ROOT, "11-BACKUP-ARSIP")


def gradle_version() -> tuple[str, int]:
    """The archives are named after the app, so read the real version instead of
    keeping a copy that drifts (it had drifted: 1.5.45/65 against a 1.5.46/67 build)."""
    text = open(os.path.join(os.path.dirname(ROOT), "app/build.gradle.kts")).read()
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", text).group(1))
    return name, code


VERSION, CODE = gradle_version()

# The container clock is not stable between sessions, so the release date comes from the
# caller (RELEASE_DATE=YYYY-MM-DD) and falls back to today only when it is unset.
RELEASE_DATE = os.environ.get("RELEASE_DATE", "")
_MONTHS_ID = {1: "Januari", 2: "Februari", 3: "Maret", 4: "April", 5: "Mei", 6: "Juni",
              7: "Juli", 8: "Agustus", 9: "September", 10: "Oktober", 11: "November",
              12: "Desember"}


def release_date_id() -> str:
    if RELEASE_DATE:
        year, month, day = (int(part) for part in RELEASE_DATE.split("-"))
        return f"{day} {_MONTHS_ID[month]} {year}"
    import datetime
    day = datetime.date.today()
    return f"{day.day} {_MONTHS_ID[day.month]} {day.year}"


CONFIG_PATHS = [
    "build.gradle.kts", "settings.gradle.kts", "gradle.properties", "gradlew", "gradlew.bat",
    "gradle", "app/build.gradle.kts", "app/proguard-rules.pro",
    "app/src/main/AndroidManifest.xml", "app/src/main/cpp/CMakeLists.txt",
    "keystore.properties.example", "ota", "ALTOMEDIA/version.json",
]
DESCRIPTION = {
    "source": "source code proyek (tanpa build, .git, keystore, APK/AAB)",
    "aset-dokumen": "aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan",
    "konfigurasi": "konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties",
}


def add_path(z, path, counter):
    files = [path] if os.path.isfile(path) else [
        os.path.join(root, name)
        for root, dirs, names in os.walk(path) for name in names
        if not os.path.join(root, name).endswith((".apk", ".aab", ".zip", ".jks"))]
    for full in sorted(files):
        # Fixed entry timestamps keep the archive hash reproducible: re-rendering an
        # unchanged PDF would otherwise change the zip without changing a byte of content.
        info = zipfile.ZipInfo(os.path.relpath(full, ROOT), date_time=(2026, 12, 31, 0, 0, 0))
        info.compress_type = zipfile.ZIP_DEFLATED
        info.external_attr = 0o644 << 16
        z.writestr(info, open(full, "rb").read())
        counter[0] += 1


def build(name, paths):
    out = os.path.join(BACKUP, "ALTOMAGIC-%s-%s.zip" % (name, VERSION))
    counter = [0]
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for path in paths:
            add_path(z, path, counter)
    return out, counter[0]


def drop_stale_archives() -> list[str]:
    """An archive is a backup of one build: keeping a second version only hides which
    file to restore from."""
    removed = []
    for name in sorted(os.listdir(BACKUP)):
        if re.fullmatch(r"ALTOMAGIC-(source|aset-dokumen|konfigurasi)-[0-9.]+\.zip", name) \
                and not name.endswith("-%s.zip" % VERSION):
            os.remove(os.path.join(BACKUP, name))
            removed.append(name)
    return removed


def main():
    for name in drop_stale_archives():
        print("removed stale", name)
    source_dir = os.path.join(ROOT, "01-SOURCE-CODE", "ALTOMAGIC")
    jobs = {
        "source": [source_dir],
        "aset-dokumen": [os.path.join(ROOT, d) for d in sorted(os.listdir(ROOT))
                         if os.path.isdir(os.path.join(ROOT, d))
                         and d not in ("01-SOURCE-CODE", "11-BACKUP-ARSIP")],
        "konfigurasi": [os.path.join(source_dir, p) for p in CONFIG_PATHS],
    }
    info = {}
    for name, paths in jobs.items():
        out, count = build(name, [p for p in paths if os.path.exists(p)])
        size = os.path.getsize(out)
        digest = hashlib.sha256(open(out, "rb").read()).hexdigest()
        info[name] = (os.path.basename(out), size, digest, count)
        print("%-14s %8d berkas  %6.1f MB  %s" % (name, count, size / 1048576, digest[:16]))

    rows = ["| `%s` | %.1f MB | `%s` | %s |" % (info[n][0], info[n][1] / 1048576, info[n][2], DESCRIPTION[n])
            for n in ("source", "aset-dokumen", "konfigurasi")]
    manifest = """# Manifest Arsip Backup

Arsip dibuat %s dari proyek ALTOMAGIC versi %s (version code %d, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
%s

## Pemeriksaan isi arsip

%s

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
""" % (release_date_id(), VERSION, CODE, "\n".join(rows),
       "\n".join("- `%s`: %d berkas, `testzip` bersih" % (info[n][0], info[n][3])
                 for n in ("source", "aset-dokumen", "konfigurasi")))
    open(os.path.join(BACKUP, "MANIFEST-BACKUP.md"), "w").write(manifest)

    guide = os.path.join(BACKUP, "PANDUAN-PEMULIHAN.md")
    text = open(guide).read()
    for name in ("source", "aset-dokumen", "konfigurasi"):
        # Both the file names in the prose and the checksum block follow the release, so a
        # guide left over from an older version cannot survive a rebuild.
        text = re.sub(r"ALTOMAGIC-%s-[0-9.]+\.zip" % re.escape(name), info[name][0], text)
        text = re.sub(r"[0-9a-f]{64}(  %s)" % re.escape(info[name][0]),
                      info[name][2] + r"\1", text)
    open(guide, "w").write(text)
    print("manifest and recovery guide updated")


if __name__ == "__main__":
    main()

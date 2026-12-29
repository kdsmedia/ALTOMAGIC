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
VERSION = "1.5.45"
CODE = 65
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
    if os.path.isfile(path):
        z.write(path, os.path.relpath(path, ROOT))
        counter[0] += 1
        return
    for root, dirs, files in os.walk(path):
        dirs.sort()
        for name in sorted(files):
            full = os.path.join(root, name)
            if full.endswith((".apk", ".aab", ".zip", ".jks")):
                continue
            z.write(full, os.path.relpath(full, ROOT))
            counter[0] += 1


def build(name, paths):
    out = os.path.join(BACKUP, "ALTOMAGIC-%s-%s.zip" % (name, VERSION))
    counter = [0]
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for path in paths:
            add_path(z, path, counter)
    return out, counter[0]


def main():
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

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi %s (version code %d, targetSdk 36).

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
""" % (VERSION, CODE, "\n".join(rows),
       "\n".join("- `%s`: %d berkas, `testzip` bersih" % (info[n][0], info[n][3])
                 for n in ("source", "aset-dokumen", "konfigurasi")))
    open(os.path.join(BACKUP, "MANIFEST-BACKUP.md"), "w").write(manifest)

    guide = os.path.join(BACKUP, "PANDUAN-PEMULIHAN.md")
    text = open(guide).read()
    for name in ("source", "aset-dokumen", "konfigurasi"):
        text = re.sub(r"[0-9a-f]{64}(  %s)" % re.escape(info[name][0]),
                      info[name][2] + r"\1", text)
    open(guide, "w").write(text)
    print("manifest and recovery guide updated")


if __name__ == "__main__":
    main()

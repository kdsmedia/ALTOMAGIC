#!/usr/bin/env python3
"""Audit the release package and refresh its index + summary numbers.

    python3 tools/audit_package.py [--write]

Reports file count, size, empty files, leftover placeholders, broken local
HTML links and zip integrity; with --write it regenerates
00-START-HERE/00-DAFTAR-ISI.md and the number table of
00-START-HERE/02-LAPORAN-AKHIR-PAKET.md.
"""

import hashlib
import json
import os
import re
import sys
import zipfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "PAKET RILIS APLIKASI")


def gradle_version() -> tuple[str, int]:
    """The index states the version of the build it describes, so read the build file
    instead of keeping a copy here (this line had drifted to 1.5.45/65)."""
    text = open(os.path.join(os.path.dirname(ROOT), "app/build.gradle.kts")).read()
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", text).group(1))
    return name, code


VERSION, CODE = gradle_version()
PLACEHOLDER = re.compile(r"(\bTODO\b|\bFIXME\b|lorem ipsum|\[isi di sini\]|\bTBD\b|\bXXX\b)", re.I)
TEXT_EXT = (".md", ".txt", ".html", ".json", ".xml", ".css", ".js")

_MONTHS = {1: "Januari", 2: "Februari", 3: "Maret", 4: "April", 5: "Mei", 6: "Juni", 7: "Juli",
           8: "Agustus", 9: "September", 10: "Oktober", 11: "November", 12: "Desember"}
_date = os.environ.get("RELEASE_DATE", "")
if _date:
    _y, _m, _d = (int(part) for part in _date.split("-"))
    RELEASE_DATE_ID = "%d %s %d" % (_d, _MONTHS[_m], _y)
else:
    import datetime
    _t = datetime.date.today()
    RELEASE_DATE_ID = "%d %s %d" % (_t.day, _MONTHS[_t.month], _t.year)


def walk():
    for base, dirs, files in os.walk(ROOT):
        dirs.sort()
        for name in sorted(files):
            yield os.path.join(base, name)


def audit():
    files = list(walk())
    total = sum(os.path.getsize(f) for f in files)
    empty = [f for f in files if os.path.getsize(f) == 0]
    placeholders = []
    broken = []
    for f in files:
        if f.endswith(TEXT_EXT):
            try:
                text = open(f, encoding="utf-8").read()
            except UnicodeDecodeError:
                continue
            for m in PLACEHOLDER.finditer(text):
                placeholders.append("%s: %s" % (os.path.relpath(f, ROOT), m.group(0)))
        if f.endswith(".html"):
            text = open(f, encoding="utf-8", errors="ignore").read()
            for m in re.finditer(r'(?:href|src)="([^"#][^"]*)"', text):
                url = m.group(1)
                if url.startswith(("http://", "https://", "mailto:", "data:", "//", "javascript:")):
                    continue
                target = os.path.normpath(os.path.join(os.path.dirname(f), url.split("?")[0]))
                if not os.path.exists(target):
                    broken.append("%s -> %s" % (os.path.relpath(f, ROOT), url))
    zips = {}
    for f in files:
        if f.endswith(".zip"):
            with zipfile.ZipFile(f) as z:
                zips[os.path.relpath(f, ROOT)] = (len(z.namelist()), z.testzip())
    return dict(files=files, total=total, empty=empty, placeholders=placeholders,
                broken=broken, zips=zips)


def per_folder(files):
    counts = {}
    for f in files:
        rel = os.path.relpath(f, ROOT)
        top = rel.split(os.sep)[0]
        counts[top] = counts.get(top, 0) + 1
    return counts


def write_index(result):
    lines = ["# Daftar Isi Paket Rilis ALTOMAGIC", "",
             "Aplikasi: **ALTOMAGIC** versi **%s** (version code **%d**, targetSdk 36)"
             % (VERSION, CODE), "",
             "Dibuat: %s oleh ALTOMEDIA." % RELEASE_DATE_ID, "",
             "Keterangan: setiap baris adalah satu berkas nyata di dalam paket. Ukuran dalam KB.", ""]
    current = None
    for f in result["files"]:
        rel = os.path.relpath(f, ROOT)
        top = rel.split(os.sep)[0]
        if top != current:
            current = top
            lines += ["", "## %s" % top, "", "| Berkas | KB |", "|---|---|"]
        kb = max(1, round(os.path.getsize(f) / 1024))
        lines.append("| `%s` | %d |" % (rel.replace(os.sep, "/"), kb))
    lines += ["", "---", "",
              "Jumlah berkas: **%d** · Ukuran total: **%.1f MB**."
              % (len(result["files"]), result["total"] / 1048576), ""]
    path = os.path.join(ROOT, "00-START-HERE", "00-DAFTAR-ISI.md")
    open(path, "w").write("\n".join(lines))
    print("wrote", path)


def write_summary(result):
    counts = per_folder(result["files"])
    path = os.path.join(ROOT, "00-START-HERE", "02-LAPORAN-AKHIR-PAKET.md")
    text = open(path).read()
    text = re.sub(r"Tanggal: [^\n]*", "Tanggal: %s" % RELEASE_DATE_ID, text, count=1)
    text = re.sub(r"Aplikasi: ALTOMAGIC [^\n]*",
                  "Aplikasi: ALTOMAGIC %s (version code %d)" % (VERSION, CODE), text, count=1)
    table = ["## 2. Jumlah berkas per folder", "", "| Folder | Berkas |", "|---|---|"]
    for folder in sorted(counts):
        table.append("| `%s` | %d |" % (folder, counts[folder]))
    text = re.sub(r"## 2\. Jumlah berkas per folder\n\n\| Folder \| Berkas \|\n\|---\|---\|\n(?:\|.*\n)+",
                  "\n".join(table) + "\n", text)
    checks = [
        ("Jumlah berkas dalam paket", "**%d**" % len(result["files"])),
        ("Ukuran total", "**%.1f MB**" % (result["total"] / 1048576)),
        ("Berkas kosong", "**%d**" % len(result["empty"])),
        ("Placeholder teks yang belum diisi", "**%d**" % len(result["placeholders"])),
        ("Tautan lokal rusak di HTML", "**%d**" % len(result["broken"])),
        ("Arsip zip rusak", "**%d**" % sum(1 for _, (_, bad) in result["zips"].items() if bad)),
    ]
    for label, value in checks:
        text = re.sub(r"\| %s \| [^|]*\|" % re.escape(label), "| %s | %s |" % (label, value), text)
    open(path, "w").write(text)
    print("wrote", path)


def main():
    result = audit()
    counts = per_folder(result["files"])
    print("files: %d (%.1f MB)" % (len(result["files"]), result["total"] / 1048576))
    print("empty:", len(result["empty"]), "placeholders:", len(result["placeholders"]),
          "broken links:", len(result["broken"]))
    for name, (n, bad) in result["zips"].items():
        print("zip %s: %d entries, integrity %s" % (name, n, "ok" if bad is None else bad))
    for folder in sorted(counts):
        print("  %-28s %d" % (folder, counts[folder]))
    for item in result["placeholders"][:20]:
        print("  placeholder:", item)
    for item in result["broken"][:20]:
        print("  broken:", item)
    if "--write" in sys.argv:
        write_index(result)
        write_summary(result)


if __name__ == "__main__":
    main()

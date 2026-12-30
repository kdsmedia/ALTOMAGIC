#!/usr/bin/env python3
"""Mirror the repository into PAKET RILIS APLIKASI/01-SOURCE-CODE/ALTOMAGIC.

The release package ships its own copy of the source, and that copy went stale twice
because nothing rebuilt it. This script copies every tracked file at the root (minus
the package itself and the binaries the package keeps elsewhere) and deletes anything
that no longer exists, so `tools/build_archives.py` always zips the current tree.

    python3 tools/sync_source_mirror.py [--check]
"""
from __future__ import annotations

import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MIRROR = os.path.join(ROOT, "PAKET RILIS APLIKASI", "01-SOURCE-CODE", "ALTOMAGIC")
SKIP_PREFIX = "PAKET RILIS APLIKASI/"
SKIP_FILES = {"keystore.properties"}          # secret: never into a package
SKIP_EXT = (".apk", ".aab", ".jks", ".keystore")
KEEP = {"ALTOMEDIA/README.md", "keystore.properties.example"}


def tracked() -> list[str]:
    # --others --exclude-standard matters: a file written after `git add` is still part of
    # the release, and a mirror built from `git ls-files` alone shipped one file short.
    out = subprocess.run(["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
                         cwd=ROOT, capture_output=True).stdout
    return [p for p in out.decode().split("\0") if p]


def wanted(paths: list[str]) -> set[str]:
    return {
        p for p in paths
        if not p.startswith(SKIP_PREFIX) and not p.endswith(SKIP_EXT) and p not in SKIP_FILES
    }


def main() -> int:
    check = "--check" in sys.argv
    # A file deleted in the working tree is still listed by git until it is committed.
    want = {p for p in wanted(tracked()) if os.path.exists(os.path.join(ROOT, p))}
    copied, removed = [], []
    for rel in sorted(want):
        src = os.path.join(ROOT, rel)
        dst = os.path.join(MIRROR, rel)
        same = os.path.exists(dst) and open(dst, "rb").read() == open(src, "rb").read()
        if same:
            continue
        copied.append(rel)
        if check:
            continue
        os.makedirs(os.path.dirname(dst) or MIRROR, exist_ok=True)
        shutil.copy2(src, dst)
    for base, _dirs, files in os.walk(MIRROR):
        for name in files:
            rel = os.path.relpath(os.path.join(base, name), MIRROR)
            if rel in want or rel in KEEP:
                continue
            removed.append(rel)
            if not check:
                os.remove(os.path.join(base, name))
    if not check:
        for base, _dirs, files in os.walk(MIRROR, topdown=False):
            if not files and not os.listdir(base) and os.path.abspath(base) != os.path.abspath(MIRROR):
                os.rmdir(base)
    verb = "stale" if check else "synced"
    print(f"mirror {verb}: {len(copied)} to copy, {len(removed)} to delete, {len(want)} tracked")
    for rel in (copied + removed)[:20]:
        print("  ", rel)
    if check and (copied or removed):
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

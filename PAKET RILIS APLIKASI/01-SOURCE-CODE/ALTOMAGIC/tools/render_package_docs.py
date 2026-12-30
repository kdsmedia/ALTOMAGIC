#!/usr/bin/env python3
"""Re-render every package markdown that already has a PDF/DOCX next to it.

Run from anywhere:  python3 tools/render_package_docs.py
"""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import docrender  # noqa: E402
import md_export  # noqa: E402

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "PAKET RILIS APLIKASI")

SUBTITLES = {
    "00-START-HERE": "Ringkasan paket rilis ALTOMAGIC 1.5.50",
    "01-SOURCE-CODE": "Source code ALTOMAGIC 1.5.50",
    "02-BUILD": "Panduan build dan verifikasi ALTOMAGIC 1.5.50",
    "04-LEGAL": "Dokumen legal ALTOMAGIC 1.5.50",
    "05-DOKUMENTASI-TEKNIS": "Dokumentasi teknis ALTOMAGIC 1.5.50",
    "06-TESTING": "Laporan pengujian ALTOMAGIC 1.5.50",
    "07-PLAY-CONSOLE": "Play Console ALTOMAGIC 1.5.50",
    "08-TUTORIAL-PUBLIKASI": ("Panduan langkah demi langkah berbahasa Indonesia untuk "
                              "aplikasi ALTOMAGIC 1.5.50 (versionCode 71)"),
    "10-UPDATE-MAINTENANCE": "Pemeliharaan dan pembaruan ALTOMAGIC 1.5.50",
    "11-BACKUP-ARSIP": "Arsip backup ALTOMAGIC 1.5.50",
}
COVER = {"08-TUTORIAL-PUBLIKASI/panduan-publikasi-google-play.md"}
SKIP_DIRS = {"01-SOURCE-CODE"}


def main():
    done = 0
    for folder in sorted(os.listdir(ROOT)):
        path = os.path.join(ROOT, folder)
        if not os.path.isdir(path) or folder in SKIP_DIRS:
            continue
        subtitle = SUBTITLES.get(folder, "ALTOMAGIC 1.5.50 - ALTOMEDIA")
        for name in sorted(os.listdir(path)):
            if not name.endswith(".md"):
                continue
            md = os.path.join(path, name)
            stem = md[:-3]
            has_pdf, has_docx = os.path.exists(stem + ".pdf"), os.path.exists(stem + ".docx")
            rel = "%s/%s" % (folder, name)
            if not (has_pdf or has_docx or rel in COVER):
                continue
            if has_pdf or rel in COVER:
                docrender.build_pdf(md, stem + ".pdf", subtitle, rel in COVER)
            if has_docx:
                docrender.build_docx(md, stem + ".docx", subtitle, folder in COVER)
            # The legal documents also ship as plain text: the owner copies them straight
            # into the Play Console and the website, so no markup may survive.
            if folder == "04-LEGAL":
                md_export.write_txt(md_export.parse(md), stem + ".txt")
            done += 1
            print("rendered", os.path.relpath(md, ROOT))
    print("total", done)


if __name__ == "__main__":
    main()

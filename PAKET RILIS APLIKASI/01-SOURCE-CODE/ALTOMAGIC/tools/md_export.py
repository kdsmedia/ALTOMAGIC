#!/usr/bin/env python3
"""Render the release package's markdown into DOCX and PDF.

The package keeps one source of truth per document (`*.md`) and two derived copies for
readers who do not open markdown. This tool is that derivation, so a number can never be
correct in one format and stale in another.

    python3 tools/md_export.py "PAKET RILIS APLIKASI/05-DOKUMENTASI-TEKNIS/ikhtisar-aplikasi.md"
    python3 tools/md_export.py --all "PAKET RILIS APLIKASI"
"""
from __future__ import annotations

import argparse
import textwrap
from datetime import datetime
import glob
import os
import re
import sys

from docx import Document
from docx.shared import Pt
from fpdf import FPDF

INLINE = re.compile(r"(\*\*[^*]+\*\*|`[^`]+`)")

# The PDF writer uses the built-in fonts, which only carry latin-1. Box drawing and a few
# typographic characters are folded to ASCII so a tree diagram survives instead of aborting.
FOLD = str.maketrans({
    "\u2500": "-", "\u2502": "|", "\u251c": "+", "\u2514": "+", "\u2510": "+",
    "\u250c": "+", "\u2524": "+", "\u252c": "+", "\u2534": "+", "\u253c": "+",
    "\u2013": "-", "\u2014": "-", "\u2018": "'", "\u2019": "'", "\u201c": '"',
    "\u201d": '"', "\u2026": "...", "\u2192": "->", "\u2190": "<-", "\u00a0": " ",
    "\u2022": "*", "\u2264": "<=", "\u2265": ">=", "\u00d7": "x", "\u2212": "-",
})


def latin1(text: str) -> str:
    text = text.translate(FOLD)
    return text.encode("latin-1", "replace").decode("latin-1")


def inline_runs(text: str):
    """Split a line into (text, bold, code) triples so both writers agree."""
    out = []
    for part in INLINE.split(text):
        if not part:
            continue
        if part.startswith("**") and part.endswith("**"):
            out.append((part[2:-2], True, False))
        elif part.startswith("`") and part.endswith("`"):
            out.append((part[1:-1], False, True))
        else:
            out.append((part, False, False))
    return out


def plain(text: str) -> str:
    return "".join(t for t, _, _ in inline_runs(text))


def parse(path: str):
    """A document is a list of (kind, payload) blocks."""
    blocks, para, table, code = [], [], [], []
    in_code = False
    for raw in open(path, encoding="utf-8").read().splitlines():
        line = raw.rstrip()
        if line.startswith("```"):
            if in_code:
                blocks.append(("code", list(code)))
                code = []
            in_code = not in_code
            continue
        if in_code:
            code.append(raw)
            continue
        if line.startswith("|"):
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if all(re.fullmatch(r":?-{2,}:?", c) for c in cells if c):
                continue
            table.append(cells)
            continue
        if table:
            blocks.append(("table", table))
            table = []
        if not line.strip():
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            continue
        if line.startswith("# "):
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            blocks.append(("title", line[2:].strip()))
        elif line.startswith("## "):
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            blocks.append(("h1", line[3:].strip()))
        elif line.startswith("### "):
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            blocks.append(("h2", line[4:].strip()))
        elif re.match(r"^\s*[-*] ", line):
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            blocks.append(("bullet", re.sub(r"^\s*[-*] ", "", line)))
        elif re.match(r"^\s*\d+\. ", line):
            if para:
                blocks.append(("para", " ".join(para)))
                para = []
            blocks.append(("number", re.sub(r"^\s*\d+\. ", "", line)))
        else:
            para.append(line.strip())
    if para:
        blocks.append(("para", " ".join(para)))
    if table:
        blocks.append(("table", table))
    if code:
        blocks.append(("code", code))
    return blocks


def write_docx(blocks, path: str) -> None:
    doc = Document()
    for kind, payload in blocks:
        if kind == "title":
            doc.add_paragraph(plain(payload), style="Title")
        elif kind == "h1":
            doc.add_heading(plain(payload), level=1)
        elif kind == "h2":
            doc.add_heading(plain(payload), level=2)
        elif kind == "bullet":
            doc.add_paragraph(plain(payload), style="List Bullet")
        elif kind == "number":
            doc.add_paragraph(plain(payload), style="List Number")
        elif kind == "code":
            for line in payload:
                doc.add_paragraph(line, style="No Spacing")
        elif kind == "table":
            width = max(len(row) for row in payload)
            table = doc.add_table(rows=0, cols=width)
            table.style = "Table Grid"
            for row in payload:
                cells = table.add_row().cells
                for i in range(width):
                    cells[i].text = plain(row[i]) if i < len(row) else ""
        else:
            paragraph = doc.add_paragraph()
            for text, bold, code in inline_runs(payload):
                run = paragraph.add_run(text)
                run.bold = bold
                if code:
                    run.font.name = "Courier New"
                    run.font.size = Pt(9)
    stamp = datetime(2026, 12, 31, 0, 0, 0)
    core = doc.core_properties
    core.created = stamp
    core.modified = stamp
    core.last_printed = stamp
    core.revision = 1
    doc.save(path)


class Pdf(FPDF):
    def header(self):
        pass

    def footer(self):
        self.set_y(-12)
        self.set_font("Helvetica", "I", 8)
        self.cell(0, 6, "ALTOMAGIC - halaman %d" % self.page_no(), align="C")


def write_pdf(blocks, path: str, title: str) -> None:
    pdf = Pdf(format="A4")
    pdf.set_creation_date(datetime(2026, 12, 31, 0, 0, 0))
    pdf.set_auto_page_break(True, margin=16)
    pdf.set_margins(16, 16, 16)
    pdf.add_page()
    usable = pdf.w - 32
    for kind, payload in blocks:
        if kind == "title":
            pdf.set_font("Helvetica", "B", 20)
            pdf.multi_cell(usable, 9, latin1(plain(payload)))
            pdf.ln(2)
        elif kind == "h1":
            pdf.ln(2)
            pdf.set_font("Helvetica", "B", 13)
            pdf.multi_cell(usable, 7, latin1(plain(payload)))
            pdf.ln(1)
        elif kind == "h2":
            pdf.set_font("Helvetica", "B", 11)
            pdf.multi_cell(usable, 6, latin1(plain(payload)))
        elif kind in ("bullet", "number"):
            pdf.set_font("Helvetica", "", 10)
            mark = "-" if kind == "bullet" else "*"
            pdf.multi_cell(usable, 5.4, "%s %s" % (mark, latin1(plain(payload))))
        elif kind == "code":
            pdf.set_font("Courier", "", 8)
            for line in payload:
                pdf.multi_cell(usable, 4.4, latin1(line))
            pdf.ln(1)
        elif kind == "table":
            width = max(len(row) for row in payload)
            weights = []
            for i in range(width):
                longest = max((len(plain(r[i])) for r in payload if i < len(r)), default=1)
                weights.append(min(max(longest, 6), 60))
            # Blend proportional and equal widths: a column of long folder names would
            # otherwise squeeze the short ones to nothing.
            total = sum(weights)
            cols = [usable * (0.55 * w / total + 0.45 / width) for w in weights]
            pdf.set_font("Helvetica", "", 8.5)
            for row in payload:
                heights = []
                for i in range(width):
                    text = latin1(plain(row[i])) if i < len(row) else ""
                    heights.append(len(pdf.multi_cell(cols[i], 4.6, text, dry_run=True, output="LINES")))
                height = max(heights) * 4.6
                if pdf.get_y() + height > pdf.h - 20:
                    pdf.add_page()
                x = pdf.l_margin
                y = pdf.get_y()
                for i in range(width):
                    text = latin1(plain(row[i])) if i < len(row) else ""
                    pdf.set_xy(x, y)
                    pdf.multi_cell(cols[i], 4.6, text, border=1)
                    x += cols[i]
                pdf.set_y(y + height)
            pdf.ln(2)
        else:
            pdf.set_font("Helvetica", "", 10)
            pdf.multi_cell(usable, 5.4, latin1(plain(payload)))
            pdf.ln(1)
    pdf.output(path)


def write_txt(blocks, path: str) -> None:
    """Plain text for copy-paste: no markdown marks, no HTML, wrapped at 78 columns."""
    out = []
    prev = None
    for kind, payload in blocks:
        if kind in ("title", "h1", "h2"):
            if out:
                out.append("")
            text = plain(payload)
            out.append(text)
            out.append("=" * min(len(text), 78) if kind == "title" else "-" * min(len(text), 78))
        elif kind == "para":
            out.append("")
            out.extend(textwrap.wrap(plain(payload), 78))
        elif kind == "bullet":
            if prev != "bullet":
                out.append("")
            out.extend(textwrap.wrap(plain(payload), 76, initial_indent="- ", subsequent_indent="  "))
        elif kind == "number":
            if prev != "number":
                out.append("")
            out.extend(textwrap.wrap(plain(payload), 76, initial_indent="* ", subsequent_indent="  "))
        elif kind == "table":
            out.append("")
            for row in payload:
                out.append(" | ".join(plain(c) for c in row))
        elif kind == "code":
            out.append("")
            out.extend(payload)
        if kind not in ("bullet", "number"):
            out.append("")
        prev = kind
    text = "\n".join(out)
    while "\n\n\n" in text:
        text = text.replace("\n\n\n", "\n\n")
    open(path, "w", encoding="utf-8").write(text.strip() + "\n")


def export(md_path: str, want_docx=True, want_pdf=True) -> None:
    blocks = parse(md_path)
    stem = md_path[:-3]
    title = next((plain(p) for k, p in blocks if k == "title"), os.path.basename(stem))
    if want_docx:
        write_docx(blocks, stem + ".docx")
    if want_pdf:
        write_pdf(blocks, stem + ".pdf", title)
    print("exported", stem)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("targets", nargs="+")
    ap.add_argument("--all", action="store_true", help="walk every .md under the folders")
    ap.add_argument("--no-pdf", action="store_true")
    ap.add_argument("--no-docx", action="store_true")
    args = ap.parse_args()

    files = []
    for target in args.targets:
        if os.path.isdir(target):
            files += sorted(glob.glob(os.path.join(target, "**", "*.md"), recursive=True))
        else:
            files.append(target)
    files = [f for f in files if not f.endswith("README.md") or args.all]
    for path in files:
        if args.all:
            stem = path[:-3]
            if not (os.path.exists(stem + ".docx") or os.path.exists(stem + ".pdf")):
                continue
        export(path, not args.no_docx, not args.no_pdf)


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Render the release-package markdown to PDF (reportlab) and DOCX (python-docx).

Usage:
    docrender.py <file.md> [--subtitle TEXT] [--cover] [--pdf] [--docx]

The markdown subset is the one the package uses: h1-h3, paragraphs, bullets,
numbered lists, pipe tables, fenced code, images, **bold**, *italic*, `code`.
"""

import argparse
import os
import re
import sys
import zipfile
from datetime import datetime

from reportlab import rl_config

# Fixed metadata and document ID: without this every render stamps the current time, so a
# PDF changes bytes on each run and the archive hashes recorded in MANIFEST-BACKUP.md can
# never settle.
rl_config.invariant = 1

from reportlab.lib import colors
from reportlab.lib.enums import TA_LEFT
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.platypus import (BaseDocTemplate, Frame, Image, KeepTogether,
                                PageBreak, PageTemplate, Paragraph, Preformatted,
                                Spacer, Table, TableStyle)

NAVY = colors.HexColor("#16324F")
BLUE = colors.HexColor("#1F4E79")
GREY = colors.HexColor("#6B7280")
RULE = colors.HexColor("#9DB2C6")
HEAD_BG = colors.HexColor("#DCE9F5")
CODE_BG = colors.HexColor("#F1F4F8")

FOOTER_NAME = "ALTOMAGIC"
VENDOR = "ALTOMEDIA"


def esc(text):
    return (text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))


def inline(text):
    """Markdown inline markup -> reportlab mini-html."""
    out = esc(text)
    # Code spans are lifted out before emphasis: a literal `*` inside backticks would
    # otherwise pair up with a star later in the line and leave an unclosed <i>.
    spans = []

    def keep(m):
        spans.append(m.group(1))
        return "\x00%d\x00" % (len(spans) - 1)

    out = re.sub(r"`([^`]+)`", keep, out)
    out = re.sub(r"\*\*([^*]+)\*\*", r"<b>\1</b>", out)
    out = re.sub(r"(?<!\*)\*([^*]+)\*(?!\*)", r"<i>\1</i>", out)
    out = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", r"\1", out)
    out = re.sub(r"\x00(\d+)\x00",
                 lambda m: '<font face="Courier" size="8.6">%s</font>' % spans[int(m.group(1))], out)
    return out.replace("@@BR@@", "<br/>")


def parse_blocks(md):
    """Yield (kind, payload) tuples."""
    lines = md.splitlines()
    i = 0
    para = []

    def flush():
        nonlocal para
        if para:
            # a line ending in two spaces is a markdown hard break
            parts = []
            for line in para:
                parts.append(line.strip())
                if line.endswith("  "):
                    parts.append("@@BR@@")
            text = " ".join(parts).replace(" @@BR@@ ", "@@BR@@").strip()
            text = text.replace("@@BR@@ ", "@@BR@@").replace(" @@BR@@", "@@BR@@")
            if text:
                blocks.append(("p", text))
            para = []

    blocks = []
    while i < len(lines):
        line = lines[i]
        stripped = line.strip()
        if stripped.startswith("```"):
            flush()
            lang = stripped[3:].strip()
            i += 1
            code = []
            while i < len(lines) and not lines[i].strip().startswith("```"):
                code.append(lines[i])
                i += 1
            blocks.append(("code", "\n".join(code)))
            i += 1
            continue
        if stripped.startswith("#"):
            flush()
            level = len(stripped) - len(stripped.lstrip("#"))
            blocks.append(("h%d" % min(level, 3), stripped[level:].strip()))
            i += 1
            continue
        m = re.match(r"^!\[([^\]]*)\]\(([^)]+)\)", stripped)
        if m:
            flush()
            blocks.append(("img", (m.group(1), m.group(2))))
            i += 1
            continue
        if stripped.startswith("|") and i + 1 < len(lines) and re.match(
                r"^\|[\s:|-]+\|$", lines[i + 1].strip()):
            flush()
            rows = []
            header = [c.strip() for c in stripped.strip("|").split("|")]
            i += 2
            while i < len(lines) and lines[i].strip().startswith("|"):
                rows.append([c.strip() for c in lines[i].strip().strip("|").split("|")])
                i += 1
            blocks.append(("table", (header, rows)))
            continue
        if re.match(r"^\s*[-*]\s+", line):
            flush()
            items = []
            while i < len(lines) and re.match(r"^\s*[-*]\s+", lines[i]):
                items.append(re.sub(r"^\s*[-*]\s+", "", lines[i]).strip())
                i += 1
            blocks.append(("ul", items))
            continue
        if re.match(r"^\s*\d+[.)]\s+", line):
            flush()
            items = []
            while i < len(lines) and re.match(r"^\s*\d+[.)]\s+", lines[i]):
                items.append(re.sub(r"^\s*\d+[.)]\s+", "", lines[i]).strip())
                i += 1
            blocks.append(("ol", items))
            continue
        if stripped.startswith(">"):
            flush()
            quote = []
            while i < len(lines) and lines[i].strip().startswith(">"):
                quote.append(lines[i].strip().lstrip(">").strip())
                i += 1
            blocks.append(("quote", " ".join(quote)))
            continue
        if not stripped:
            flush()
            i += 1
            continue
        para.append(line)
        i += 1
    flush()
    return blocks


def styles():
    base = getSampleStyleSheet()
    body = ParagraphStyle("body", parent=base["BodyText"], fontName="Helvetica",
                          fontSize=9.6, leading=13.6, textColor=colors.HexColor("#111827"),
                          alignment=TA_LEFT, spaceAfter=5)
    h2 = ParagraphStyle("h2", parent=body, fontName="Helvetica-Bold", fontSize=13.2,
                        leading=16, textColor=NAVY, spaceBefore=13, spaceAfter=6)
    h3 = ParagraphStyle("h3", parent=body, fontName="Helvetica-Bold", fontSize=10.8,
                        leading=13, textColor=BLUE, spaceBefore=9, spaceAfter=4)
    title = ParagraphStyle("title", parent=body, fontName="Helvetica-Bold", fontSize=20,
                           leading=24, textColor=NAVY, spaceAfter=4)
    sub = ParagraphStyle("sub", parent=body, fontName="Helvetica", fontSize=10.2,
                         textColor=GREY, spaceAfter=14)
    bullet = ParagraphStyle("bullet", parent=body, leftIndent=13, bulletIndent=3,
                            spaceAfter=2.5)
    code = ParagraphStyle("code", parent=body, fontName="Courier", fontSize=8.1,
                          leading=10.6, backColor=CODE_BG, borderPadding=(4, 5, 4, 5),
                          spaceBefore=3, spaceAfter=7)
    quote = ParagraphStyle("quote", parent=body, leftIndent=10, textColor=colors.HexColor("#374151"),
                           borderPadding=(3, 6, 3, 6), backColor=colors.HexColor("#F7F9FC"))
    cell = ParagraphStyle("cell", parent=body, fontSize=8.6, leading=11.2, spaceAfter=0,
                          wordWrap="CJK")
    cellh = ParagraphStyle("cellh", parent=cell, fontName="Helvetica-Bold", textColor=NAVY)
    return dict(body=body, h2=h2, h3=h3, title=title, sub=sub, bullet=bullet,
                code=code, quote=quote, cell=cell, cellh=cellh)


def build_pdf(md_path, out_path, subtitle, cover=False):
    md = open(md_path, encoding="utf-8").read()
    blocks = parse_blocks(md)
    st = styles()

    title = os.path.splitext(os.path.basename(md_path))[0]
    if blocks and blocks[0][0] == "h1":
        title = blocks[0][1]
        blocks = blocks[1:]

    story = []
    if cover:
        from reportlab.platypus import HRFlowable
        story.append(Spacer(1, 120))
        story.append(Paragraph("TUTORIAL LENGKAP", ParagraphStyle(
            "kick", parent=st["sub"], fontSize=10.5, textColor=BLUE)))
        story.append(Spacer(1, 6))
        story.append(Paragraph(inline(title), ParagraphStyle(
            "cover", parent=st["title"], fontSize=30, leading=36)))
        story.append(Spacer(1, 10))
        story.append(HRFlowable(width="38%", thickness=2.4, color=colors.HexColor("#35D6FF"),
                                spaceBefore=2, spaceAfter=12, hAlign="LEFT"))
        story.append(Paragraph(inline(subtitle), ParagraphStyle(
            "coversub", parent=st["sub"], fontSize=12.5, leading=17)))
        story.append(Spacer(1, 120))
        for line in (FOOTER_NAME + " - " + VENDOR, "Karawang, Jawa Barat, Indonesia", "2026"):
            story.append(Paragraph(line, ParagraphStyle(
                "coverby", parent=st["sub"], fontSize=10.5, spaceAfter=2)))
        story.append(PageBreak())
    else:
        story.append(Paragraph(inline(title), st["title"]))
        story.append(Paragraph(inline(subtitle), st["sub"]))

    for kind, payload in blocks:
        if kind == "h2":
            story.append(Paragraph(inline(payload), st["h2"]))
        elif kind == "h3":
            story.append(Paragraph(inline(payload), st["h3"]))
        elif kind == "p":
            story.append(Paragraph(inline(payload), st["body"]))
        elif kind == "quote":
            story.append(Paragraph(inline(payload), st["quote"]))
        elif kind == "code":
            story.append(Preformatted(payload, st["code"]))
        elif kind == "ul":
            for item in payload:
                story.append(Paragraph(inline(item), st["bullet"], bulletText="\u2022"))
        elif kind == "ol":
            for n, item in enumerate(payload, 1):
                story.append(Paragraph(inline(item), st["bullet"], bulletText="%d." % n))
        elif kind == "img":
            alt, src = payload
            path = src if os.path.isabs(src) else os.path.join(os.path.dirname(md_path), src)
            if os.path.exists(path):
                from PIL import Image as PILImage
                w, h = PILImage.open(path).size
                width = 150 * mm
                story.append(Spacer(1, 4))
                story.append(Image(path, width=width, height=width * h / w))
                if alt:
                    story.append(Paragraph(alt, ParagraphStyle(
                        "cap", parent=st["body"], fontSize=8.4, textColor=GREY,
                        alignment=1, spaceAfter=8)))
        elif kind == "table":
            header, rows = payload
            data = [[Paragraph(inline(c), st["cellh"]) for c in header]]
            for row in rows:
                row = row + [""] * (len(header) - len(row))
                data.append([Paragraph(inline(c), st["cell"]) for c in row])
            avail = A4[0] - 100
            weights = []
            for col in range(len(header)):
                longest_word = max([len(w) for w in header[col].split()] +
                                   [len(w) for r in rows if col < len(r)
                                    for w in r[col].split()] + [4])
                weights.append(max(6.0, min(longest_word + 2, 55)))
            total = sum(weights)
            widths = [avail * w / total for w in weights]
            table = Table(data, colWidths=widths, repeatRows=1, hAlign="LEFT")
            table.setStyle(TableStyle([
                ("BACKGROUND", (0, 0), (-1, 0), HEAD_BG),
                ("GRID", (0, 0), (-1, -1), 0.4, RULE),
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("LEFTPADDING", (0, 0), (-1, -1), 4),
                ("RIGHTPADDING", (0, 0), (-1, -1), 4),
                ("TOPPADDING", (0, 0), (-1, -1), 3),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 3),
                ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, colors.HexColor("#FAFBFD")]),
            ]))
            story.append(Spacer(1, 3))
            story.append(table)
            story.append(Spacer(1, 8))

    footer_text = "%s - %s - %s" % (FOOTER_NAME, VENDOR, title)

    def page(canvas, doc):
        canvas.saveState()
        canvas.setStrokeColor(colors.HexColor("#D5DCE5"))
        canvas.setLineWidth(0.5)
        canvas.line(50, 40, A4[0] - 50, 40)
        canvas.setFont("Helvetica", 7.6)
        canvas.setFillColor(GREY)
        canvas.drawString(50, 30, footer_text)
        canvas.drawRightString(A4[0] - 50, 30, "halaman %d" % doc.page)
        canvas.restoreState()

    doc = BaseDocTemplate(out_path, pagesize=A4, leftMargin=50, rightMargin=50,
                          topMargin=52, bottomMargin=52, title=title,
                          author=VENDOR, subject=subtitle)
    frame = Frame(50, 52, A4[0] - 100, A4[1] - 104, id="body")
    doc.addPageTemplates([PageTemplate(id="page", frames=[frame], onPage=page)])
    doc.build(story)
    return out_path


def normalise_docx(path):
    """Rewrite the .docx zip with fixed entry timestamps so a render is reproducible."""
    with zipfile.ZipFile(path) as src:
        items = [(i.filename, src.read(i.filename)) for i in src.infolist()]
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as dst:
        for name, data in items:
            info = zipfile.ZipInfo(name, date_time=(2026, 12, 31, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            dst.writestr(info, data)


def build_docx(md_path, out_path, subtitle, cover=False):
    from docx import Document
    from docx.shared import Pt, RGBColor

    md = open(md_path, encoding="utf-8").read()
    blocks = parse_blocks(md)
    title = os.path.splitext(os.path.basename(md_path))[0]
    if blocks and blocks[0][0] == "h1":
        title = blocks[0][1]
        blocks = blocks[1:]

    doc = Document()
    normal = doc.styles["Normal"]
    normal.font.name = "Calibri"
    normal.font.size = Pt(10)

    head = doc.add_heading(title, level=0)
    doc.add_paragraph(subtitle)

    for kind, payload in blocks:
        if kind == "h2":
            doc.add_heading(payload, level=1)
        elif kind == "h3":
            doc.add_heading(payload, level=2)
        elif kind == "p":
            for part in payload.split("@@BR@@"):
                doc.add_paragraph(re.sub(r"[`*]", "", part).strip())
        elif kind == "quote":
            p = doc.add_paragraph(re.sub(r"[`*]", "", payload).replace("@@BR@@", " "))
            p.style = doc.styles["Quote"]
        elif kind == "code":
            p = doc.add_paragraph(payload)
            p.style = doc.styles["No Spacing"]
            for run in p.runs:
                run.font.name = "Consolas"
                run.font.size = Pt(8.5)
        elif kind == "ul":
            for item in payload:
                doc.add_paragraph(re.sub(r"[`*]", "", item), style="List Bullet")
        elif kind == "ol":
            for item in payload:
                doc.add_paragraph(re.sub(r"[`*]", "", item), style="List Number")
        elif kind == "img":
            alt, src = payload
            path = src if os.path.isabs(src) else os.path.join(os.path.dirname(md_path), src)
            if os.path.exists(path):
                doc.add_picture(path, width=None)
                if alt:
                    doc.add_paragraph(alt)
        elif kind == "table":
            header, rows = payload
            table = doc.add_table(rows=1, cols=len(header))
            table.style = "Table Grid"
            for n, cell_text in enumerate(header):
                cell = table.rows[0].cells[n]
                cell.text = re.sub(r"[`*]", "", cell_text)
                for run in cell.paragraphs[0].runs:
                    run.bold = True
            for row in rows:
                cells = table.add_row().cells
                for n in range(len(header)):
                    cells[n].text = re.sub(r"[`*]", "", row[n]) if n < len(row) else ""

    stamp = datetime(2026, 12, 31, 0, 0, 0)
    core = doc.core_properties
    core.created = stamp
    core.modified = stamp
    core.last_printed = stamp
    core.revision = 1
    doc.save(out_path)
    normalise_docx(out_path)
    return out_path


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("md")
    ap.add_argument("--subtitle", default="")
    ap.add_argument("--cover", action="store_true")
    ap.add_argument("--pdf", action="store_true")
    ap.add_argument("--docx", action="store_true")
    args = ap.parse_args()
    md = os.path.abspath(args.md)
    base = os.path.splitext(md)[0]
    subtitle = args.subtitle or ("ALTOMAGIC - %s" % VENDOR)
    made = []
    if args.pdf or not (args.pdf or args.docx):
        made.append(build_pdf(md, base + ".pdf", subtitle, args.cover))
    if args.docx or not (args.pdf or args.docx):
        made.append(build_docx(md, base + ".docx", subtitle, args.cover))
    for m in made:
        print("wrote", m)


if __name__ == "__main__":
    sys.exit(main())

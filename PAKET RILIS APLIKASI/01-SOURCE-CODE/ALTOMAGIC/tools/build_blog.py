#!/usr/bin/env python3
"""Render the blog articles of the release package into the site's HTML shell.

The articles live as plain `.txt` next to their `.html`. This tool keeps the shell (head,
style, header, footer) of the existing page and rebuilds only the body from the text, so a
corrected number in the `.txt` reaches the published site.

    python3 tools/build_blog.py "PAKET RILIS APLIKASI/09-WEBSITE-BLOG/artikel/10-pengumuman-rilis"
"""
from __future__ import annotations

import html
import re
import sys

LINK = {
    "kebijakan privasi": "../halaman/privacy-policy.html",
    "halaman kontak": "../halaman/contact.html",
    "kontak": "../halaman/contact.html",
    "troubleshooting": "09-troubleshooting.html",
    "riwayat versi": "08-riwayat-versi.html",
    "panduan setiap pedal": "06-panduan-setiap-pedal.html",
    "syarat": "../halaman/terms.html",
}

SECTION_IDS = {}


def slug(text: str) -> str:
    s = re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")
    return s


def esc(text: str) -> str:
    return html.escape(text, quote=False)


def inline(text: str) -> str:
    out = esc(text)
    out = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", out)
    for label, href in LINK.items():
        out = out.replace(label, '<a href="%s">%s</a>' % (href, label), 1)
    return out


def parse_txt(path: str):
    lines = open(path, encoding="utf-8").read().splitlines()
    title = lines[0].strip()
    lines = lines[1:]
    desc, meta_line, intro = "", "", []
    body = []
    i = 0
    while i < len(lines):
        line = lines[i]
        if line.startswith("Ringkasan untuk kolom"):
            i += 1
            desc = lines[i].strip()
        elif line.startswith("Diterbitkan "):
            meta_line = line.strip()
        elif line.startswith("[SISIPKAN GAMBAR:"):
            m = re.match(r"\[SISIPKAN GAMBAR: ([^ ]+) - (.+)\]", line.strip())
            body.append(("figure", m.group(1), m.group(2)))
        elif set(line.strip()) and set(line.strip()) <= set("=-") and len(line.strip()) > 3:
            pass
        elif line.strip():
            body.append(("line", line.strip(), None))
        else:
            body.append(("blank", "", None))
        i += 1
    return title, desc, meta_line, body


def prev_line(body, idx):
    for j in range(idx - 1, -1, -1):
        if body[j][0] != "blank":
            return body[j]
    return None


def is_table_start(body, idx):
    if idx + 2 >= len(body):
        return False
    a, b = body[idx], body[idx + 1]
    if a[0] != "line" or b[0] != "line":
        return False
    return bool(re.fullmatch(r"[- ]+(\|[- ]+)+", b[1]))


def render(title: str, body) -> str:
    out = []
    toc = []
    i = 0
    para = []

    def flush():
        if para:
            out.append("<p>%s</p>" % inline(" ".join(para)))
            para.clear()

    while i < len(body):
        kind = body[i][0]
        if kind == "figure":
            flush()
            src, alt = body[i][1], body[i][2]
            out.append('<figure><img src="../%s" alt="%s" loading="lazy" width="1200" '
                       'height="630"><figcaption>%s</figcaption></figure>'
                       % (src, esc(alt), esc(alt)))
            i += 1
            continue
        text = body[i][1]
        if is_table_start(body, i):
            flush()
            header = [c.strip() for c in text.strip("|").split("|")]
            i += 2
            rows = []
            while i < len(body) and body[i][0] == "line" and "|" in body[i][1]:
                rows.append([c.strip() for c in body[i][1].strip("|").split("|")])
                i += 1
            table = ["<table><thead><tr>"]
            table += ["<th>%s</th>" % esc(c) for c in header]
            table.append("</tr></thead><tbody>")
            for row in rows:
                table.append("<tr>%s</tr>" % "".join("<td>%s</td>" % inline(c) for c in row))
            table.append("</tbody></table>")
            out.append("".join(table))
            continue
        if text.startswith("- "):
            flush()
            items = []
            while i < len(body) and body[i][0] == "line" and body[i][1].startswith("- "):
                items.append("<li>%s</li>" % inline(body[i][1][2:]))
                i += 1
            out.append("<ul>%s</ul>" % "".join(items))
            continue
        if text.startswith("$ ") or text.startswith("sha256sum") or text.startswith("package: "):
            flush()
            code = []
            while i < len(body) and body[i][0] == "line" and (
                    body[i][1].startswith("$ ") or body[i][1].startswith("sha256sum")
                    or body[i][1].startswith("package: ") or body[i][1].startswith("  ")
                    or body[i][1].startswith("Verifies") or body[i][1].startswith("Verified")):
                code.append(body[i][1])
                i += 1
            out.append("<pre><code>%s</code></pre>" % esc("\n".join(code)))
            continue
        if kind == "blank":
            flush()
            i += 1
            continue
        # A heading is a standalone line between two blank lines that reads as a title:
        # short, no sentence punctuation, and no table pipe.
        alone = (prev_line(body, i) is None or body[i - 1][0] == "blank") and (
            i + 1 >= len(body) or body[i + 1][0] in ("blank", "figure"))
        title_like = (len(text) < 90 and not text.endswith((".", ":", ";")) and "|" not in text
                      and not text.startswith("- "))
        if alone and title_like and text.endswith("?"):
            flush()
            out.append('<h3 id="%s">%s</h3>' % (slug(text), esc(text)))
            i += 1
            continue
        if alone and title_like and " " not in text:
            # A single word is a label inside a section ("Diubah", "Diperbaiki").
            flush()
            out.append("<p><strong>%s</strong></p>" % esc(text))
            i += 1
            continue
        if alone and title_like:
            flush()
            ident = slug(text)
            out.append('<h2 id="%s">%s</h2>' % (ident, esc(text)))
            toc.append((ident, text))
            i += 1
            continue
        para.append(text)
        i += 1
    flush()
    return "\n".join(out), toc


def build(stem: str) -> None:
    title, desc, meta_line, body = parse_txt(stem + ".txt")
    page = open(stem + ".html", encoding="utf-8").read()
    head = page.split('<main><div class="wrap">')[0]
    foot = page[page.index("</div></main>"):]
    head = re.sub(r"<title>.*?</title>", "<title>%s</title>" % esc(title), head, count=1)
    head = re.sub(r'(<meta name="description" content=")[^"]*(")',
                  lambda m: m.group(1) + esc(desc) + m.group(2), head, count=1)
    head = re.sub(r'("og:title" content=")[^"]*(")',
                  lambda m: m.group(1) + esc(title) + m.group(2), head, count=1)
    head = re.sub(r'("og:description" content=")[^"]*(")',
                  lambda m: m.group(1) + esc(desc) + m.group(2), head, count=1)
    head = re.sub(r'("twitter:title" content=")[^"]*(")',
                  lambda m: m.group(1) + esc(title) + m.group(2), head, count=1)
    head = re.sub(r'("twitter:description" content=")[^"]*(")',
                  lambda m: m.group(1) + esc(desc) + m.group(2), head, count=1)
    head = re.sub(r'"headline":"[^"]*"', '"headline":"%s"' % title.replace('"', "'"), head, count=1)
    head = re.sub(r'"description":"[^"]*"', '"description":"%s"' % desc.replace('"', "'"), head, count=1)

    rendered, toc = render(title, body)
    toc_html = ""
    if toc:
        toc_html = ('<details class="card toc"><summary><strong>Isi artikel</strong> (%d bagian)'
                    '</summary><div class="toc-list">\n' % len(toc)
                    + "".join('<a href="#%s">%s</a>\n' % (i, esc(t)) for i, t in toc)
                    + "</div></details>\n")
    meta_html = ""
    if meta_line:
        meta_html = '<p class="meta">%s</p>\n' % esc(meta_line).replace("·", "&middot;")
    h1 = '<h1 id="%s">%s</h1>\n' % (slug(title), esc(title))
    open(stem + ".html", "w", encoding="utf-8").write(
        head + '<main><div class="wrap">\n' + meta_html + h1 + toc_html + rendered + "\n" + foot)
    print("built", stem + ".html", "sections:", len(toc))


if __name__ == "__main__":
    for stem in sys.argv[1:]:
        build(stem)

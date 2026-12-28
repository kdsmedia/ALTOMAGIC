#!/usr/bin/env python3
"""Turn the blog articles into plain-text files that can be pasted into a CMS.

    python3 tools/articles_to_txt.py

Reads every PAKET RILIS APLIKASI/09-WEBSITE-BLOG/artikel/*.html and writes the
same name with .txt: title, meta line, body paragraphs, section headings on
their own line, tables as pipe rows, lists as "- item", and an explicit
[GAMBAR: ...] marker wherever the HTML had a figure.
"""

import glob
import html
import os
import re
from html.parser import HTMLParser

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "PAKET RILIS APLIKASI",
                    "09-WEBSITE-BLOG", "artikel")
SKIP_TAGS = {"script", "style", "nav", "header", "footer", "svg"}
BLOCK_TAGS = {"p", "div", "section", "article", "blockquote", "pre", "figure", "figcaption",
              "ul", "ol", "table", "tr", "h1", "h2", "h3", "h4"}


class ArticleParser(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.depth_skip = 0
        self.in_main = 0
        self.out = []          # list of (kind, text)
        self.buffer = []
        self.kind = None
        self.list_depth = 0
        self.row = []
        self.table_rows = []
        self.in_table = 0
        self.in_cell = 0
        self.heading = None
        self.figure_caption = None
        self.in_figcaption = False
        self.toc = False
        self.stack = []

    def flush(self, kind=None):
        text = re.sub(r"\s+", " ", "".join(self.buffer)).strip()
        self.buffer = []
        kind = kind or self.kind
        if not text:
            return
        if kind == "li":
            self.out.append(("li", text))
        elif kind == "caption":
            self.out.append(("figcaption", text))
        else:
            self.out.append(("p", text))
        self.kind = None

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag in SKIP_TAGS:
            self.depth_skip += 1
            return
        if self.depth_skip:
            return
        if tag == "main":
            self.in_main = 1
            return
        if not self.in_main:
            return
        self.stack.append(tag)
        if attrs.get("class", "").startswith("toc"):
            self.toc = True
            self.toc_tag = tag
        if tag in ("h1", "h2", "h3", "h4"):
            self.flush()
            self.heading = tag
            self.buffer = []
            self.kind = "heading"
        elif tag == "p":
            self.flush()
            self.kind = "p"
        elif tag == "blockquote":
            self.flush()
            self.kind = "quote"
        elif tag == "li":
            self.flush()
            self.kind = "li"
        elif tag == "tr":
            self.flush()
            self.row = []
        elif tag in ("td", "th"):
            self.flush()
            self.in_cell += 1
            self.buffer = []
        elif tag == "table":
            self.flush()
            self.in_table += 1
            self.table_rows = []
        elif tag == "figcaption":
            self.in_figcaption = True
            self.buffer = []
            self.kind = "caption"
        elif tag == "img":
            src = attrs.get("src", "")
            alt = attrs.get("alt", "")
            if src:
                self.out.append(("img", (src.lstrip("./"), alt)))

    def handle_endtag(self, tag):
        if self.stack and self.stack[-1] == tag:
            self.stack.pop()
            if self.toc and getattr(self, "toc_tag", None) == tag:
                self.toc = False
        if tag in SKIP_TAGS:
            self.depth_skip = max(0, self.depth_skip - 1)
            return
        if self.depth_skip or not self.in_main:
            return
        if tag == "main":
            self.flush()
            self.in_main = 0
            return
        if tag in ("h1", "h2", "h3", "h4"):
            text = re.sub(r"\s+", " ", "".join(self.buffer)).strip()
            self.buffer = []
            if text:
                self.out.append((tag, text))
            self.heading = None
        elif tag in ("td", "th"):
            self.in_cell = max(0, self.in_cell - 1)
            text = re.sub(r"\s+", " ", "".join(self.buffer)).strip()
            self.buffer = []
            if text:
                self.row.append(text)
        elif tag == "tr":
            if self.row:
                self.table_rows.append(self.row)
            self.row = []
        elif tag == "table":
            if self.table_rows:
                self.out.append(("table", self.table_rows))
            self.table_rows = []
            self.in_table = max(0, self.in_table - 1)
        elif tag == "figcaption":
            self.in_figcaption = False
            text = re.sub(r"\s+", " ", "".join(self.buffer)).strip()
            self.buffer = []
            if text:
                if self.out and self.out[-1][0] == "img":
                    src_path, alt = self.out[-1][1]
                    self.out[-1] = ("img", (src_path, text))
                else:
                    self.out.append(("figcaption", text))
        elif tag == "li":
            self.flush("li")
        elif tag == "blockquote":
            self.flush("quote")
        elif tag in BLOCK_TAGS:
            self.flush()

    def handle_data(self, data):
        if self.depth_skip or not self.in_main or self.toc:
            return
        if self.heading or self.kind or self.in_cell or self.in_figcaption:
            self.buffer.append(data)


def render(path):
    src = open(path, encoding="utf-8").read()
    parser = ArticleParser()
    parser.feed(src)
    title = re.search(r"<title>(.*?)</title>", src, re.S)
    title = html.unescape(title.group(1)).strip() if title else os.path.basename(path)
    description = re.search(r'<meta name="description" content="([^"]*)"', src)

    lines = [title, "=" * min(len(title), 90), ""]
    if description:
        lines += ["Ringkasan untuk kolom deskripsi/meta:", html.unescape(description.group(1)), ""]

    seen_title = False
    previous = None
    for kind, value in parser.out:
        if previous == "li" and kind != "li":
            lines.append("")
        previous = kind
        if kind == "p" and re.match(r"^Isi artikel \(\d+ bagian\)$", value):
            continue
        if kind == "h1":
            if seen_title or value.strip() == title.strip():
                seen_title = True
                continue
            lines += [value, ""]
            continue
        if kind in ("h2", "h3", "h4"):
            lines += ["", value, ""]
        elif kind == "p":
            lines += [value, ""]
        elif kind == "quote":
            lines += [value, ""]
        elif kind == "li":
            lines += ["- " + value]
        elif kind == "figcaption":
            lines += ["[KETERANGAN GAMBAR: %s]" % value, ""]
        elif kind == "img":
            src_path, alt = value
            lines += ["[SISIPKAN GAMBAR: %s%s]" % (src_path, (" - " + alt) if alt else "")]
        elif kind == "table":
            rows = value
            lines += [" | ".join(rows[0]), " | ".join("-" * max(3, len(c)) for c in rows[0])]
            for row in rows[1:]:
                lines.append(" | ".join(row))
            lines.append("")

    text = "\n".join(lines)
    text = re.sub(r"\n{3,}", "\n\n", text).strip() + "\n"
    return text


def main():
    for path in sorted(glob.glob(os.path.join(ROOT, "*.html"))):
        out = path[:-5] + ".txt"
        open(out, "w", encoding="utf-8").write(render(path))
        print("wrote", os.path.basename(out), os.path.getsize(out), "bytes")


if __name__ == "__main__":
    main()

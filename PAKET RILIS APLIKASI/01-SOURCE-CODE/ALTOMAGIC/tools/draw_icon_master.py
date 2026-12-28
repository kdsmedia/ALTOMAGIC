#!/usr/bin/env python3
"""Draw the ALTOMAGIC master icon (neon plate + monogram A + guitar + waveform).

The result is a 1024x1024 RGBA master that `tools/make_icons.py` turns into every
launcher density and the Play Store assets. Replace it with the artwork file when
the original master is available.
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

S = 1024
ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "ALTOMEDIA/branding/altomagic-icon-source.png"

CYAN = (0, 229, 255)
BLUE = (60, 140, 255)
VIOLET = (176, 107, 255)
MAGENTA = (226, 90, 220)
ORANGE = (255, 123, 0)
AMBER = (255, 190, 60)


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def gradient(size, stops, horizontal=True):
    """stops: list of (position 0..1, colour)."""
    img = Image.new("RGB", (size, size))
    draw = ImageDraw.Draw(img)
    for i in range(size):
        t = i / (size - 1)
        for j in range(len(stops) - 1):
            p0, c0 = stops[j]
            p1, c1 = stops[j + 1]
            if p0 <= t <= p1:
                colour = lerp(c0, c1, (t - p0) / max(1e-6, p1 - p0))
                break
        else:
            colour = stops[-1][1]
        if horizontal:
            draw.line([(i, 0), (i, size)], fill=colour)
        else:
            draw.line([(0, i), (size, i)], fill=colour)
    return img


def glow(layer, radius, strength=1.0):
    blurred = layer.filter(ImageFilter.GaussianBlur(radius))
    if strength != 1.0:
        blurred = blurred.point(lambda v: int(min(255, v * strength)))
    return blurred


def rounded_stroke_mask(size, inset, radius, width):
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    for i in range(width):
        d.rounded_rectangle(
            (inset + i, inset + i, size - inset - i, size - inset - i),
            radius=radius - i,
            outline=255,
            width=1,
        )
    return mask


def font(size, bold=True):
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    ]
    for path in candidates:
        if Path(path).exists():
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def main() -> None:
    base = Image.new("RGBA", (S, S), (11, 12, 16, 255))

    # --- plate
    plate_mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(plate_mask).rounded_rectangle(
        (56, 56, S - 56, S - 56), radius=196, fill=255
    )
    plate = gradient(S, [(0.0, (28, 32, 38)), (0.55, (20, 23, 28)), (1.0, (13, 15, 19))], horizontal=False)
    base.paste(plate, (0, 0), plate_mask)

    inner = Image.new("L", (S, S), 0)
    ImageDraw.Draw(inner).rounded_rectangle(
        (72, 72, S - 72, S - 72), radius=182, outline=90, width=2
    )
    base.paste(Image.new("RGBA", (S, S), (58, 66, 78, 255)), (0, 0), inner)

    # --- neon rim
    rim = rounded_stroke_mask(S, 58, 196, 7)
    rim_colour = gradient(
        S,
        [(0.0, CYAN), (0.35, BLUE), (0.6, VIOLET), (0.82, MAGENTA), (1.0, ORANGE)],
        horizontal=False,
    ).convert("RGBA")
    rim_colour.putalpha(rim)
    base.alpha_composite(glow(rim_colour, 26, 1.6))
    base.alpha_composite(glow(rim_colour, 10, 1.2))
    base.alpha_composite(rim_colour)

    # --- gauge ring behind the monogram
    gauge = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    gd = ImageDraw.Draw(gauge)
    cx = cy = S // 2
    gd.ellipse((cx - 330, cy - 330, cx + 330, cy + 330), fill=(15, 17, 21, 235))
    gd.ellipse((cx - 330, cy - 330, cx + 330, cy + 330), outline=(44, 50, 58, 255), width=3)
    gd.ellipse((cx - 268, cy - 268, cx + 268, cy + 268), outline=(34, 39, 46, 255), width=2)
    for i in range(72):
        import math

        angle = math.radians(i * 5 - 90)
        inner_r, outer_r = 300, 320 if i % 6 == 0 else 310
        gd.line(
            [
                (cx + inner_r * math.cos(angle), cy + inner_r * math.sin(angle)),
                (cx + outer_r * math.cos(angle), cy + outer_r * math.sin(angle)),
            ],
            fill=(70, 78, 90, 255) if i % 6 == 0 else (48, 54, 62, 255),
            width=3 if i % 6 == 0 else 2,
        )
    arcs = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ad = ImageDraw.Draw(arcs)
    ad.arc((cx - 246, cy - 246, cx + 246, cy + 246), 150, 320, fill=CYAN + (255,), width=6)
    ad.arc((cx - 246, cy - 246, cx + 246, cy + 246), 330, 460, fill=ORANGE + (255,), width=6)
    gauge.alpha_composite(glow(arcs, 14, 1.7))
    gauge.alpha_composite(arcs)
    base.alpha_composite(gauge)

    # --- guitar neck (behind the A)
    neck = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    nd = ImageDraw.Draw(neck)
    neck_poly = [(786, 190), (856, 236), (566, 762), (496, 716)]
    nd.polygon(neck_poly, fill=(31, 34, 41, 255))
    nd.line([neck_poly[0], neck_poly[3]], fill=(104, 112, 130, 255), width=4)
    nd.line([neck_poly[1], neck_poly[2]], fill=(104, 112, 130, 255), width=4)
    for i in range(1, 9):
        t = i / 9
        x0 = neck_poly[0][0] + (neck_poly[3][0] - neck_poly[0][0]) * t
        y0 = neck_poly[0][1] + (neck_poly[3][1] - neck_poly[0][1]) * t
        x1 = neck_poly[1][0] + (neck_poly[2][0] - neck_poly[1][0]) * t
        y1 = neck_poly[1][1] + (neck_poly[2][1] - neck_poly[1][1]) * t
        nd.line([(x0, y0), (x1, y1)], fill=(72, 80, 98, 255), width=3)
    for i in range(6):
        t = 0.08 + i * 0.15
        x0 = neck_poly[0][0] + (neck_poly[3][0] - neck_poly[0][0]) * t + 9
        y0 = neck_poly[0][1] + (neck_poly[3][1] - neck_poly[0][1]) * t
        x1 = neck_poly[1][0] + (neck_poly[2][0] - neck_poly[1][0]) * t - 9
        y1 = neck_poly[1][1] + (neck_poly[2][1] - neck_poly[1][1]) * t
        nd.line([(x0, y0), (x1, y1)], fill=(184, 194, 212, 255), width=2)
    head = [(742, 92), (884, 176), (846, 246), (704, 162)]
    nd.polygon(head, fill=(36, 39, 47, 255), outline=(160, 170, 190, 255))
    for i in range(3):
        px = 766 + i * 26
        py = 108 + i * 16
        nd.ellipse((px, py, px + 18, py + 18), fill=(208, 216, 232, 255))
        nd.ellipse((px + 46, py + 34, px + 64, py + 52), fill=(208, 216, 232, 255))
    base.alpha_composite(neck)

    # --- waveform behind the monogram
    wave = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wave)
    heights = [24, 46, 74, 104, 142, 104, 74, 50, 76, 116, 84, 48, 32, 54, 94, 124, 82, 52, 34]
    x = 232
    for i, h in enumerate(heights):
        t = i / (len(heights) - 1)
        colour = lerp(CYAN, VIOLET, t / 0.55) if t < 0.55 else lerp(VIOLET, ORANGE, (t - 0.55) / 0.45)
        wd.rounded_rectangle((x, cy - h // 2, x + 12, cy + h // 2), radius=6, fill=colour + (255,))
        x += 29
    base.alpha_composite(glow(wave, 12, 1.2))
    base.alpha_composite(wave)

    # --- monogram A
    mono = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    md = ImageDraw.Draw(mono)
    md.polygon(
        [
            (512, 244), (694, 772), (626, 772),
            (512, 392), (398, 772), (330, 772),
        ],
        fill=(255, 255, 255, 255),
    )
    md.polygon([(404, 612), (620, 612), (652, 684), (372, 684)], fill=(255, 255, 255, 255))
    mono_grad = gradient(
        S,
        [(0.0, CYAN), (0.3, CYAN), (0.48, VIOLET), (0.68, MAGENTA), (0.86, ORANGE), (1.0, AMBER)],
        horizontal=False,
    ).convert("RGBA")
    mono_grad.putalpha(mono.split()[3])
    base.alpha_composite(glow(mono_grad, 18, 1.15))
    base.alpha_composite(mono_grad)

    # --- wordmark
    draw = ImageDraw.Draw(base)
    text_font = font(46)
    label = "A L T O M A G I C"
    width = draw.textlength(label, font=text_font)
    draw.text(((S - width) / 2, 872), label, font=text_font, fill=(206, 214, 224, 255))

    OUT.parent.mkdir(parents=True, exist_ok=True)
    base.save(OUT, "PNG", optimize=True)
    print(f"wrote {OUT.relative_to(ROOT)} {base.size[0]}x{base.size[1]}")


if __name__ == "__main__":
    main()

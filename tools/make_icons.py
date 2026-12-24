#!/usr/bin/env python3
"""Build every ALTOMAGIC icon size from one square master image.

Usage:
    python3 tools/make_icons.py ALTOMEDIA/branding/altomagic-icon-source.png

Outputs:
    app/src/main/res/mipmap-*/ic_launcher.png             legacy launcher icons
    app/src/main/res/mipmap-*/ic_launcher_round.png       round launcher icons
    app/src/main/res/mipmap-*/ic_launcher_foreground.png  adaptive foreground (108dp)
    app/src/main/res/mipmap-*/ic_launcher_background.png  adaptive background (108dp)
    ALTOMEDIA/play-store-icon-512.png                     Play Store listing icon
    ALTOMEDIA/play-store-feature-graphic-1024x500.png     Play Store feature graphic
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
OUT = ROOT / "ALTOMEDIA"

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
BACKGROUND = (10, 12, 16, 255)
SAFE_ZONE = 80 / 108  # the plate border must survive the launcher mask


def square(path: Path) -> Image.Image:
    img = Image.open(path).convert("RGBA")
    side = min(img.size)
    left = (img.width - side) // 2
    top = (img.height - side) // 2
    return img.crop((left, top, left + side, top + side))


def resize(img: Image.Image, size: int) -> Image.Image:
    return img.resize((size, size), Image.LANCZOS)


def rounded_mask(size: int, radius_ratio: float = 0.225) -> Image.Image:
    big = size * 4
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, big - 1, big - 1), radius=int(big * radius_ratio), fill=255
    )
    return mask.resize((size, size), Image.LANCZOS)


def circle_mask(size: int) -> Image.Image:
    big = size * 4
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, big - 1, big - 1), fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def flatten(img: Image.Image) -> Image.Image:
    canvas = Image.new("RGB", img.size, BACKGROUND[:3])
    canvas.paste(img, (0, 0), img)
    return canvas


def write(img: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, "PNG", optimize=True)
    print(f"  {path.relative_to(ROOT)}  {img.size[0]}x{img.size[1]}")


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        print(__doc__)
        return 1
    source = square(Path(argv[1]))

    for density, size in LEGACY.items():
        # Legacy icons get the plate's own rounded silhouette, not a full square.
        icon = resize(source, size)
        icon.putalpha(rounded_mask(size, 0.20))
        write(icon, RES / f"mipmap-{density}/ic_launcher.png")
        round_icon = icon.copy()
        round_icon.putalpha(circle_mask(size))
        write(round_icon, RES / f"mipmap-{density}/ic_launcher_round.png")

    for density, canvas_size in ADAPTIVE.items():
        background = Image.new("RGBA", (canvas_size, canvas_size), BACKGROUND)
        write(background, RES / f"mipmap-{density}/ic_launcher_background.png")
        art = int(round(canvas_size * SAFE_ZONE))
        art += art % 2
        foreground = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
        offset = (canvas_size - art) // 2
        foreground.paste(resize(source, art), (offset, offset))
        write(foreground, RES / f"mipmap-{density}/ic_launcher_foreground.png")

    # In-app logo: the same artwork the launcher uses, so nothing is redrawn by hand.
    # The plate is masked to its own rounded square so it sits on any background.
    logo = resize(source, 512)
    logo.putalpha(rounded_mask(512, 0.20))
    write(logo, RES / "drawable-nodpi/altomagic_logo.png")

    store = resize(source, 512)
    store.putalpha(rounded_mask(512))
    write(flatten(store), OUT / "play-store-icon-512.png")

    feature = Image.new("RGB", (1024, 500), BACKGROUND[:3])
    glow = resize(source, 420).filter(ImageFilter.GaussianBlur(28))
    feature.paste(glow, (70, 40), glow)
    feature.paste(flatten(resize(source, 360)), (90, 70))
    draw = ImageDraw.Draw(feature)
    draw.text((520, 190), "ALTOMAGIC", fill=(240, 245, 250))
    draw.text((520, 250), "MULTI-FX GUITAR PROCESSOR", fill=(255, 123, 0))
    write(feature, OUT / "play-store-feature-graphic-1024x500.png")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))

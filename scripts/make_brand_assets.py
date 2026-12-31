#!/usr/bin/env python3
"""Draws ForHerNT's monochrome desktop wallpaper into app/assets/forhernt-wallpaper.jpg.

The picture is built here instead of checked in as an opaque download, so the mark and the
palette can be changed in one place. It needs Pillow and NumPy.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 3200, 1800
OUT = Path(__file__).resolve().parent.parent / "app" / "assets" / "forhernt-wallpaper.jpg"

# The heart and the prompt cut out of it, in the 108-unit grid of ic_launcher_foreground.xml.
HEART = [
    (54, 82),
    (54, 82), (24, 65), (24, 45.5),
    (24, 35.5), (32, 28.5), (41, 28.5),
    (47, 28.5), (51.5, 31.8), (54, 36.2),
    (56.5, 31.8), (61, 28.5), (67, 28.5),
    (76, 28.5), (84, 35.5), (84, 45.5),
    (84, 65), (54, 82), (54, 82),
]
CHEVRON = [(44, 50), (52, 56), (44, 62), (41.48, 58.64), (45, 56), (41.48, 53.36)]
UNDERSCORE = [(55.5, 59.9), (64.5, 59.9), (64.5, 64.1), (55.5, 64.1)]


def cubic(p0, p1, p2, p3, steps=28):
    out = []
    for i in range(1, steps + 1):
        t = i / steps
        u = 1 - t
        x = u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0]
        y = u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1]
        out.append((x, y))
    return out


def heart_points():
    points = []
    start = (54, 82)
    segments = [
        ((54, 82), (24, 65), (24, 45.5)),
        ((24, 35.5), (32, 28.5), (41, 28.5)),
        ((47, 28.5), (51.5, 31.8), (54, 36.2)),
        ((56.5, 31.8), (61, 28.5), (67, 28.5)),
        ((76, 28.5), (84, 35.5), (84, 45.5)),
        ((84, 65), (54, 82), (54, 82)),
    ]
    p = start
    for c1, c2, end in segments:
        points.extend(cubic(p, c1, c2, end))
        p = end
    return points


def mark_mask(width, height, ox, oy, scale, ss=4):
    """White mark, transparent cutouts, antialiased by supersampling."""
    box = (int(width * ss), int(height * ss))
    mask = Image.new("L", box, 0)
    draw = ImageDraw.Draw(mask)

    def at(p):
        return ((ox + (p[0] - 54) * scale) * ss, (oy + (p[1] - 54) * scale) * ss)

    draw.polygon([at(p) for p in heart_points()], fill=255)
    draw.polygon([at(p) for p in CHEVRON], fill=0)
    draw.polygon([at(p) for p in UNDERSCORE], fill=0)
    return mask.resize((width, height), Image.Resampling.LANCZOS)


def background():
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    # Quiet graphite base with a soft light behind the mark; monochrome throughout.
    cx, cy = W * 0.725, H * 0.43
    dx = (xx - cx) / (W * 0.52)
    dy = (yy - cy) / (H * 0.80)
    radial = np.clip(1.0 - np.sqrt(dx * dx + dy * dy), 0.0, 1.0) ** 2.1
    vertical = (1.0 - yy / H) * 5.0
    value = 7.0 + radial * 29.0 + vertical
    # Faint large rings behind the mark, drawn analytically so they stay smooth.
    dist = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    for radius, alpha in ((410, 0.050), (620, 0.032), (880, 0.018)):
        ring = np.exp(-((dist - radius) / 1.6) ** 2) * alpha
        value += ring * 255.0
    # Dither stops JPEG from banding in the dark gradient.
    rng = np.random.default_rng(20261231)
    value += rng.uniform(-0.8, 0.8, size=(H, W)).astype(np.float32)
    value = np.clip(value, 0, 255).astype(np.uint8)
    rgb = np.dstack([value, value, value])
    return Image.fromarray(rgb, "RGB")


def wordmark(base, cx, y):
    size = 58
    font = None
    for name in ("segoeuib.ttf", "segoeui.ttf", "DejaVuSans-Bold.ttf", "Arial.ttf"):
        for folder in (Path("C:/Windows/Fonts"), Path("/usr/share/fonts/truetype/dejavu"), Path("/Library/Fonts")):
            candidate = folder / name
            if candidate.is_file():
                font = ImageFont.truetype(str(candidate), size)
                break
        if font:
            break
    if font is None:
        return
    text = "ForHerNT"
    spacing = 10
    widths = [font.getlength(ch) for ch in text]
    total = sum(widths) + spacing * (len(text) - 1)
    layer = Image.new("L", base.size, 0)
    draw = ImageDraw.Draw(layer)
    x = cx - total / 2
    for ch, w in zip(text, widths):
        draw.text((x, y), ch, font=font, fill=210)
        x += w + spacing
    base.paste((236, 236, 236), (0, 0), layer)


def main():
    base = background().convert("RGBA")
    cx, cy = int(W * 0.725), int(H * 0.43)
    mark_h = 300  # path height of the mark
    scale = mark_h / (82 - 28.5)
    mw = int(64 * scale) + 80
    mh = int(64 * scale) + 80
    ox, oy = mw / 2 - 4 * scale, mh / 2 - 2 * scale  # 54,54 sits in the middle of the padded layer
    mask = mark_mask(mw, mh, ox, oy, scale)

    # Soft halo, then the crisp mark.
    glow = mask.filter(ImageFilter.GaussianBlur(34)).point(lambda v: int(v * 0.20))
    halo = Image.new("RGBA", (mw, mh), (255, 255, 255, 0))
    halo.putalpha(glow)
    base.alpha_composite(halo, (cx - mw // 2, cy - mh // 2 - 6))

    mark = Image.new("RGBA", (mw, mh), (246, 246, 246, 0))
    mark.putalpha(mask)
    base.alpha_composite(mark, (cx - mw // 2, cy - mh // 2 - 6))

    wordmark(base, cx, cy + int(mh * 0.43) + 14)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    base.convert("RGB").save(OUT, "JPEG", quality=93, optimize=True, progressive=True)
    print(f"[brand] {OUT} {OUT.stat().st_size} bytes")


if __name__ == "__main__":
    main()

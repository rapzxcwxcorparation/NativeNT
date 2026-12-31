#!/usr/bin/env python3
"""Draws NativeNT's monochrome desktop wallpaper into app/assets/nativent-wallpaper.jpg.

The picture is built here instead of checked in as an opaque download, so the mark and the
palette can be changed in one place. It needs Pillow and NumPy.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 3200, 1800
OUT = Path(__file__).resolve().parent.parent / "app" / "assets" / "nativent-wallpaper.jpg"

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


def smoothstep(t):
    t = np.clip(t, 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def background():
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u, v = xx / W, yy / H

    # Deep graphite with a cool-grey light pooled behind the mark on the right.
    cx, cy = W * 0.70, H * 0.40
    dx, dy = (xx - cx) / (W * 0.56), (yy - cy) / (H * 0.86)
    radial = np.clip(1.0 - np.sqrt(dx * dx + dy * dy), 0.0, 1.0) ** 2.2
    value = 8.0 + radial * 24.0 + (1.0 - v) * 4.0

    # Flowing contour ribbons: satin bands that sweep in from the lower right and fade out
    # before the left column where the desktop icons sit.
    phase = v * 9.5 + 0.95 * np.sin(u * 4.6 + v * 2.4) + 0.55 * np.sin(u * 8.8 - v * 3.1 + 1.35)
    phase += 0.22 * np.sin(u * 17.0 + v * 5.0 + 0.4)
    frac = phase - np.floor(phase)
    dist = np.minimum(frac, 1.0 - frac)
    crest = np.exp(-(dist / 0.030) ** 2)
    halo = np.exp(-(dist / 0.17) ** 2)
    sweep = smoothstep((u - 0.24) / 0.50) * (0.35 + 0.65 * smoothstep((v - 0.08) / 0.76))
    fade = 1.0 - smoothstep((np.hypot((u - 0.70) * 1.15, (v - 0.42) * 1.65) - 0.42) / 0.55)
    presence = sweep * (0.25 + 0.75 * fade)
    bright = 13.0 * sweep + (34.0 * crest + 11.0 * halo) * presence
    # Mask the lines behind the mark's pool of light so the foreground stays clean.
    bright *= 1.0 - 0.72 * np.exp(-(((xx - cx) / (W * 0.16)) ** 2 + ((yy - cy) / (H * 0.34)) ** 2))
    value += bright

    # A faint vignette keeps the corners quiet.
    value *= 0.80 + 0.20 * np.clip(1.0 - np.hypot((u - 0.55) * 1.05, (v - 0.48) * 1.1), 0.0, 1.0)

    # Dither stops JPEG from banding in the dark gradient.
    rng = np.random.default_rng(20261231)
    value += rng.uniform(-0.85, 0.85, size=(H, W)).astype(np.float32)
    value = np.clip(value, 0, 255).astype(np.uint8)
    return Image.fromarray(np.dstack([value, value, value]), "RGB")


def find_font(names, size):
    for name in names:
        for folder in (Path("C:/Windows/Fonts"), Path("/usr/share/fonts/truetype/dejavu"), Path("/Library/Fonts")):
            candidate = folder / name
            if candidate.is_file():
                return ImageFont.truetype(str(candidate), size)
    return None


def paste_text(base, text, font, x, y, fill, spacing=0.0, anchor_left=True):
    """Draws text with letter spacing onto RGBA base; returns its width."""
    widths = [font.getlength(ch) for ch in text]
    total = sum(widths) + spacing * max(0, len(text) - 1)
    layer = Image.new("L", base.size, 0)
    draw = ImageDraw.Draw(layer)
    at = x if anchor_left else x - total / 2
    for ch, w in zip(text, widths):
        draw.text((at, y), ch, font=font, fill=255)
        at += w + spacing
    color = Image.new("RGBA", base.size, fill)
    base.paste(color, (0, 0), layer)
    return total


def main():
    base = background().convert("RGBA")
    cx, cy = int(W * 0.70), int(H * 0.355)

    # The mark, a soft white heart with a prompt cut out of it.
    mark_h = 470
    scale = mark_h / (82 - 28.5)
    mw = int(64 * scale) + 80
    mh = int(64 * scale) + 80
    ox, oy = mw / 2 - 4 * scale, mh / 2 - 2 * scale
    mask = mark_mask(mw, mh, ox, oy, scale)

    glow = mask.filter(ImageFilter.GaussianBlur(44)).point(lambda v: int(v * 0.24))
    halo = Image.new("RGBA", (mw, mh), (255, 255, 255, 0))
    halo.putalpha(glow)
    base.alpha_composite(halo, (cx - mw // 2, cy - mh // 2 - 8))

    mark = Image.new("RGBA", (mw, mh), (244, 244, 244, 0))
    mark.putalpha(mask)
    base.alpha_composite(mark, (cx - mw // 2, cy - mh // 2 - 8))

    # Wordmark: "Native" in light weight and "NT" in bold, centred under the mark.
    word_y = cy + int(mh * 0.43) + 6
    light = find_font(("segoeuil.ttf", "segoeui.ttf", "DejaVuSans.ttf", "Arial.ttf"), 150)
    bold = find_font(("segoeuib.ttf", "segoeuib.ttf", "DejaVuSans-Bold.ttf", "Arial Bold.ttf"), 150)
    if light is not None and bold is not None:
        first, second = "Native", "NT"
        gap = 14
        w1 = sum(light.getlength(ch) for ch in first) + 6 * (len(first) - 1)
        w2 = sum(bold.getlength(ch) for ch in second) + 12 * (len(second) - 1)
        total = w1 + gap + w2
        left = cx - total / 2
        paste_text(base, first, light, left, word_y, (222, 222, 222), spacing=6)
        paste_text(base, second, bold, left + w1 + gap, word_y, (250, 250, 250), spacing=12)

        tag = find_font(("segoeui.ttf", "DejaVuSans.ttf", "Arial.ttf"), 34)
        if tag is not None:
            text = "WINDOWS NT, NATIVELY"
            spacing = 11
            widths = [tag.getlength(ch) for ch in text]
            tw = sum(widths) + spacing * (len(text) - 1)
            layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
            d = ImageDraw.Draw(layer)
            at = cx - tw / 2
            for ch, w in zip(text, widths):
                d.text((at, word_y + 218), ch, font=tag, fill=(150, 150, 150, 255))
                at += w + spacing
            base.alpha_composite(layer)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    base.convert("RGB").save(OUT, "JPEG", quality=92, optimize=True, progressive=True)
    print(f"[brand] {OUT} {OUT.stat().st_size} bytes")


if __name__ == "__main__":
    main()

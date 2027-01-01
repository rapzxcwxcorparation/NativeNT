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
    make_wallpapers()
    windows_preview()


# ---- 13 more monochrome wallpapers for the 15 choices in setup (16:9, 1920x1080) ----

WW, WH = 1920, 1080


def wp_axes():
    yy, xx = np.mgrid[0:WH, 0:WW].astype(np.float32)
    return xx / WW, yy / WH


def wp_finish(value, seed, dither=0.8):
    rng = np.random.default_rng(seed)
    value = value + rng.uniform(-dither, dither, value.shape).astype(np.float32)
    g = np.clip(value, 0, 255).astype(np.uint8)
    return Image.fromarray(np.dstack([g, g, g]), "RGB")


def wp_noise(seed, octaves=4, base=4):
    """Smooth fractal value noise in 0..1, built from upscaled random grids."""
    rng = np.random.default_rng(seed)
    total = np.zeros((WH, WW), dtype=np.float32)
    amp, norm = 1.0, 0.0
    for o in range(octaves):
        gw = base * (2 ** o) + 1
        gh = max(2, int(round(gw * WH / WW))) + 1
        grid = (rng.random((gh, gw)) * 255).astype(np.uint8)
        layer = Image.fromarray(grid, "L").resize((WW, WH), Image.Resampling.BICUBIC)
        total += np.asarray(layer, dtype=np.float32) / 255.0 * amp
        norm += amp
        amp *= 0.5
    return total / norm


def wp_spot(u, v, cx, cy, rx, ry):
    return np.exp(-(((u - cx) / rx) ** 2 + ((v - cy) / ry) ** 2))


def wp_dist(x):
    return np.abs(x - np.round(x))


def wp_ribbons():
    u, v = wp_axes()
    phase = v * 8.5 + 1.0 * np.sin(u * 3.9 + v * 1.8) + 0.6 * np.sin(u * 6.8 - v * 2.3 + 0.9)
    phase += 0.24 * np.sin(u * 14.0 + v * 4.2)
    frac = phase - np.floor(phase)
    d = np.minimum(frac, 1.0 - frac)
    crest = np.exp(-(d / 0.028) ** 2)
    halo = np.exp(-(d / 0.15) ** 2)
    sweep = smoothstep((u - 0.08) / 0.5) * (0.3 + 0.7 * smoothstep((v - 0.05) / 0.7))
    value = 7 + 5 * (1 - v) + 10 * wp_spot(u, v, 0.74, 0.34, 0.4, 0.5)
    value += (40 * crest + 14 * halo) * sweep
    return wp_finish(value, 202)


def wp_tidal():
    u, v = wp_axes()
    value = 9 + 10 * (1 - v) + 18 * wp_spot(u, v, 0.5, 0.3, 0.55, 0.24)
    arc = 0.35 + 0.65 * np.sin(np.pi * np.clip(u, 0, 1)) ** 1.4
    for k in range(6):
        line = 0.16 + k * 0.135 + 0.048 * np.sin(u * (3.2 + 0.55 * k) + k * 1.3) + 0.018 * np.sin(u * 9.0 - k)
        d = np.abs(v - line)
        band = np.exp(-(d / 0.009) ** 2) + 0.32 * np.exp(-(d / 0.045) ** 2)
        value = value + band * (25 - k * 2.6) * arc
    return wp_finish(value, 303)


def wp_ridges():
    u, v = wp_axes()
    value = 10 + 13 * (1 - v) + 15 * wp_spot(u, v, 0.68, 0.34, 0.38, 0.3)
    for k in range(7):
        base = 0.40 + k * 0.078
        ridge = base + 0.05 * np.sin(u * (4.2 + k * 1.15) + k * 1.7) + 0.022 * np.sin(u * (10.5 + k * 2.2) + k * 0.5)
        ridge = ridge + 0.009 * np.sin(u * (23.0 + k * 3.1) + k * 1.1)
        below = smoothstep((v - ridge) / 0.004)
        shade = 10 + k * 2.2 + 14 * np.clip((ridge + 0.22 - v) / 0.22, 0, 1) * (1 - k / 9.0)
        value = value * (1 - below) + shade * below
        value = value + np.exp(-((v - ridge) / 0.0035) ** 2) * (26 - k * 2.8)
    return wp_finish(value, 404)


def wp_contour():
    u, v = wp_axes()
    field = wp_noise(505, 4, 3) * 7.0 + 0.35 * v
    lines = np.exp(-(wp_dist(field) / 0.04) ** 2)
    spot = wp_spot(u, v, 0.62, 0.46, 0.5, 0.55)
    value = 7 + 5 * (1 - v) + 12 * spot + lines * (10 + 40 * spot * (0.5 + 0.5 * wp_noise(506, 2, 6)))
    return wp_finish(value, 507)


def wp_dunes():
    u, v = wp_axes()
    t = u * 0.7 + v * 1.2 + 0.11 * np.sin(u * 5.0 + v * 2.2) + 0.045 * np.sin(u * 11.0 - v * 3.4)
    frac = (t * 5.0) % 1.0
    s = np.where(frac < 0.5, frac, 1.0 - frac) * 2.0
    crest = np.exp(-((s - 0.92) / 0.07) ** 2)
    body = smoothstep((s - 0.12) / 0.85) ** 1.5
    sweep = 0.3 + 0.7 * smoothstep((u - 0.1) / 0.62)
    value = 7 + 10 * (1 - v) + (20 * body + 22 * crest) * sweep + 10 * wp_spot(u, v, 0.72, 0.3, 0.42, 0.4)
    return wp_finish(value, 606)


def wp_halo():
    u, v = wp_axes()
    r = np.hypot((u - 0.63) * 1.35, v - 0.43)
    value = 7 + 5 * (1 - v) + 26 * np.exp(-(r / 0.55) ** 2)
    value += 46 * np.exp(-((r - 0.30) / 0.011) ** 2) + 18 * np.exp(-((r - 0.30) / 0.065) ** 2)
    value += 20 * np.exp(-((r - 0.52) / 0.008) ** 2) + 14 * np.exp(-((r - 0.17) / 0.02) ** 2)
    return wp_finish(value, 707)


def wp_lattice():
    u, v = wp_axes()
    a = (u + v * 0.62) * 18.0 + 0.22 * np.sin(v * 4.2)
    b = (u - v * 0.62) * 18.0 + 0.22 * np.sin(u * 3.6)
    lines = np.maximum(np.exp(-(wp_dist(a) / 0.035) ** 2), np.exp(-(wp_dist(b) / 0.035) ** 2))
    spot = wp_spot(u, v, 0.62, 0.46, 0.5, 0.58)
    value = 7 + 4 * (1 - v) + 12 * spot + lines * (7 + 34 * spot)
    return wp_finish(value, 808)


def wp_strata():
    u, v = wp_axes()
    n = wp_noise(909, 3, 4)
    f = (v + 0.075 * (n - 0.5) + 0.018 * np.sin(u * 6.2)) * 12.0
    idx = np.floor(f)
    frac = f - idx
    h = np.abs(np.sin(idx * 12.9898) * 43758.5453)
    h = h - np.floor(h)
    edge = np.exp(-(frac / 0.06) ** 2)
    glow = (1 - frac) ** 2.4 * (0.35 + 0.65 * h)
    sweep = 0.28 + 0.72 * smoothstep((u - 0.08) / 0.6)
    spot = wp_spot(u, v, 0.66, 0.44, 0.5, 0.6)
    value = 7 + 5 * (1 - v) + 9 * spot + (26 * glow + 16 * edge * (0.3 + 0.7 * h)) * sweep * (0.45 + 0.55 * spot)
    return wp_finish(value, 910)


def wp_pulse():
    u, v = wp_axes()
    r = np.hypot((u - 0.24) * 1.5, v - 0.7)
    wave = (0.5 + 0.5 * np.cos(r * 46.0)) ** 8
    value = 7 + 4 * (1 - v) + 16 * np.exp(-(r / 0.4) ** 2)
    value += wave * (8 + 34 * np.exp(-(r / 0.72) ** 2)) * smoothstep((u + v * 0.55 - 0.05) / 0.3)
    return wp_finish(value, 1010)


def wp_mist():
    u, v = wp_axes()
    a = wp_noise(1111, 5, 2)
    b = wp_noise(1112, 4, 5)
    cloud = smoothstep((a * 0.72 + b * 0.28 - 0.36) / 0.34)
    sweep = 0.38 + 0.62 * smoothstep((u - 0.05) / 0.55)
    value = 8 + 6 * (1 - v) + cloud * (24 + 12 * b) * sweep + 12 * wp_spot(u, v, 0.68, 0.36, 0.36, 0.42)
    return wp_finish(value, 1113)


def wp_shards():
    u, v = wp_axes()
    a = u * 3.4 + v * 1.2
    b = u * 0.9 - v * 2.8 + 0.37
    c = (u + v) * 2.6 + 0.61
    h = np.abs(np.sin(np.floor(a) * 127.1 + np.floor(b) * 311.7) * 43758.5453)
    h = h - np.floor(h)
    edges = np.minimum(np.minimum(wp_dist(a), wp_dist(b)), wp_dist(c))
    seam = np.exp(-(edges / 0.028) ** 2)
    spot = wp_spot(u, v, 0.64, 0.44, 0.52, 0.6)
    value = 8 + 4 * (1 - v) + 10 * spot + 18 * h * (0.3 + 0.7 * spot) + seam * (8 + 30 * spot)
    return wp_finish(value, 1212)


def wp_orbits():
    u, v = wp_axes()
    x = (u - 0.66) * 1.3
    y = v - 0.45
    r0 = np.hypot(x, y)
    value = 7 + 4 * (1 - v) + 30 * np.exp(-((r0 / 0.055) ** 2)) + 12 * np.exp(-(r0 / 0.3) ** 2)
    for rx, ry, ang, bright in ((0.16, 0.085, 0.25, 20), (0.25, 0.13, -0.35, 24), (0.36, 0.185, 0.55, 22),
                                (0.49, 0.25, -0.15, 18), (0.64, 0.32, 0.8, 14)):
        ca, sa = np.cos(ang), np.sin(ang)
        xr = x * ca + y * sa
        yr = -x * sa + y * ca
        d = np.abs(np.sqrt((xr / rx) ** 2 + (yr / ry) ** 2) - 1.0) * min(rx, ry)
        value += bright * np.exp(-(d / 0.0028) ** 2) + bright * 0.22 * np.exp(-(d / 0.02) ** 2)
        moon = np.exp(-(((xr - rx * 0.72) / 0.018) ** 2 + ((yr - ry * 0.55) / 0.018) ** 2))
        value += moon * bright * 1.6
    return wp_finish(value, 1313)


def wp_grain():
    u, v = wp_axes()
    band = np.exp(-(((u * 0.62 + v * 0.38 - 0.52) / 0.2) ** 2))
    value = 6 + 5 * (1 - v) + 15 * band + 8 * wp_spot(u, v, 0.74, 0.26, 0.4, 0.5)
    return wp_finish(value, 1414, dither=3.5)


WALLPAPERS = {
    "w02": wp_ribbons, "w03": wp_tidal, "w04": wp_ridges, "w05": wp_contour, "w06": wp_dunes,
    "w07": wp_halo, "w08": wp_lattice, "w09": wp_strata, "w10": wp_pulse, "w11": wp_mist,
    "w12": wp_shards, "w13": wp_orbits, "w14": wp_grain,
}


def make_wallpapers(only=None):
    for wid, draw in WALLPAPERS.items():
        if only and wid != only:
            continue
        path = OUT.parent / f"wallpaper-{wid}.jpg"
        draw().save(path, "JPEG", quality=86, optimize=True, progressive=True)
        print(f"[wallpaper] {path.name} {path.stat().st_size} bytes")


# ---- A small blue bloom preview for the "Windows 11 default" tile (the real picture comes from the ISO) ----

WPW, WPH = 960, 540


def windows_preview():
    yy, xx = np.mgrid[0:WPH, 0:WPW].astype(np.float32)
    x = (xx / WPW - 0.5) * (WPW / WPH)
    y = yy / WPH - 0.5
    r = np.hypot(x, y)

    # Deep cobalt background, brighter behind the flower and dark in the corners.
    glow = np.exp(-(r / 0.55) ** 2)
    base = np.zeros((WPH, WPW, 3), dtype=np.float32)
    base[..., 0] = 0.012 + 0.030 * glow
    base[..., 1] = 0.055 + 0.190 * glow
    base[..., 2] = 0.150 + 0.470 * glow

    light = np.zeros((WPH, WPW, 3), dtype=np.float32)
    petals = 7
    for k in range(petals):
        ang = k * 2 * np.pi / petals + 0.40
        ca, sa = np.cos(ang), np.sin(ang)
        along = x * ca + y * sa
        across = -x * sa + y * ca
        s = along / 0.60
        sc = np.clip(s, 0.0, 1.0)
        bend = (0.14 if k % 2 == 0 else 0.10) * (sc ** 1.7) * (1.0 if k % 2 == 0 else -1.0)
        width = 0.135 * (np.sin(np.pi * sc ** 0.88) ** 0.62) + 1e-4
        w = (across - bend) / width
        soft = np.clip((1.0 - w * w) * 9.0, 0.0, 1.0) * np.clip(s * 28.0, 0.0, 1.0) * np.clip((1.0 - s) * 18.0, 0.0, 1.0)
        shade = 0.34 + 0.62 * np.exp(-((w + 0.32) / 0.58) ** 2)
        sheen = 0.85 * np.exp(-((w + 0.44) / 0.16) ** 2)
        fold = 0.42 * np.exp(-((w - 0.60) / 0.28) ** 2)
        strength = np.clip(shade + sheen - fold, 0.0, 1.45) * soft * ((s > 0.0) & (s < 1.0))
        c0 = np.array([0.76, 0.95, 1.00], dtype=np.float32)
        c1 = np.array([0.10, 0.44, 0.98], dtype=np.float32)
        c2 = np.array([0.03, 0.16, 0.62], dtype=np.float32)
        m1 = smoothstep(s * 1.35)[..., None]
        m2 = smoothstep((s - 0.42) / 0.58)[..., None]
        col = c0 * (1.0 - m1) + c1 * m1
        col = col * (1.0 - m2) + c2 * m2
        contrib = col * strength[..., None] * (0.80 if k % 2 == 0 else 0.66)
        light = light + contrib * (1.0 - light * 0.35)

    core = np.exp(-(r / 0.070) ** 2)
    light += core[..., None] * np.array([0.70, 0.92, 1.00], dtype=np.float32) * 0.85
    halo = np.exp(-(r / 0.24) ** 2)
    light += halo[..., None] * np.array([0.10, 0.32, 0.82], dtype=np.float32) * 0.50

    img = 1.0 - (1.0 - base) * (1.0 - np.clip(light, 0.0, 1.0))
    vig = np.clip(1.06 - 0.50 * r ** 2, 0.45, 1.0)
    img = img * vig[..., None]
    rng = np.random.default_rng(5151)
    img += rng.uniform(-0.005, 0.005, img.shape).astype(np.float32)
    rgb = (np.clip(img, 0.0, 1.0) * 255.0).astype(np.uint8)
    path = OUT.parent / "wallpaper-windows-preview.jpg"
    Image.fromarray(rgb, "RGB").save(path, "JPEG", quality=88, optimize=True, progressive=True)
    print(f"[wallpaper] {path.name} {path.stat().st_size} bytes")


if __name__ == "__main__":
    main()

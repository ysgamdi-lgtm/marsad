#!/usr/bin/env python3
# Copyright (c) 2026 Penterakt LLC and contributors. GPLv3 (see LICENSE.md).
"""Draws this fork's own sky-marker icons and welcome backdrop, replacing Sky Map's reserved
artwork (ASSET-LICENSES.txt [arr]). Run from stardroid-v2/:  python3 tools/marsad/generate_assets.py
"""
import math
import random

from PIL import Image, ImageDraw, ImageFilter

OUT = "app/src/main/assets"
S = 8  # supersampling factor
W = (255, 255, 255, 255)


def canvas(px):
    return Image.new("RGBA", (px * S, px * S), (0, 0, 0, 0))


def save(img, px, name):
    img.resize((px, px), Image.LANCZOS).save(f"{OUT}/catalog/icons/{name}.webp", lossless=True)


def dot(d, x, y, r):
    d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=W)


def line(d, pts, w):
    d.line([(x * S, y * S) for x, y in pts], fill=W, width=int(w * S), joint="curve")
    for x, y in (pts[0], pts[-1]):
        dot(d, x, y, w / 2)


def ring(d, cx, cy, r, w):
    d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], outline=W, width=int(w * S))


def asterism():
    img = canvas(80); d = ImageDraw.Draw(img)
    pts = [(16, 58), (32, 30), (50, 44), (66, 20)]
    for a, b in zip(pts, pts[1:]):
        # dashed join: asterisms are patterns, not constellation lines
        for t in [i / 6 for i in range(6)]:
            if int(t * 6) % 2 == 0:
                x0 = a[0] + (b[0] - a[0]) * t; y0 = a[1] + (b[1] - a[1]) * t
                x1 = a[0] + (b[0] - a[0]) * (t + 1 / 6); y1 = a[1] + (b[1] - a[1]) * (t + 1 / 6)
                line(d, [(x0, y0), (x1, y1)], 3.5)
    for x, y in pts:
        dot(d, x, y, 6)
    save(img, 80, "asterism")


def diffuse_nebula():
    img = canvas(80); d = ImageDraw.Draw(img)
    random.seed(7)
    for _ in range(9):
        cx, cy = 40 + random.uniform(-14, 14), 40 + random.uniform(-10, 10)
        r = random.uniform(9, 16)
        d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], fill=(255, 255, 255, 120))
    img = img.filter(ImageFilter.GaussianBlur(5 * S))
    d = ImageDraw.Draw(img)
    dot(d, 40, 40, 4)
    save(img, 80, "diffuse_nebula")


def galaxy():
    img = canvas(80)
    layer = canvas(80); d = ImageDraw.Draw(layer)
    d.ellipse([10 * S, 28 * S, 70 * S, 52 * S], outline=W, width=int(4 * S))
    d.ellipse([24 * S, 34 * S, 56 * S, 46 * S], outline=(255, 255, 255, 190), width=int(3 * S))
    dot(d, 40, 40, 5)
    img.alpha_composite(layer.rotate(-28, resample=Image.BICUBIC))
    save(img, 80, "galaxy")


def globular_cluster():
    img = canvas(80)
    glow = canvas(80); dg = ImageDraw.Draw(glow)
    dg.ellipse([22 * S, 22 * S, 58 * S, 58 * S], fill=(255, 255, 255, 150))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(4 * S)))
    d = ImageDraw.Draw(img)
    random.seed(3)
    for _ in range(26):
        a = random.uniform(0, 2 * math.pi); r = 19 * math.sqrt(random.random())
        dot(d, 40 + r * math.cos(a), 40 + r * math.sin(a), 2.4)
    save(img, 80, "globular_cluster")


def radiant(name, n, px, length):
    img = canvas(px); d = ImageDraw.Draw(img)
    c = px / 2
    for i in range(n):
        a = math.radians(-100 + i * 360 / n)
        r0, r1 = px * 0.14, px * 0.14 + length
        line(d, [(c + r0 * math.cos(a), c + r0 * math.sin(a)), (c + r1 * math.cos(a), c + r1 * math.sin(a))], px * 0.05)
    dot(d, c, c, px * 0.05)
    save(img, px, name)


def open_cluster():
    img = canvas(80); d = ImageDraw.Draw(img)
    for i in range(12):
        a = 2 * math.pi * i / 12
        dot(d, 40 + 26 * math.cos(a), 40 + 26 * math.sin(a), 3.4)
    dot(d, 40, 40, 3.4)
    save(img, 80, "open_cluster")


def other():
    img = canvas(80); d = ImageDraw.Draw(img)
    line(d, [(40, 16), (40, 64)], 5)
    line(d, [(16, 40), (64, 40)], 5)
    save(img, 80, "other")


def planetary_nebula():
    img = canvas(80); d = ImageDraw.Draw(img)
    ring(d, 40, 40, 16, 4.5)
    for x0, y0, x1, y1 in [(40, 8, 40, 20), (40, 60, 40, 72), (8, 40, 20, 40), (60, 40, 72, 40)]:
        line(d, [(x0, y0), (x1, y1)], 4.5)
    save(img, 80, "planetary_nebula")


def supernova_remnant():
    img = canvas(80); d = ImageDraw.Draw(img)
    r = 26
    for i in range(10):
        a0 = i * 36; a1 = a0 + 22
        d.arc([(40 - r) * S, (40 - r) * S, (40 + r) * S, (40 + r) * S], a0, a1, fill=W, width=int(5 * S))
    dot(d, 40, 40, 4)
    save(img, 80, "supernova_remnant")


def welcome():
    w, h = 1080, 1834
    img = Image.new("RGB", (w, h))
    px = img.load()
    top, bottom = (6, 9, 28), (28, 22, 64)
    for y in range(h):
        t = y / (h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    d = ImageDraw.Draw(img)
    random.seed(42)
    for _ in range(900):
        x, y = random.uniform(0, w), random.uniform(0, h * 0.92)
        m = random.random() ** 3
        r = 0.6 + 2.2 * m
        v = int(140 + 115 * m)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(v, v, min(255, v + 20)))
    # A low horizon silhouette.
    pts = [(0, h)]
    for x in range(0, w + 40, 40):
        pts.append((x, h * 0.93 - 30 * math.sin(x / 170.0) - 18 * math.sin(x / 61.0)))
    pts.append((w, h))
    d.polygon(pts, fill=(4, 5, 14))
    img.save(f"{OUT}/welcome/welcome_sky_bg.webp", quality=88)


if __name__ == "__main__":
    asterism(); diffuse_nebula(); galaxy(); globular_cluster()
    radiant("meteor_radiant", 5, 128, 34); radiant("meteor_radiant_peak", 9, 128, 38)
    open_cluster(); other(); planetary_nebula(); supernova_remnant(); welcome()

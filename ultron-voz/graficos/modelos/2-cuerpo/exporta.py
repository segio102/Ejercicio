# -*- coding: utf-8 -*-
"""Pasa los renders (PNG) a los .webp que usa la app:  python exporta.py carpeta_png carpeta_fotos"""
import sys, os, glob
from PIL import Image, ImageFilter
D, F = sys.argv[1], sys.argv[2]; os.makedirs(F + "/pulso", exist_ok=True); os.makedirs(F + "/ej", exist_ok=True)
def abre(n): p = f"{D}/{n}.png"; return Image.open(p) if os.path.exists(p) else None
def guarda(im, n, q=82, **k): im.save(f"{F}/{n}.webp", quality=q, method=6, **k)
for n, w, q in (("cargando", 640, 84), ("peso-muerto", 640, 84), ("press-banca", 640, 84), ("pulso", 720, 86)):
    im = abre(n); im and guarda(im.convert("RGB").resize((w, w * im.height // im.width), Image.LANCZOS), n, q)
im = abre("fondo"); im and guarda(im.convert("RGB"), "gym", 78)
im = abre("piso"); im and guarda(im.convert("RGB").resize((256, 256), Image.LANCZOS), "piso", 82)
for n in ("candado", "pesa", "palomita"): im = abre(n); im and guarda(im.resize((160, 160), Image.LANCZOS), n, 86, alpha_quality=92)
for n in ("avatar", "jarvis"): im = abre(n); im and guarda(im.convert("RGB").resize((480, 480), Image.LANCZOS), n, 84)
for i in range(13): im = abre(f"w{i}"); im and im.convert("RGB").save(f"{F}/pulso/{i}.webp", quality=80, method=6)
for n in ("busto-cuerpo", "busto-cabeza"):      # las orillas de abajo se desvanecen
    im = abre(n)
    if im:
        im = im.convert("RGBA").resize((400, 424), Image.LANCZOS); a = im.getchannel("A"); m = Image.new("L", im.size, 255); px = m.load(); w, h = im.size
        for y in range(h):
            for x in range(w):
                e = min(1, min(x, w - 1 - x) / 46) * min(1, (h - 1 - y) / 34); px[x, y] = int(255 * e * e * (3 - 2 * e))
        from PIL import ImageChops
        im.putalpha(ImageChops.multiply(a, m)); guarda(im, n, 84, alpha_quality=92)
for p in glob.glob(D + "/ej/*-3.png"):          # los 4 cuadros en una sola tira, lo más grande que quepa sin que brinque
    k = os.path.basename(p)[:-6]; t = Image.new("RGBA", (1600, 340)); c = [Image.open(f"{D}/ej/{k}-{i}.png").convert("RGBA") for i in range(4)]
    j = [x.getchannel("A").point(lambda v: 255 * (v > 20)).getbbox() for x in c]; x0, y0, x1, y1 = min(b[0] for b in j), min(b[1] for b in j), max(b[2] for b in j), max(b[3] for b in j)
    e = min(376 / (x1 - x0), 306 / (y1 - y0), 1.5); w, h = 400 / e, 340 / e; x = (x0 + x1 - w) / 2; y = y1 + 20 / e - h      # los pies siempre en el piso
    for i in range(4): t.paste(c[i].transform((400, 340), Image.EXTENT, (x, y, x + w, y + h), Image.BICUBIC), (i * 400, 0))
    t.save(f"{F}/ej/{k}.webp", quality=80, method=6, alpha_quality=88)
print("fotos:", sum(os.path.getsize(x) for x in glob.glob(F + "/**/*.webp", recursive=True)) // 1024, "KB")

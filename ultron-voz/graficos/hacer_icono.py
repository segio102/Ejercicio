#!/usr/bin/env python3
"""Hace el icono de la app, la foto de perfil y la de la entrada desde la foto de ULTRON.

  python3 graficos/hacer_icono.py        (usa graficos/foto_ultron_original.webp)

Todo queda sobre negro #000000, sin bordes, y con el ojo rojo completo.
Si cambias la foto, ajusta CX, CY y LADO: el cuadro que se recorta.
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

AQUI = Path(__file__).resolve().parent
RES = AQUI.parent / "app/src/main/res"
im = Image.open(AQUI / "foto_ultron_original.webp").convert("RGB")
W, H = im.size
CX, CY, LADO = 585, 690, 900                # el casco con el ojo; el "Escuchando..." de abajo queda fuera

# El casi negro pasa a negro parejo
a = np.asarray(im).astype(np.float32)
a = np.clip((a - 7) * 255 / 248, 0, 255)
y, x = np.mgrid[:H, :W]


def apagada(mascara):
    return Image.fromarray((a * np.clip(mascara, 0, 1)[..., None]).astype(np.uint8))


# Se apaga hacia afuera, donde el cel ya no lo enseña, para que no se vea la orilla de la foto
limpia = apagada((0.78 * LADO - np.hypot(x - CX, y - CY)) / (0.16 * LADO))


def recorte(lado, salida):
    """Cuadro de [lado] pixeles centrado en el casco; lo que se salga de la foto es negro"""
    r = round(lado / 2)
    c = Image.new("RGB", (2 * r, 2 * r), (0, 0, 0))
    c.paste(limpia, (r - CX, r - CY))
    return c.resize((salida, salida), Image.LANCZOS)


def redondo(i):
    n = i.width
    m = Image.new("L", (n * 4, n * 4), 0)
    ImageDraw.Draw(m).ellipse((0, 0, n * 4 - 1, n * 4 - 1), fill=255)
    o = i.convert("RGBA")
    o.putalpha(m.resize((n, n), Image.LANCZOS))
    return o


icono = recorte(LADO, 512)
icono.save(AQUI / "icono_512.png", optimize=True)
for d, n in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    p = RES / f"mipmap-{d}"
    p.mkdir(exist_ok=True)
    icono.resize((n, n), Image.LANCZOS).save(p / "ic_launcher.png", optimize=True)
    redondo(icono).resize((n, n), Image.LANCZOS).save(p / "ic_launcher_round.png", optimize=True)
    # Adaptativo: 108dp, de los que el cel solo enseña 72 (cada marca lo recorta a su forma)
    recorte(LADO * 108 / 72, n * 108 // 48).save(p / "ic_launcher_foreground.png", optimize=True)

# Foto de perfil (la app la recorta redonda)
recorte(LADO, 720).save(RES / "drawable-nodpi/foto_ultron.webp", quality=90, method=6)

# Entrada: el casco completo, desvanecido en las orillas
borde = np.minimum.reduce([(x - 40) / 170, (1085 - x) / 170, (y + 1) / 260, (1540 - y) / 330])
entrada = apagada(np.clip(borde, 0, 1) ** 1.3).crop((40, 0, 1085, 1540))
entrada.resize((760, 1120), Image.LANCZOS).save(RES / "drawable-nodpi/ultron_entrada.webp", quality=88, method=6)

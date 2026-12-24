# -*- coding: utf-8 -*-
"""
ULTRON - TEXTURAS DE METAL CEPILLADO para botones y tarjetas (web y app nativa).
  python metal.py carpeta_web carpeta_drawable
Cambia los colores en PIEZAS. Las .9.png se estiran solas en Android sin deformar las orillas.
"""
import sys, numpy as np
from PIL import Image, ImageFilter
R = np.random.default_rng(5)

def cepillo(w, h, largo=90):
    """Rayitas horizontales que empatan en las cuatro orillas"""
    t = np.zeros((h, w))
    for k, a in ((largo, 1.0), (largo * 3, .8), (14, .35)):
        n = R.normal(size=(h, w)); f = np.fft.fft(n, axis=1); x = np.fft.fftfreq(w); f *= np.exp(-(x * k)**2 * 2); m = np.real(np.fft.ifft(f, axis=1)); t += a * m / m.std()
    f = np.fft.fft2(R.normal(size=(h, w))); x, y = np.meshgrid(np.fft.fftfreq(w), np.fft.fftfreq(h)); m = np.real(np.fft.ifft2(f * np.exp(-((x * 60)**2 + (y * 40)**2)))); t += .42 * m / m.std()
    return t / t.std()

def color(h): return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], float)
def tinte(t, base, fuerza): return np.clip(color(base)[None, None] * (1 + fuerza * t[..., None]), 0, 255)

PIEZAS = {"negro": ("#24242A", .16), "rojo": ("#A80D14", .13), "acero": ("#4A4A52", .15)}

def web(sale):
    for n, (c, f) in PIEZAS.items(): Image.fromarray(tinte(cepillo(256, 128), c, f).astype("uint8")).save(f"{sale}/metal-{n}.webp", quality=86, method=6)

def boton(nombre, base, fuerza, orilla, luz, w=360, h=144, r=26, hundido=False):
    """Botón de metal con bisel, brillo arriba, sombra abajo y orilla encendida. Devuelve RGBA a 3x"""
    S = 2; W, H = w * S, h * S; m = 10 * S; yy, xx = np.mgrid[0:H, 0:W].astype(float)
    def caja(x0, y0, x1, y1, rr):
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2; qx = np.abs(xx - cx) - (x1 - x0) / 2 + rr; qy = np.abs(yy - cy) - (y1 - y0) / 2 + rr
        return -(np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - rr)
    d = caja(m, m * .7, W - m, H - m * 1.5, r * S / 2); t = cepillo(W, H, 160); im = tinte(t, base, fuerza)
    v = (yy - m * .7) / (H - m * 2.2); g = 1.38 - .78 * v if not hundido else .62 + .30 * v
    g = g + .34 * np.exp(-((v - .16) / .10)**2) * (0 if hundido else 1); im = im * g[..., None]
    b = np.clip(d / (4.5 * S), 0, 1); ny = np.gradient(d, axis=0); bis = (1 - b) * (ny if not hundido else -ny)
    im = im + 120 * bis[..., None]                                             # bisel: claro arriba, oscuro abajo
    fil = np.exp(-((d - 1.2 * S) / (1.0 * S))**2)[..., None]; im = im * (1 - fil) + color(orilla) * fil
    if luz: gl = np.exp(-np.clip(d, 0, None) / (7 * S))[..., None] * .42 * (v[..., None] * .8 + .3); im = im + color(luz) * gl
    a = np.clip(d / S + .5, 0, 1); som = np.array(Image.fromarray((np.clip(np.roll(a, 4 * S, 0), 0, 1) * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(4 * S))) / 255 * .75
    al = a + som * (1 - a); rgb = np.where(al[..., None] > 0, im * a[..., None] / np.maximum(al[..., None], 1e-4), 0)
    return Image.fromarray(np.dstack([np.clip(rgb, 0, 255), al * 255]).astype("uint8"), "RGBA").resize((w, h), Image.LANCZOS)

def nueve(im, sale, izq=40, arr=44, abj=52, pad=(26, 14, 26, 20)):
    """Le pone el marco de 1 px que Android usa para estirar"""
    w, h = im.size; o = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0)); o.paste(im, (1, 1)); N = (0, 0, 0, 255)
    for x in range(izq, w - izq): o.putpixel((x + 1, 0), N)
    for y in range(arr, h - abj): o.putpixel((0, y + 1), N)
    for x in range(pad[0], w - pad[2]): o.putpixel((x + 1, h + 1), N)
    for y in range(pad[1], h - pad[3]): o.putpixel((w + 1, y + 1), N)
    o.save(sale)

def app(sale):
    for n, b, f, o, l in (("metal_rojo", "#B5101A", .12, "#FF6A5E", "#FF2A1E"), ("metal_negro", "#2A2A30", .15, "#8C1A20", "#7A0A10"), ("metal_acero", "#55555E", .14, "#A8A8B0", None)):
        nueve(boton(n, b, f, o, l), f"{sale}/{n}.9.png"); nueve(boton(n, b, f, "#FF3B30", "#FF2A1E", hundido=True), f"{sale}/{n}_p.9.png")

if __name__ == "__main__":
    web(sys.argv[1])
    if len(sys.argv) > 2: app(sys.argv[2])

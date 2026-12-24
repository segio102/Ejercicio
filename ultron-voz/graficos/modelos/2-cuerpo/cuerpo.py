# -*- coding: utf-8 -*-
"""
ULTRON - MODELO 2: CUERPO COMPLETO (Blender 5.x, Cycles). También arma a JARVIS (holograma azul y dorado).
La cabeza es la del modelo 1, tal cual. Este archivo solo construye y posa; las fotos las toma escenas.py.

Cada pieza es una superficie lisa a la que se le "esculpen" placas: polígonos en (grados alrededor, altura 0-1).
Medidas en cm; Blender en metros.  Frente = -Y, arriba = +Z.
"""
import bpy, bmesh, math, os, random
import numpy as np
from mathutils import Vector, Matrix

CM = 0.01
AQUI = os.path.dirname(os.path.abspath(__file__))
CABEZA = os.path.join(AQUI, "..", "1-cabeza", "cabeza_ultron.blend")
NEON = 0.6         # solo se prenden las ranuras con luz de aquí para arriba
RES = 0.20          # cm entre punto y punto de la malla. Más chico = más detalle y más lento
ROJO, AZUL, ORO, METAL = "#FF0000", "#1E9BFF", "#FFB63A", "#3B3B41"


def lineal(h, a=1.0):
    c = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (a,)

# ==================================================================== MATERIALES
class N:
    """Atajos para armar nodos"""
    def __init__(s, nombre):
        s.m = bpy.data.materials.new(nombre)
        if not s.m.node_tree: s.m.use_nodes = True
        s.t = s.m.node_tree; s.t.nodes.clear(); s.out = s.n("ShaderNodeOutputMaterial")
    def n(s, tipo, **v):
        x = s.t.nodes.new(tipo)
        for k, y in v.items(): setattr(x, k, y)
        return x
    def une(s, a, b): s.t.links.new(a, b)
    def pon(s, sock, v): s.une(v, sock) if hasattr(v, "is_linked") else setattr(sock, "default_value", v)
    def mat(s, op, a, b=None, c=None, clamp=False):
        x = s.n("ShaderNodeMath", operation=op, use_clamp=clamp)
        for i, v in enumerate((a, b, c)):
            if v is not None: s.pon(x.inputs[i], v)
        return x.outputs[0]
    def attr(s, nombre): return s.n("ShaderNodeAttribute", attribute_name=nombre).outputs["Fac"]
    def ruido(s, vec, esc, det=4, rug=0.55, dist=0.0):
        x = s.n("ShaderNodeTexNoise"); s.une(vec, x.inputs["Vector"])
        for k, v in (("Scale", esc), ("Detail", det), ("Roughness", rug), ("Distortion", dist)): x.inputs[k].default_value = v
        return x.outputs[0]
    def rango(s, x, a, b, c, d):
        r = s.n("ShaderNodeMapRange"); s.pon(r.inputs[0], x)
        for i, v in enumerate((a, b, c, d)): s.pon(r.inputs[i + 1], v)
        return r.outputs[0]
    def mezcla(s, f, a, b, modo="MIX"):
        x = s.n("ShaderNodeMix", data_type="RGBA", blend_type=modo)
        for i, v in ((0, f), (6, a), (7, b)): s.pon(x.inputs[i], v)
        return x.outputs[2]
    def escala(s, vec, e):
        x = s.n("ShaderNodeMapping"); s.une(vec, x.inputs[0]); x.inputs["Scale"].default_value = e; return x.outputs[0]

def _principled(k, col, rug, met, normal=None, coat=0.0):
    p = k.n("ShaderNodeBsdfPrincipled")
    k.pon(p.inputs["Base Color"], col); k.pon(p.inputs["Roughness"], rug); k.pon(p.inputs["Metallic"], met)
    p.inputs["Coat Weight"].default_value = coat; p.inputs["Coat Roughness"].default_value = 0.12
    if normal is not None: k.une(normal, p.inputs["Normal"])
    return p

def mat_armadura(nombre="Armadura", color=METAL, luz=ROJO, fuerza=5.0, desgaste=1.0, met=0.95, rug=0.37):
    """Metal cepillado. Lee de la malla: borde (orilla gastada), hueco (ranura) y filo (luz)."""
    k = N(nombre); uv = k.n("ShaderNodeTexCoord").outputs["UV"]       # UV en cm
    finas = k.ruido(k.escala(uv, (1.1, 26, 1)), 1, 3); medias = k.ruido(k.escala(uv, (0.35, 6, 1)), 1, 4)
    obj = k.n("ShaderNodeTexCoord").outputs["Object"]
    manchas = k.ruido(obj, 9, 6, 0.62, 0.5); rayones = k.ruido(k.escala(uv, (0.5, 5, 1)), 1, 1, 0.4, 0.8)
    rayon = k.rango(rayones, 0.70, 0.735, 0, 1)
    borde, hueco, filo = k.attr("borde"), k.attr("hueco"), k.attr("filo")
    gasto = k.mat("MULTIPLY", borde, k.rango(manchas, 0.36, 0.60, 0.25, 1.0))
    c = lineal(color); claro = tuple(min(0.62, v * 3.2 + 0.08) for v in c[:3]) + (1,)
    col = k.mezcla(k.mat("ADD", k.mat("MULTIPLY", gasto, 0.8 * desgaste), k.mat("MULTIPLY", rayon, 0.09 * desgaste), clamp=True), c, claro)
    sucio = k.rango(medias, 0.3, 0.7, 0.70, 1.28); cc = k.n("ShaderNodeCombineColor")
    for i in range(3): k.une(sucio, cc.inputs[i])
    col = k.mezcla(1.0, col, cc.outputs[0], "MULTIPLY")
    col = k.mezcla(hueco, col, (0.004, 0.004, 0.005, 1))
    r = k.mat("ADD", rug - 0.06, k.mat("ADD", k.mat("MULTIPLY", manchas, 0.13), k.mat("MULTIPLY", hueco, 0.35)), clamp=True)
    b1 = k.n("ShaderNodeBump"); b1.inputs["Strength"].default_value = 0.10; b1.inputs["Distance"].default_value = 0.0004; k.une(finas, b1.inputs["Height"])
    b2 = k.n("ShaderNodeBump"); b2.inputs["Strength"].default_value = 0.12; b2.inputs["Distance"].default_value = 0.0012; k.une(manchas, b2.inputs["Height"]); k.une(b1.outputs[0], b2.inputs["Normal"])
    p = _principled(k, col, r, k.mat("MULTIPLY", met, k.mat("SUBTRACT", 1.0, k.mat("MULTIPLY", hueco, 0.6))), b2.outputs[0])
    if luz:
        p.inputs["Emission Color"].default_value = lineal(luz); k.une(k.mat("MULTIPLY", filo, fuerza), p.inputs["Emission Strength"])
    k.une(p.outputs[0], k.out.inputs[0]); return k.m

def mat_simple(nombre, color, rug=0.4, met=0.9, bump=0.0, esc=60, coat=0.0):
    k = N(nombre); nor = None
    if bump:
        o = k.n("ShaderNodeTexCoord").outputs["Object"]; b = k.n("ShaderNodeBump"); b.inputs["Strength"].default_value = bump; b.inputs["Distance"].default_value = 0.001
        k.une(k.ruido(o, esc, 5), b.inputs["Height"]); nor = b.outputs[0]
    k.une(_principled(k, lineal(color), rug, met, nor, coat).outputs[0], k.out.inputs[0]); return k.m

def mat_luz(nombre, color, fuerza):
    k = N(nombre); e = k.n("ShaderNodeEmission"); e.inputs[0].default_value = lineal(color); e.inputs[1].default_value = fuerza
    k.une(e.outputs[0], k.out.inputs[0]); return k.m

def mat_holograma(nombre, color=AZUL, orilla="#8FD4FF", fuerza=1.0, solido=0.34):
    """Transparente al centro, encendido en las orillas, con líneas de escaneo y circuitos."""
    k = N(nombre); lw = k.n("ShaderNodeLayerWeight"); lw.inputs[0].default_value = 0.42
    fres = k.mat("POWER", lw.outputs["Facing"], 1.6)
    geo = k.n("ShaderNodeNewGeometry"); xyz = k.n("ShaderNodeSeparateXYZ"); k.une(geo.outputs["Position"], xyz.inputs[0])
    lin = k.mat("PINGPONG", xyz.outputs[2], 0.0032); lin = k.rango(lin, 0.0008, 0.0026, 0.42, 1.0)
    borde, hueco, filo = k.attr("borde"), k.attr("hueco"), k.attr("filo")
    uv = k.n("ShaderNodeTexCoord").outputs["UV"]; br = k.n("ShaderNodeTexBrick"); k.une(k.escala(uv, (0.16, 0.16, 1)), br.inputs[0])
    br.inputs["Mortar Size"].default_value = 0.012; br.inputs["Scale"].default_value = 1.0; br.inputs["Color1"].default_value = br.inputs["Color2"].default_value = (0, 0, 0, 1); br.inputs["Mortar"].default_value = (1, 1, 1, 1)
    malla = k.mat("MULTIPLY", br.outputs["Color"], 0.22)
    f = k.mat("ADD", k.mat("ADD", k.mat("MULTIPLY", fres, 0.62), k.mat("MULTIPLY", borde, 0.42)), k.mat("ADD", malla, 0.02))
    f = k.mat("MULTIPLY", f, lin); f = k.mat("ADD", f, k.mat("MULTIPLY", filo, 3.5))
    e = k.n("ShaderNodeEmission"); k.une(k.mezcla(k.mat("MULTIPLY", f, 0.30, clamp=True), lineal(color), lineal(orilla)), e.inputs[0]); k.une(k.mat("MULTIPLY", f, 1.55 * fuerza), e.inputs[1])
    ojo = k.rango(filo, 1.1, 1.5, 0, 1); col = k.mezcla(ojo, e.inputs[0].links[0].from_socket, lineal("#0E8CFF")); k.une(col, e.inputs[0]); k.une(k.mat("ADD", k.mat("MULTIPLY", k.mat("MULTIPLY", f, 1.55 * fuerza), k.mat("SUBTRACT", 1.0, ojo)), k.mat("MULTIPLY", ojo, 3.4)), e.inputs[1])
    vid = _principled(k, tuple(v * 0.10 for v in lineal(color)[:3]) + (1,), 0.12, 0.3)
    tr = k.n("ShaderNodeBsdfTransparent"); mx = k.n("ShaderNodeMixShader")
    k.une(k.mat("ADD", solido, k.mat("MULTIPLY", fres, 0.4), clamp=True), mx.inputs[0]); k.une(tr.outputs[0], mx.inputs[1]); k.une(vid.outputs[0], mx.inputs[2])
    ad = k.n("ShaderNodeAddShader"); k.une(mx.outputs[0], ad.inputs[0]); k.une(e.outputs[0], ad.inputs[1]); k.une(ad.outputs[0], k.out.inputs[0]); return k.m

# ==================================================================== ESCULPIR
def suave(x): x = np.clip(x, 0, 1); return x * x * (3 - 2 * x)

def curva(xs, ys, x):
    """Interpolación suave sin rebotes (PCHIP)"""
    xs, ys = np.asarray(xs, float), np.asarray(ys, float); h = np.diff(xs); d = np.diff(ys) / h; m = np.zeros_like(ys)
    for i in range(1, len(xs) - 1):
        if d[i - 1] * d[i] > 0:
            w1, w2 = 2 * h[i] + h[i - 1], h[i] + 2 * h[i - 1]; m[i] = (w1 + w2) / (w1 / d[i - 1] + w2 / d[i])
    m[0], m[-1] = d[0], d[-1]
    i = np.clip(np.searchsorted(xs, x) - 1, 0, len(h) - 1); t = (x - xs[i]) / h[i]
    return (2 * t**3 - 3 * t**2 + 1) * ys[i] + (t**3 - 2 * t**2 + t) * h[i] * m[i] + (-2 * t**3 + 3 * t**2) * ys[i + 1] + (t**3 - t**2) * h[i] * m[i + 1]

def sdf_poli(px, py, poli):
    """Distancia con signo a un polígono: + adentro"""
    d = np.full(px.shape, 1e9); dentro = np.zeros(px.shape, bool); n = len(poli)
    for i in range(n):
        (ax, ay), (bx, by) = poli[i], poli[(i + 1) % n]; ex, ey = bx - ax, by - ay
        t = np.clip(((px - ax) * ex + (py - ay) * ey) / (ex * ex + ey * ey + 1e-9), 0, 1)
        d = np.minimum(d, (px - ax - ex * t)**2 + (py - ay - ey * t)**2)
        c = (ay > py) != (by > py); dentro ^= c & (px < (bx - ax) * (py - ay) / (by - ay + 1e-12) + ax)
    d = np.sqrt(d); return np.where(dentro, d, -d)

def sdf_linea(px, py, pts):
    d = np.full(px.shape, 1e9)
    for (ax, ay), (bx, by) in zip(pts, pts[1:]):
        ex, ey = bx - ax, by - ay; t = np.clip(((px - ax) * ex + (py - ay) * ey) / (ex * ex + ey * ey + 1e-9), 0, 1)
        d = np.minimum(d, (px - ax - ex * t)**2 + (py - ay - ey * t)**2)
    return np.sqrt(d)

class Pieza:
    """
    est     = [(t, ancho_x, frente, atrás, forma, cx, cy)]  medio ancho y profundidades en cm; forma 2 = óvalo, 4 = caja
    bultos  = [(grados, t, sg, st, alto)]  músculos
    placas  = [(puntos [(grados, t)…], alto, opciones)]   opciones: luz=0..1 (ranura encendida), bisel, hundida
    lineas  = [(puntos, ancho, hondo, luz)]
    """
    def __init__(s, largo, est, arriba=False, bultos=(), placas=(), lineas=(), hondo=0.42, tapa=True, espejo=False, res=None):
        s.largo, s.est, s.arriba, s.bultos, s.placas, s.lineas, s.hondo, s.tapa, s.espejo, s.res = largo, est, arriba, bultos, placas, lineas, hondo, tapa, espejo, res or RES

    def malla(s, nombre):
        e = np.array([list(x) + [0] * (7 - len(x)) for x in s.est], float); T = e[:, 0]
        per = 2 * math.pi * np.max(np.sqrt(((e[:, 1])**2 + ((e[:, 2] + e[:, 3]) / 2)**2) / 2))
        nu, nv = max(12, int(s.largo / s.res)), max(24, int(per / s.res))
        t = np.linspace(0, 1, nu + 1)[:, None] * np.ones((1, nv)); a = np.linspace(-math.pi, math.pi, nv, endpoint=False)[None, :] * np.ones((nu + 1, 1))
        W, F, B, X, CX, CY = (curva(T, e[:, i], t) for i in range(1, 7))
        sa, ca = np.sin(a), np.cos(a); D = np.where(ca > 0, F, B)
        r = (np.abs(sa / W)**X + np.abs(ca / D)**X)**(-1 / X)
        gr = np.degrees(a)
        def difa(g): return (gr - g + 180) % 360 - 180
        for g, tt, sg, st, alto in s.bultos: r = r + alto * np.exp(-(difa(g) / sg)**2 - ((t - tt) / st)**2)
        # Plano de corte en cm: x = arco, y = altura
        rm = (W + (F + B) / 2) / 2; esc = math.radians(1) * rm
        top = np.full(r.shape, -9.0); alt = np.zeros(r.shape); luz = np.zeros(r.shape); bis = np.full(r.shape, 0.28)
        for pts, h, op in s.placas:
            g0 = sum(p[0] for p in pts) / len(pts); q = [((p[0] - g0), p[1]) for p in pts]
            # el arco cambia con la altura: se usa la escala de cada punto del polígono
            ey = [float(np.interp(p[1], t[:, 0], esc[:, 0])) for p in pts]; em = sum(ey) / len(ey)
            d = sdf_poli(difa(g0) * em, t * s.largo, [(p[0] * em, p[1] * s.largo) for p in q])
            c = op.get("hueco_c")
            if c: d = np.minimum(d, np.hypot(difa(c[0]) * em, (t - c[1]) * s.largo) - c[2])
            if op.get("luz"): luz = np.maximum(luz, (op["luz"] if op["luz"] >= NEON else 0) * np.exp(-((d + 0.26) / 0.095)**2))
            m = d > top; top = np.where(m, d, top); alt = np.where(m & (d > -0.5), h, alt); bis = np.where(m, op.get("bisel", 0.28), bis)
        sube = suave(top / bis + 0.05) if s.placas else np.ones(r.shape)
        h = -s.hondo + (s.hondo + alt) * sube
        borde = np.exp(-((top - 0.16) / 0.15)**2) if s.placas else np.zeros(r.shape); hueco = 1 - suave((top + 0.10) / 0.18) if s.placas else np.zeros(r.shape)
        luz = luz * (top < 0.0)
        for pts, an, ho, lu in s.lineas:
            g0 = sum(p[0] for p in pts) / len(pts); tm = sum(p[1] for p in pts) / len(pts); em = float(np.interp(tm, t[:, 0], esc[:, 0]))
            d = sdf_linea(difa(g0) * em, t * s.largo, [((p[0] - g0) * em, p[1] * s.largo) for p in pts])
            k = 1 - suave((d - an * 0.5) / 0.14); h = h - ho * k; hueco = np.maximum(hueco, k * (d < an * 0.62)); borde = np.maximum(borde, 0.7 * np.exp(-((d - an * 0.5 - 0.17) / 0.09)**2))
            if lu: luz = np.maximum(luz, lu * (1 - suave((d - an * 0.34) / 0.10)))
        r = r + h
        z = t * s.largo * (1 if s.arriba else -1); P = np.stack([CX + r * sa, CY - r * ca, z], -1)
        if s.espejo: P[..., 0] *= -1
        idx = np.arange((nu + 1) * nv).reshape(nu + 1, nv); A, Bq = idx[:-1], idx[1:]; A2, B2 = np.roll(A, -1, 1), np.roll(Bq, -1, 1)
        f = np.stack([A, A2, B2, Bq], -1).reshape(-1, 4)
        if s.arriba == s.espejo: f = f[:, ::-1]
        V = P.reshape(-1, 3) * CM; caras = [f]; ex = []
        me = bpy.data.meshes.new(nombre); tri = []
        if s.tapa:
            c0, c1 = len(V), len(V) + 1; V = np.vstack([V, P[0].mean(0) * CM, P[-1].mean(0) * CM])
            for fila, c, inv in ((idx[0], c0, False), (idx[-1], c1, True)):
                q = np.stack([np.roll(fila, -1), fila, np.full(nv, c)], -1); tri.append(q[:, ::-1] if inv ^ (s.arriba == s.espejo) else q)
        lazo = np.concatenate([f.reshape(-1)] + [q.reshape(-1) for q in tri]); ini = np.concatenate([np.arange(len(f)) * 4] + ([len(f) * 4 + np.arange(sum(len(q) for q in tri)) * 3] if tri else []))
        me.vertices.add(len(V)); me.vertices.foreach_set("co", V.astype(np.float32).ravel())
        me.loops.add(len(lazo)); me.loops.foreach_set("vertex_index", lazo.astype(np.int32)); me.polygons.add(len(ini)); me.polygons.foreach_set("loop_start", ini.astype(np.int32))
        me.update(calc_edges=True); me.polygons.foreach_set("use_smooth", np.ones(len(ini), bool))
        U = np.stack([t * s.largo + s.largo * 3.1, a * rm], -1).reshape(-1, 2); U = np.vstack([U, [[0, 0], [0, 0]]]) if s.tapa else U
        # costura de la UV: a va de -pi a pi; el último tramo se estira hacia adelante
        uvl = U[lazo].copy(); q4 = uvl[: len(f) * 4].reshape(-1, 4, 2); mx = q4[..., 1].max(1); mn = q4[..., 1].min(1); salto = (mx - mn) > per * 0.5
        q4[salto] = np.where(q4[salto][..., 1:] < 0, q4[salto][..., 1:] + per, q4[salto][..., 1:]) * [0, 1] + q4[salto] * [1, 0]
        me.uv_layers.new(name="UVMap").data.foreach_set("uv", uvl.astype(np.float32).ravel())
        for n, v in (("borde", borde), ("hueco", hueco), ("filo", luz)):
            x = v.reshape(-1); x = np.concatenate([x, [1 if n == "hueco" else 0] * 2]) if s.tapa else x
            me.attributes.new(n, "FLOAT", "POINT").data.foreach_set("value", x.astype(np.float32))
        return me

# ==================================================================== PIEZAS SUELTAS (lathe, cajas)
def torno(perfil, nombre, n=64, eje="Z"):
    """Gira un perfil [(radio, altura)] en cm"""
    bm = bmesh.new(); R = []
    for r, z in perfil: R.append([bm.verts.new((r * math.cos(a) * CM, r * math.sin(a) * CM, z * CM)) for a in (2 * math.pi * i / n for i in range(n))] if r > 1e-6 else [bm.verts.new((0, 0, z * CM))])
    for a, b in zip(R, R[1:]):
        for i in range(n):
            j = (i + 1) % n
            q = [a[i % len(a)], a[j % len(a)], b[j % len(b)], b[i % len(b)]]; q = [v for k, v in enumerate(q) if v not in q[:k]]
            if len(q) > 2: bm.faces.new(q)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    if eje != "Z": bmesh.ops.transform(bm, matrix=Matrix.Rotation(math.pi / 2, 4, "Y" if eje == "X" else "X"), verts=bm.verts)
    return _cierra(bm, nombre, 35)

def _cierra(bm, nombre, ang=35):
    me = bpy.data.meshes.new(nombre); bm.normal_update()
    for f in bm.faces: f.smooth = True
    for e in bm.edges:
        if len(e.link_faces) == 2 and e.calc_face_angle(0) > math.radians(ang): e.smooth = False
    bm.to_mesh(me); bm.free(); return me

def bloque(lx, ly, lz, nombre, canto=0.4, seg=3, afina=None):
    """Caja con cantos redondos, centrada. afina=(fx,fy) encoge la cara de abajo."""
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1)
    for v in bm.verts:
        if afina and v.co.z < 0: v.co.x *= afina[0]; v.co.y *= afina[1]
        v.co = Vector((v.co.x * lx, v.co.y * ly, v.co.z * lz)) * CM
    bmesh.ops.bevel(bm, geom=bm.edges[:], offset=canto * CM, segments=seg, profile=0.6, affect="EDGES")
    return _cierra(bm, nombre, 50)

def junta(mallas, nombre):
    """[(malla, matriz)] -> una sola malla, sin materiales"""
    bm = bmesh.new()
    for me, m in mallas:
        t = me.copy(); t.transform(m)
        if m.determinant() < 0: t.flip_normals()
        bm.from_mesh(t); bpy.data.meshes.remove(t)
    r = bpy.data.meshes.new(nombre); bm.to_mesh(r); bm.free(); return r

def T(x=0, y=0, z=0): return Matrix.Translation((x * CM, y * CM, z * CM))
def Rx(g): return Matrix.Rotation(math.radians(g), 4, "X")
def Ry(g): return Matrix.Rotation(math.radians(g), 4, "Y")
def Rz(g): return Matrix.Rotation(math.radians(g), 4, "Z")
ESP = Matrix.Diagonal((-1, 1, 1, 1))

# ==================================================================== ANATOMÍA (cm)
L_BRAZO, L_ANTE, L_MUSLO, L_PIERNA, TOBILLO = 30.0, 27.0, 45.0, 43.0, 9.0
HOMBRO, CADERA = (24.0, 0.5, 25.5), (10.8, 0.0, -4.0)     # hombro desde el pecho; cadera desde la pelvis
L_PECHO, L_VIENTRE = 35.0, 17.0

def esp(p): return [(-g, t) for g, t in p][::-1]
def par(placas):
    """Repite las placas del otro lado"""
    r = []
    for p, h, o in placas:
        o2 = dict(o)
        if "hueco_c" in o: o2["hueco_c"] = (-o["hueco_c"][0], *o["hueco_c"][1:])
        r += [(p, h, o), (esp(p), h, o2)]
    return r
def lpar(ls): return [x for p, a, h, l in ls for x in ((p, a, h, l), (esp(p), a, h, l))]

REACTOR = (0, 0.60, 5.4)
def pecho():
    c = dict(hueco_c=REACTOR)
    pl = par([
        ([(5, .505), (9, .43), (40, .455), (66, .56), (74, .70), (62, .86), (34, .905), (12, .87), (5, .77)], 0.55, dict(luz=.9, bisel=.42, **c)),
        ([(6, .905), (34, .94), (58, .905), (66, .965), (40, 1.0), (6, 1.0)], 0.35, {}),
        ([(6, .29), (30, .29), (52, .36), (58, .50), (38, .425), (8, .395)], 0.30, dict(luz=.35)),
        ([(6, .145), (26, .145), (48, .205), (52, .335), (30, .262), (6, .262)], 0.22, {}),
        ([(6, .0), (24, .0), (44, .05), (48, .18), (26, .118), (6, .118)], 0.12, {}),
        ([(62, .36), (84, .30), (104, .36), (104, .60), (82, .66), (70, .53)], 0.45, dict(bisel=.35)),
        ([(56, .02), (100, .02), (106, .33), (84, .27), (60, .33), (54, .19)], 0.25, dict(luz=.35)),
        ([(80, .70), (108, .63), (150, .62), (166, .70), (166, .93), (120, .95), (76, .92)], 0.6, dict(bisel=.40)),
        ([(110, .06), (164, .06), (164, .30), (112, .34)], 0.3, {}),
        ([(110, .37), (164, .33), (164, .59), (112, .59)], 0.42, dict(luz=.5)),
    ]) + [([(-3.6, .0), (3.6, .0), (3.6, .40), (-3.6, .40)], 0.05, {}), ([(-3.8, .80), (3.8, .80), (4.4, .99), (-4.4, .99)], 0.30, {})]
    for i in range(6): pl.append(([(171, .06 + i * .15), (189, .06 + i * .15), (186, .18 + i * .15), (174, .18 + i * .15)], 0.75, dict(luz=.4)))
    li = lpar([([(24, .52), (46, .56), (58, .66)], 0.18, 0.16, 0), ([(20, .84), (44, .87)], 0.16, 0.14, 0), ([(82, .74), (110, .69), (150, .69)], .18, .16, 0), ([(82, .42), (96, .42)], .32, .25, 1), ([(82, .465), (98, .465)], .32, .25, 1), ([(82, .51), (98, .51)], .32, .25, 1)])
    return Pieza(L_PECHO, [(0, 14.2, 9.6, 9.2, 2.5), (.22, 16.2, 11.2, 10.6, 2.6), (.5, 19.6, 12.4, 12.6, 2.7), (.74, 21.2, 11.8, 13.2, 2.7), (.88, 18.4, 9.6, 12.2, 2.5), (.965, 12.0, 7.6, 9.4, 2.2), (1, 7.6, 6.2, 6.8, 2.0)], True,
                 bultos=[(33, .66, 25, .17, 2.6), (-33, .66, 25, .17, 2.6), (100, .56, 24, .20, 1.6), (-100, .56, 24, .20, 1.6), (145, .74, 24, .14, 1.4), (-145, .74, 24, .14, 1.4), (0, .60, 9, .13, .9)], placas=pl, lineas=li, hondo=.55)

def vientre():
    pl = []
    for i in range(3):
        a = .05 + i * .315
        pl += par([([(3, a), (26 - i, a + .02), (30, a + .15), (26, a + .27), (3, a + .27)], .45, dict(luz=.35 if i else 0)), ([(36, a + .03), (72, a + .08), (76, a + .30), (37, a + .25)], .25, {}), ([(82, a + .08), (150, a + .03), (150, a + .25), (84, a + .30)], .2, {})])
        pl.append(([(162, a), (198, a), (194, a + .26), (166, a + .26)], .6, dict(luz=.3)))
    return Pieza(L_VIENTRE, [(0, 13.0, 9.2, 8.6, 2.5), (.45, 12.2, 9.0, 8.2, 2.4), (1, 14.0, 9.4, 9.2, 2.5)], True, placas=pl, hondo=.6)

def pelvis():
    pl = par([
        ([(8, .06), (40, .04), (66, .20), (70, .52), (30, .56), (9, .60)], .45, dict(luz=.6)), ([(76, .10), (118, .10), (120, .50), (78, .50)], .55, {}), ([(126, .06), (172, .06), (172, .54), (126, .52)], .4, {}),
        ([(12, .66), (42, .62), (56, .86), (24, .98), (12, .98)], .3, {}), ([(62, .60), (120, .58), (112, .80), (66, .80)], .2, {}), ([(126, .60), (170, .60), (170, .95), (128, .85)], .35, {})]) + \
        [([(-7, .02), (7, .02), (6, .52), (4, 1.0), (-4, 1.0), (-6, .52)], .8, dict(luz=.8, bisel=.4))]
    return Pieza(20, [(0, 13.4, 9.4, 9.2, 2.6), (.3, 15.8, 9.8, 11.0, 2.7), (.55, 15.4, 9.4, 11.0, 2.6), (.82, 9.6, 7.8, 8.6, 2.3), (1, 5.0, 5.6, 5.6, 2.0)], False, placas=pl, hondo=.5, lineas=[([(-2.5, .12), (2.5, .12)], .3, .25, 1), ([(-2.5, .20), (2.5, .20)], .3, .25, 1)])

def brazo():
    pl = [([(-52, .22), (-20, .16), (22, .16), (50, .24), (46, .74), (20, .84), (-24, .84), (-48, .72)], .5, dict(luz=.55, bisel=.4)),
          ([(60, .12), (104, .08), (112, .50), (100, .78), (62, .76)], .42, dict(luz=.3)), ([(122, .10), (176, .08), (182, .55), (166, .82), (112, .80)], .5, dict(bisel=.4)),
          ([(-60, .16), (-112, .10), (-118, .74), (-58, .70)], .2, {}), ([(-126, .12), (-170, .10), (-172, .78), (-126, .78)], .4, {}), ([(-60, .88), (60, .88), (64, .98), (-64, .98)], .35, {}), ([(70, .86), (290, .86), (290, .98), (70, .98)], .3, {})]
    return Pieza(L_BRAZO, [(0, 5.6, 5.8, 5.8, 2.2), (.18, 6.6, 6.6, 6.6, 2.3), (.45, 6.4, 6.9, 6.6, 2.3), (.75, 5.4, 5.6, 5.8, 2.3), (.92, 5.0, 4.9, 5.0, 2.3), (1, 4.3, 4.3, 4.3, 2.0)],
                 bultos=[(0, .46, 42, .20, 1.7), (180, .38, 45, .22, 1.5)], placas=pl, lineas=[([(-8, .30), (-8, .66)], .22, .2, 0), ([(76, .22), (92, .20), (96, .46)], .2, .16, 0), ([(140, .26), (160, .26)], .3, .25, 1), ([(140, .32), (160, .32)], .3, .25, 1)])

def ante():
    pl = [([(-46, .10), (0, .05), (44, .10), (40, .56), (22, .90), (-22, .90), (-40, .56)], .55, dict(luz=.4, bisel=.42)), ([(54, .06), (128, .04), (120, .50), (96, .88), (40, .90), (52, .56)], .6, dict(luz=.9, bisel=.42)),
          ([(138, .06), (214, .08), (210, .60), (200, .88), (120, .88), (130, .52)], .5, dict(bisel=.4)), ([(-56, .12), (-136, .10), (-150, .60), (-150, .88), (-40, .88), (-50, .58)], .4, {}), ([(-180, .93), (0, .93), (179, .93), (179, .99), (-180, .99)], .35, {})]
    return Pieza(L_ANTE, [(0, 4.5, 4.7, 4.7, 2.1), (.10, 5.8, 5.9, 5.8, 2.3), (.32, 6.6, 6.5, 6.2, 2.4), (.65, 5.4, 5.1, 5.0, 2.4), (.90, 4.2, 3.7, 3.7, 2.4), (1, 3.7, 3.1, 3.1, 2.2)],
                 bultos=[(70, .28, 40, .16, 1.0)], placas=pl, lineas=[([(80, .18), (84, .46), (72, .74)], .34, .28, 1), ([(-16, .22), (-10, .60)], .2, .18, 0), ([(16, .22), (10, .60)], .2, .18, 0), ([(168, .20), (188, .20)], .3, .25, 0), ([(168, .27), (188, .27)], .3, .25, 0), ([(168, .34), (188, .34)], .3, .25, 0)])

def muslo():
    pl = [([(-44, .10), (0, .05), (40, .12), (44, .60), (28, .84), (-26, .84), (-42, .62)], .6, dict(luz=.5, bisel=.45)), ([(52, .06), (112, .04), (118, .46), (108, .80), (40, .86), (54, .60)], .65, dict(luz=.7, bisel=.45)),
          ([(126, .10), (188, .12), (188, .82), (122, .82)], .5, dict(bisel=.4)), ([(-54, .16), (-118, .20), (-116, .80), (-38, .86), (-52, .62)], .35, {}), ([(-128, .20), (-164, .16), (-164, .82), (-126, .82)], .45, {})]
    return Pieza(L_MUSLO, [(0, 8.0, 8.6, 9.2, 2.2), (.15, 9.6, 9.6, 10.0, 2.4), (.4, 9.4, 9.6, 9.6, 2.4), (.72, 7.4, 7.6, 7.4, 2.4), (.92, 6.0, 6.2, 5.8, 2.3), (1, 5.0, 5.2, 5.2, 2.0)],
                 bultos=[(12, .42, 38, .22, 1.6), (165, .45, 40, .22, 1.2), (-40, .70, 26, .10, 1.0)], placas=pl, lineas=[([(0, .16), (0, .52)], .22, .2, 0), ([(70, .16), (96, .15), (100, .44)], .22, .18, 0), ([(72, .54), (94, .54)], .36, .28, 1), ([(70, .585), (92, .585)], .36, .28, 1), ([(68, .63), (90, .63)], .36, .28, 1)])

def pierna():
    pl = [([(-36, .02), (0, .0), (36, .02), (38, .40), (20, .92), (-20, .92), (-38, .40)], .75, dict(luz=.7, bisel=.45)), ([(46, .08), (108, .10), (116, .44), (96, .88), (30, .90), (48, .42)], .5, dict(luz=.3, bisel=.4)),
          ([(-46, .08), (-108, .10), (-116, .44), (-96, .88), (-30, .90), (-48, .42)], .5, dict(bisel=.4)), ([(118, .10), (176, .06), (176, .52), (126, .50)], .55, dict(bisel=.42)), ([(-118, .10), (-176, .06), (-176, .52), (-126, .50)], .55, dict(bisel=.42)), ([(124, .56), (236, .56), (220, .90), (140, .90)], .4, dict(luz=.4))]
    return Pieza(L_PIERNA, [(0, 5.4, 5.8, 5.4, 2.1), (.10, 6.6, 6.8, 6.8, 2.3), (.30, 7.2, 6.6, 8.2, 2.4), (.62, 5.6, 5.4, 6.0, 2.4), (.90, 4.6, 4.8, 4.8, 2.3), (1, 4.2, 4.4, 4.4, 2.1)],
                 bultos=[(150, .28, 34, .15, 1.6), (-150, .28, 34, .15, 1.6)], placas=pl, lineas=[([(-9, .10), (-6, .78)], .2, .2, 0), ([(9, .10), (6, .78)], .2, .2, 0), ([(0, .14), (0, .34)], .5, .3, 1), ([(76, .22), (84, .22)], .3, .25, 0), ([(76, .26), (86, .26)], .3, .25, 0), ([(76, .30), (86, .30)], .3, .25, 0)])

def hombrera():
    """Domo en tres láminas encimadas; el eje es el del brazo"""
    pl = [([(-70, .10), (-10, .04), (60, .04), (120, .08), (128, .34), (64, .30), (0, .30), (-74, .36)], .8, dict(bisel=.45)), ([(-74, .40), (0, .345), (64, .345), (130, .38), (134, .64), (66, .60), (0, .62), (-72, .66)], .65, dict(luz=.9, bisel=.45)),
          ([(-66, .70), (0, .665), (66, .645), (128, .68), (116, .92), (66, .96), (6, .94), (-56, .88)], .5, dict(luz=.35, bisel=.42)), ([(140, .10), (276, .10), (270, .80), (146, .80)], .3, {})]
    return Pieza(19, [(0, 2.2, 2.4, 2.4, 2.0), (.06, 5.4, 5.8, 5.8, 2.1), (.20, 9.0, 9.4, 9.2, 2.2, 1.0), (.42, 10.4, 10.6, 10.2, 2.3, 1.6), (.70, 9.6, 9.8, 9.6, 2.3, 1.8), (.92, 8.0, 8.4, 8.2, 2.3, 1.4), (1, 7.0, 7.4, 7.2, 2.2, 1.0)], placas=pl,
                 lineas=[([(20, .46), (44, .455), (70, .455)], .34, .28, 1), ([(30, .16), (84, .15)], .2, .18, 0)], hondo=.5)

def rodillera():
    return Pieza(13, [(0, 3.0, 3.2, 2.0, 2.2), (.18, 5.0, 5.4, 2.4, 2.4), (.5, 5.8, 6.6, 2.4, 2.4), (.82, 4.8, 5.4, 2.4, 2.4), (1, 3.2, 3.6, 2.0, 2.2)], placas=[([(-62, .30), (-30, .06), (30, .06), (62, .30), (54, .72), (24, .95), (-24, .95), (-54, .72)], .6, dict(luz=.7, bisel=.45))], lineas=[([(-22, .40), (0, .54), (22, .40)], .42, .3, 1), ([(-26, .22), (0, .32), (26, .22)], .2, .16, 0)])

def bota():
    """Largo hacia el frente: se arma parada y se acuesta"""
    pl = [([(-60, .30), (60, .30), (50, .66), (-50, .66)], .55, dict(luz=.5)), ([(-46, .70), (46, .70), (34, .97), (-34, .97)], .5, {}), ([(-64, .02), (64, .02), (64, .26), (-64, .26)], .5, {}), ([(68, .04), (118, .04), (112, .62), (62, .62)], .35, {}), ([(-68, .04), (-118, .04), (-112, .62), (-62, .62)], .35, {}), ([(60, .68), (112, .66), (92, .96), (44, .96)], .3, {}), ([(-60, .68), (-112, .66), (-92, .96), (-44, .96)], .3, {})]
    p = Pieza(29, [(0, 4.2, 4.6, 5.0, 2.8), (.10, 4.8, 6.6, 5.6, 2.9), (.30, 4.9, 7.4, 5.6, 2.9), (.52, 5.2, 3.4, 5.6, 3.0), (.80, 5.6, 0.4 + 1.2, 5.4, 3.0), (.95, 4.6, 0.9, 4.8, 2.8), (1, 3.2, 0.7, 4.0, 2.4)], placas=pl)
    return p

def dedo(l, r, nombre):
    """Falange: hueso oscuro con placa de armadura por el dorso (+Y). Va hacia -Z."""
    pl = [([(104, .10), (256, .10), (246, .90), (114, .90)], .22, dict(bisel=.14))]
    return Pieza(l, [(0, r * .82, r * .82, r * .82, 2.2), (.2, r, r, r, 2.4), (.8, r * .94, r * .92, r * .96, 2.4), (1, r * .72, r * .72, r * .72, 2.0)], placas=pl, hondo=.10, res=.10).malla(nombre)

def mano(cierra=1.0, nombre="mano", pulgar=None):
    """Mano derecha viendo la palma al frente (-Y), dedos a -Z, pulgar a -X… cierra 0 = abierta, 1 = agarrando. El centro del agarre queda en AGARRE."""
    M = [(Pieza(9.6, [(0, 3.2, 2.0, 2.2, 2.6), (.25, 4.1, 2.0, 2.4, 2.8), (.7, 4.5, 1.8, 2.3, 3.0), (1, 4.3, 1.5, 1.9, 2.8)], placas=[([(118, .10), (242, .10), (232, .74), (212, .92), (148, .92), (128, .74)], .42, dict(luz=.6, bisel=.28)), ([(-60, .12), (60, .12), (62, .90), (-62, .90)], .15, {})], lineas=[([(180, .24), (180, .66)], .3, .22, 1)], res=.12).malla("palma"), Matrix())]
    for i, (x, l) in enumerate(((-3.3, 1.0), (-1.1, 1.10), (1.1, 1.04), (3.3, .86))):
        m = T(x, 0.1, -9.5 + abs(i - 1.2) * .25) @ Ry((i - 1.5) * -2.0 * (1 - cierra))
        for j, (lf, r, g) in enumerate(((4.4, 1.02, 78), (3.0, .92, 88), (2.5, .82, 52))):
            m = m @ Rx(g * cierra + (8 if j else 4) * (1 - cierra)); M.append((dedo(lf * l, r, "f"), m)); m = m @ T(0, 0, -lf * l)
    p = cierra if pulgar is None else pulgar
    m = T(-3.6, -0.6, -3.0) @ Rz(-38 - 44 * p) @ Rx(26 + 16 * p) @ Ry(34 - 20 * p)
    for j, (lf, r, g) in enumerate(((4.2, 1.15, 6), (3.2, 1.0, 34), (2.6, .9, 42))):
        m = m @ Rx(g * p + 6 * (1 - p)); M.append((dedo(lf, r, "p"), m)); m = m @ T(0, 0, -lf)
    return junta(M, nombre)
AGARRE = Vector((0, -3.7, -9.0)) * CM; MANO = 1.18

def bola(r, nombre):
    """Articulación: esfera con ranuras"""
    p = []
    for i in range(41):
        a = math.pi * i / 40; k = r * (0.94 if i % 5 == 2 else 1.0); p.append((k * math.sin(a), -k * math.cos(a)))
    return torno(p, nombre, 56)

def disco(r, h, nombre):
    """Tapa de la bisagra, con aro de luz aparte"""
    return torno([(0, h), (r * .30, h), (r * .34, h * .8), (r * .56, h * .8), (r * .60, h * 1.05), (r * .88, h * 1.05), (r, h * .7), (r, 0), (0, 0)], nombre, 56)

# ==================================================================== CABEZAS
def cabeza_ultron(col):
    """Trae la del modelo 1 y la deja en una sola malla por material"""
    antes = set(bpy.data.objects)
    with bpy.data.libraries.load(CABEZA) as (de, a): a.collections = [c for c in de.collections if c.startswith("ULTRON")]
    c = a.collections[0]; bpy.context.scene.collection.children.link(c); bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get(); por = {}
    for o in c.all_objects:
        if o.type != "MESH" or o.hide_render or o.name.startswith(("HUMO", "Chispas", "cortes")): continue
        me = bpy.data.meshes.new_from_object(o.evaluated_get(dg), depsgraph=dg); me.transform(o.matrix_world)
        por.setdefault(o.data.materials[0].name if o.data.materials else "", [o.data.materials[0], []])[1].append(me)
    r = []
    for n, (mat, l) in por.items():
        bm = bmesh.new()
        for me in l: bm.from_mesh(me); bpy.data.meshes.remove(me)
        me = bpy.data.meshes.new("cabeza " + n); bm.to_mesh(me); bm.free(); me.materials.append(mat); r.append(me)
    for o in list(c.all_objects): bpy.data.objects.remove(o)
    bpy.data.collections.remove(c); return r

def cabeza_jarvis():
    """Casco liso: careta dorada, ojos azules, sienes con discos. (malla, material)"""
    est = [(0, 4.4, 5.0, 4.8, 2.3, 0, 1.0), (.08, 5.6, 7.2, 5.6, 2.4), (.22, 6.6, 8.6, 6.6, 2.5), (.42, 7.3, 9.0, 8.0, 2.5), (.62, 7.7, 9.1, 9.2, 2.4), (.80, 7.4, 8.4, 9.4, 2.3), (.92, 5.6, 6.2, 7.6, 2.1), (.98, 3.0, 3.4, 4.4, 2.0), (1, 1.0, 1.2, 1.6, 2.0)]
    careta = [([(-40, .74), (-44, .50), (-37, .30), (-24, .05), (24, .05), (37, .30), (44, .50), (40, .74), (22, .80), (0, .765), (-22, .80)], .35, dict(luz=.9, bisel=.35))]
    casco = [([(52, .18), (110, .16), (116, .52), (100, .84), (48, .84), (50, .52), (43, .30)], .3, dict(luz=.4)), ([(-52, .18), (-110, .16), (-116, .52), (-100, .84), (-48, .84), (-50, .52), (-43, .30)], .3, dict(luz=.4)), ([(-30, .845), (0, .81), (30, .845), (26, .99), (-26, .99)], .3, dict(luz=.5)), ([(122, .08), (238, .08), (238, .80), (122, .80)], .3, {}), ([(40, .88), (320, .88), (300, .98), (60, .98)], .2, {})]
    ojos = [([(9, .455), (30, .50), (34, .555), (12, .515)], 1.15, .9, 1)]
    lin = lpar([([(11, .478), (20, .497), (31, .528)], 1.0, .75, 3.0), ([(14, .20), (22, .34), (36, .38)], .22, .2, .6)]) + [([(-13, .17), (0, .155), (13, .17)], .5, .35, .9), ([(0, .60), (0, .75)], .3, .22, .8)]
    k = dict(bultos=[(0, .10, 26, .10, .7), (30, .37, 16, .08, .7), (-30, .37, 16, .08, .7), (0, .62, 60, .05, .35)], hondo=.35, res=.14)
    a = Pieza(24, est, True, placas=careta, lineas=lin, **k).malla("careta"); b = Pieza(24, [(t, w - .12, f - .30, at, *r) for t, w, f, at, *r in est], True, placas=casco, **k).malla("casco")
    return a, b

# ==================================================================== PERSONAJE
class Robot:
    """Arma todas las piezas una vez y luego solo las mueve con posar()"""
    def __init__(s, nombre, jarvis=False, escala=1.0, cab=1.24):
        s.nombre, s.jarvis, s.escala, s.cab = nombre, jarvis, escala, cab
        s.col = bpy.data.collections.new(nombre); bpy.context.scene.collection.children.link(s.col); s.o = {}; s.manos = {}
        if jarvis:
            s.m1 = mat_holograma("Holograma azul"); s.m2 = mat_holograma("Holograma dorado", ORO, "#FFDf90", 1.0, .45); s.m3 = mat_holograma("Holograma adentro", "#0A4C9C", AZUL, .45, .05); s.luz = mat_luz("Luz azul", "#58C4FF", 9)
        else:
            s.m1 = s.m2 = mat_armadura(); s.m3 = mat_simple("Mecanismo", "#0E0E10", .36, .95, .15); s.luz = mat_luz("Luz roja", ROJO, 9)
        def par_(n, pz, m):
            for l, e in (("I", False), ("D", True)): pz.espejo = e; s.pon(n + l, pz.malla(n + l), m)     # I = lado +X (su izquierda)
        s.pon("pecho", pecho().malla("pecho"), s.m1); s.pon("vientre", vientre().malla("vientre"), s.m2); s.pon("pelvis", pelvis().malla("pelvis"), s.m1)
        par_("brazo", brazo(), s.m1); par_("ante", ante(), s.m2); par_("muslo", muslo(), s.m1); par_("pierna", pierna(), s.m1); par_("hombrera", hombrera(), s.m2); par_("rodillera", rodillera(), s.m2)
        b = bota(); fix = Rx(90) @ Rz(180)      # acostada: la punta al frente
        for l, e in (("I", False), ("D", True)):
            b.espejo = e; me = b.malla("bota" + l); me.transform(T(0, 7.5, -3.4) @ Rx(-90)); s.pon("bota" + l, me, s.m1)
        for n, r in (("codo", 4.7), ("rodilla", 5.7), ("hom", 6.4), ("cad", 8.4), ("tob", 4.3), ("mun", 3.2)):
            me = bola(r, n)
            for l in "ID": s.pon(n + l, me, s.m3)
        for n, r, h in (("dcodo", 3.7, 1.3), ("drod", 4.3, 1.5)):
            me = disco(r, h, n); lu = torno([(r * .58, h * .82), (r * .58, h * .98), (r * .40, h * .98), (r * .40, h * .82)], n + "l", 48)
            for l in "ID":
                for q in "ab": s.pon(n + l + q, me, s.m1); s.pon(n + "l" + l + q, lu, s.luz)
        s.pon("cintura", torno([(9.0 + (0.7 if i % 2 else 0), -7 + i * 1.0) for i in range(15)], "cintura", 64), s.m3)
        # Reactor
        s.pon("rx1", torno([(5.5, -1), (5.5, .5), (5.0, .8), (4.4, .8), (4.2, .3), (4.2, -1)], "rx1", 72), s.m1); s.pon("rx2", torno([(4.2, -.2), (3.2, .05), (3.2, -.5)], "rx2", 72), s.luz)
        gajos = [(bloque(.55, 1.5, .7, "g", .1, 2), Rz(i * 36) @ T(0, 3.55, .15)) for i in range(10)]; s.pon("rx3", junta(gajos, "rx3"), s.m3)
        s.pon("rx4", torno([(3.2, -.6), (3.2, .35), (2.5, .55), (2.3, .1), (2.3, -.6)], "rx4", 72), s.m1); s.pon("rx5", torno([(0, .55), (1.5, .35), (2.3, -.1)], "rx5", 72), s.luz)
        if jarvis:
            a, b = cabeza_jarvis(); s.pon("cab0", a, s.m2); s.pon("cab1", b, s.m1)
            s.pon("cuello", torno([(5.0 + (.5 if i % 2 else 0), -3 + i * 1.1) for i in range(12)], "cuello", 56), s.m3)
        else:
            for i, me in enumerate(cabeza_ultron(s.col)):
                if me.materials[0].name.startswith(("Armadura", "Metal")): me.materials[0] = s.m1     # mismo metal que el cuerpo
                print("cabeza:", me.materials[0].name); s.pon(f"cab{i}", me, None)
    def pon(s, n, me, mat):
        if mat and not me.materials: me.materials.append(mat)
        o = bpy.data.objects.new(f"{s.nombre} {n}", me); s.col.objects.link(o); s.o[n] = o; return o
    def mueve(s, n, m): s.o[n].matrix_world = s.base @ m
    def mano(s, l, cierra, pulgar=None):
        k = (l, round(cierra, 2), pulgar)
        if k not in s.manos:
            me = mano(cierra, f"mano{l}{cierra}", pulgar)
            if l == "I": me.transform(ESP); me.flip_normals()     # la derecha trae el pulgar hacia -X
            me.materials.append(s.m1); s.manos[k] = me
        n = "mano" + l
        if n in s.o: s.o[n].data = s.manos[k]
        else: s.pon(n, s.manos[k], None)

    @staticmethod
    def ik(a, b, l1, l2, polo):
        """Dónde va el codo o la rodilla"""
        d = b - a; L = min(d.length, (l1 + l2) * .999); u = d.normalized(); x = (l1 * l1 - l2 * l2 + L * L) / (2 * L); h = math.sqrt(max(0, l1 * l1 - x * x))
        p = polo - u * polo.dot(u); p = p.normalized() if p.length > 1e-5 else u.orthogonal().normalized()
        return a + u * x + p * h, a + u * L
    @staticmethod
    def hueso(a, b, frente):
        """Marco de un hueso: -Z va de a hacia b, -Y ve a 'frente'"""
        z = (a - b).normalized(); y = -(frente - z * frente.dot(z)); y = y.normalized() if y.length > 1e-5 else z.orthogonal().normalized(); x = y.cross(z)
        m = Matrix((x, y, z)).transposed().to_4x4(); m.translation = a; return m

    def posar(s, p):
        """
        p: pelvis=(x,y,z cm), giro=(rx,ry,rz) pelvis, cintura=(…), torso=(…), cabeza=(…) en grados
           manos={'I','D'}: dict(en=(x,y,z) punto del agarre o de la muñeca, palma=dir, dedos=dir, cierra=0..1, polo=dir)
           pies={'I','D'}: dict(en=(x,y,z) tobillo, giro=(rx,ry,rz), polo=dir)
           base = matriz del personaje
        """
        def rot(g): return Rz(g[2]) @ Ry(g[1]) @ Rx(g[0])
        s.base = p.get("base", Matrix()) @ Matrix.Scale(s.escala, 4)
        P = T(*p["pelvis"]) @ rot(p.get("giro", (0, 0, 0))); s.mueve("pelvis", P @ T(0, 0, 9)); s.mueve("cintura", P @ T(0, 0, 11))
        V = P @ T(0, 0, 10) @ rot(p.get("cintura", (0, 0, 0))); s.mueve("vientre", V)
        C = V @ T(0, 0, L_VIENTRE - 2) @ rot(p.get("torso", (0, 0, 0))); s.mueve("pecho", C)
        zr = L_PECHO * REACTOR[1]
        for n in ("rx1", "rx2", "rx3", "rx4", "rx5"): s.mueve(n, C @ T(0, -13.6, zr) @ Rx(90 - 3))
        H = C @ T(0, -1.0, L_PECHO - 1.5) @ rot(p.get("cabeza", (0, 0, 0)))
        if s.jarvis:
            s.mueve("cuello", C @ T(0, -.5, L_PECHO - 2)); K = H @ T(0, -.5, 6.5) @ Matrix.Scale(s.cab, 4)
        else: K = H @ T(0, -.8, 7.0) @ Matrix.Scale(s.cab, 4)
        for n in s.o:
            if n.startswith("cab") : s.mueve(n, K)
        s.cara = s.base @ K
        for l, sg in (("I", 1), ("D", -1)):
            # brazo
            h = p["manos"][l]; S_ = C @ (Vector((HOMBRO[0] * sg, HOMBRO[1], HOMBRO[2])) * CM + Vector(h.get("hombro", (0, 0, 0))) * CM)
            pal, ded = Vector(h["palma"]).normalized(), Vector(h["dedos"]).normalized()
            z = -ded; y = -(pal - z * pal.dot(z)).normalized(); R = Matrix((y.cross(z), y, z)).transposed()
            if h.get("libre"): W = Vector(h["en"]) * CM
            else: W = Vector(h["en"]) * CM - R @ AGARRE * MANO
            E, W2 = s.ik(S_, W, L_BRAZO * CM, L_ANTE * CM, Vector(h.get("polo", (sg * .4, 1, -.6))))
            flex = (W2 - E).normalized() - (E - S_).normalized(); flex = flex if flex.length > .08 else -Vector(h.get("polo", (0, 1, 0)))
            mb = s.hueso(S_, E, flex); s.mueve("brazo" + l, mb); s.mueve("hom" + l, mb); s.mueve("codo" + l, Matrix.Translation(E) @ mb.to_3x3().to_4x4())
            # el antebrazo gira a la mitad entre el codo y la mano
            ma0 = s.hueso(E, W2, flex); s.mueve("ante" + l, ma0)
            for q, k in (("a", 1), ("b", -1)):
                md = Matrix.Translation(E) @ ma0.to_3x3().to_4x4() @ T(k * 3.9, 0, 0) @ Ry(90 * k); s.mueve("dcodo" + l + q, md); s.mueve("dcodol" + l + q, md)
            # hombrera: sigue al brazo a medias, viendo hacia afuera
            fuera = (C.to_3x3() @ Vector((sg, 0, .15))).normalized(); ar = (C.to_3x3() @ Vector((sg * .30, 0, 1))).normalized(); dirb = (S_ - E).normalized()
            zz = (ar * .62 + (dirb if dirb.dot(ar) > -.2 else fuera * -1 + ar * .6) * .38).normalized()
            xx = (fuera * sg - zz * (fuera * sg).dot(zz)).normalized(); yy = zz.cross(xx)
            mh = Matrix((xx, yy, zz)).transposed().to_4x4(); mh.translation = S_ + zz * 8.0 * CM + fuera * .6 * CM; s.mueve("hombrera" + l, mh)
            s.mano(l, h.get("cierra", 1.0), h.get("pulgar")); mm = R.to_4x4() @ Matrix.Scale(MANO, 4); mm.translation = W2; s.mueve("mano" + l, mm); s.mueve("mun" + l, mm)
            # pierna
            f = p["pies"][l]; Q = P @ (Vector((CADERA[0] * sg, CADERA[1], CADERA[2])) * CM); A = Vector(f["en"]) * CM
            K_, A2 = s.ik(Q, A, L_MUSLO * CM, L_PIERNA * CM, Vector(f.get("polo", (sg * .15, -1, 0))))
            fr = -((A2 - K_).normalized() - (K_ - Q).normalized()); fr = fr if fr.length > .08 else Vector(f.get("polo", (0, -1, 0)))
            mu = s.hueso(Q, K_, fr); s.mueve("muslo" + l, mu); s.mueve("cad" + l, mu); mp = s.hueso(K_, A2, fr); s.mueve("pierna" + l, mp @ T(0, 0, -1)); s.mueve("rodilla" + l, mp); s.mueve("tob" + l, Matrix.Translation(A2))
            med = s.hueso(K_, K_ + ((K_ - Q).normalized() + (A2 - K_).normalized()), fr); s.mueve("rodillera" + l, med @ T(0, -1.6, 6.0))
            for q, k in (("a", 1), ("b", -1)):
                md = Matrix.Translation(K_) @ mp.to_3x3().to_4x4() @ T(k * 4.9, 0, 0) @ Ry(90 * k); s.mueve("drod" + l + q, md); s.mueve("drodl" + l + q, md)
            s.mueve("bota" + l, Matrix.Translation(A2) @ rot(f.get("giro", (0, 0, 0))))
        bpy.context.view_layer.update()

DE_PIE = dict(pelvis=(0, 0, 101), manos={l: dict(en=(sg * 38, 2, 82), libre=True, palma=(-sg, -.3, 0), dedos=(sg * .1, -.05, -1), cierra=.35, polo=(sg * .5, 1, 0)) for l, sg in (("I", 1), ("D", -1))},
              pies={l: dict(en=(sg * 14, 2, TOBILLO), giro=(0, 0, sg * 12)) for l, sg in (("I", 1), ("D", -1))})

# -*- coding: utf-8 -*-
"""
ULTRON - MODELO 1: CABEZA  (Blender 5.x, Cycles)

Cómo se usa:
  En Blender:   pestaña Scripting > Abrir este archivo > Run Script
  En terminal:  blender -b -P cabeza_ultron.py -- --render
  Sin Blender:  pip install bpy  &&  python cabeza_ultron.py --render

Opciones: --render (foto final)  --fotogramas (ojos abiertos / a medias / cerrados)
          --muestras 1024  --escala 100  --salida carpeta

PARA CAMBIAR COLOR, TAMAÑO O LUCES: solo toca el bloque AJUSTES de aquí abajo.
"""
import bpy, bmesh, math, os, random, sys
from mathutils import Vector, Matrix
from mathutils.bvhtree import BVHTree

# ====================================================================
# AJUSTES
# ====================================================================
ROJO        = "#FF0000"   # ojos, filos y luz de abajo
METAL       = "#222222"   # color de la armadura
ALTO, ANCHO, PROFUNDO = 20.0, 15.0, 18.0   # cm (solo la cabeza, sin cuello)
RUGOSIDAD, METALICO   = 0.30, 0.90
FILO_MM     = 2.0         # ancho del filo rojo entre placas
FILO_BRILLO = 2.2
OJOS_BRILLO = 8.0         # intensidad de los ojos
PARPADEO_S  = 3.0         # cada cuántos segundos parpadea
LUZ_BLANCA_W, LUZ_ROJA_W, LUZ_RELLENO_W = 1000, 500, 100
CAMARA_CM, LENTE_MM = 60, 50
HUMO        = 1.0         # 0 = sin humo
CHISPAS     = 70          # 0 = sin chispas
MUESTRAS    = 1024
RES_X, RES_Y, FPS = 1920, 1080, 24
# ====================================================================

args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:]
def opcion(n, d): return type(d)(args[args.index(n) + 1]) if n in args else d
MUESTRAS = opcion("--muestras", MUESTRAS)
ESCALA   = opcion("--escala", 100)
GIRO     = opcion("--giro", 0.0)          # gira la cabeza (grados) para verla de lado
try: AQUI = os.path.dirname(os.path.abspath(__file__))
except NameError: AQUI = bpy.path.abspath("//")
SALIDA   = opcion("--salida", AQUI)
CM = 0.01
random.seed(7)


def lineal(hexa, a=1.0):
    """#RRGGBB (pantalla) -> color lineal de Blender"""
    c = [int(hexa[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (a,)


bpy.ops.wm.read_factory_settings(use_empty=True)
escena = bpy.context.scene
col = bpy.data.collections.new("ULTRON cabeza"); escena.collection.children.link(col)


# ====================================================================
# MATERIALES
# ====================================================================
def material(nombre):
    m = bpy.data.materials.new(nombre)
    if not m.node_tree: m.use_nodes = True
    nt = m.node_tree; nt.nodes.clear()
    return m, nt, nt.nodes.new("ShaderNodeOutputMaterial")

def nodo(nt, tipo, **v):
    n = nt.nodes.new(tipo)
    for k, x in v.items():
        if hasattr(n, k): setattr(n, k, x)
    return n

def mate(nt, op, a, b=None, c=None, clamp=False):
    n = nt.nodes.new("ShaderNodeMath"); n.operation = op; n.use_clamp = clamp
    for i, x in enumerate((a, b, c)):
        if x is None: continue
        if hasattr(x, "links") or hasattr(x, "is_linked"): nt.links.new(x, n.inputs[i])
        else: n.inputs[i].default_value = x
    return n.outputs[0]

def ruido(nt, vec, escala, detalle=4.0, rug=0.55, dist=0.0):
    n = nt.nodes.new("ShaderNodeTexNoise")
    n.inputs["Scale"].default_value = escala; n.inputs["Detail"].default_value = detalle
    n.inputs["Roughness"].default_value = rug; n.inputs["Distortion"].default_value = dist
    nt.links.new(vec, n.inputs["Vector"])
    return n.outputs[0]

def rango(nt, x, a, b, c, d):
    n = nt.nodes.new("ShaderNodeMapRange"); nt.links.new(x, n.inputs[0])
    for i, v in enumerate((a, b, c, d)): n.inputs[i + 1].default_value = v
    return n.outputs[0]

def metal_cepillado(nombre, con_uv=True, color=METAL, rug=RUGOSIDAD, rayado=1.0):
    """Metal negro: rayas finas del cepillado, manchas de uso y orillas gastadas."""
    m, nt, out = material(nombre); L = nt.links
    p = nt.nodes.new("ShaderNodeBsdfPrincipled"); L.new(p.outputs[0], out.inputs[0])
    tc = nt.nodes.new("ShaderNodeTexCoord")
    base = tc.outputs["UV"] if con_uv else tc.outputs["Object"]
    esc = 1.0 if con_uv else 100.0            # el UV ya viene en cm
    def estira(x, y, z=1.0):
        mp = nt.nodes.new("ShaderNodeMapping"); L.new(base, mp.inputs[0])
        mp.inputs["Scale"].default_value = (x * esc, y * esc, z * esc)
        mp.inputs["Rotation"].default_value = (0.5, 0.3, 0.64)      # sin este giro se ven costuras verticales
        return mp.outputs[0]
    finas  = ruido(nt, estira(0.35, 26, 26), 1.0, 3)
    medias = ruido(nt, estira(0.12, 7, 7), 1.0, 4)
    manchas = ruido(nt, estira(0.45, 0.45, 0.45), 1.0, 6, 0.6, 0.6)
    rayones = ruido(nt, estira(0.5, 9, 9), 1.0, 1, 0.4, 0.35)
    rayon = rango(nt, rayones, 0.70, 0.74, 0.0, 1.0)

    # Orillas gastadas: donde la normal redondeada no coincide con la real
    bv = nt.nodes.new("ShaderNodeBevel"); bv.samples = 4; bv.inputs[0].default_value = 0.0011
    ge = nt.nodes.new("ShaderNodeNewGeometry")
    dt = nt.nodes.new("ShaderNodeVectorMath"); dt.operation = "DOT_PRODUCT"
    L.new(bv.outputs[0], dt.inputs[0]); L.new(ge.outputs["Normal"], dt.inputs[1])
    orilla = rango(nt, dt.outputs["Value"], 0.985, 0.86, 0.0, 1.0)
    orilla = mate(nt, "MULTIPLY", orilla, rango(nt, manchas, 0.38, 0.62, 0.15, 1.0), clamp=True)

    c = lineal(color)
    mx = nt.nodes.new("ShaderNodeMix"); mx.data_type = "RGBA"
    mx.inputs[6].default_value = c; mx.inputs[7].default_value = tuple(min(1, v * 9) for v in c[:3]) + (1,)
    L.new(mate(nt, "ADD", mate(nt, "MULTIPLY", orilla, 0.75), mate(nt, "MULTIPLY", rayon, 0.10 * rayado), clamp=True), mx.inputs[0])
    osc = nt.nodes.new("ShaderNodeMix"); osc.data_type = "RGBA"; osc.blend_type = "MULTIPLY"; osc.inputs[0].default_value = 1
    L.new(mx.outputs[2], osc.inputs[6]); L.new(rango(nt, medias, 0.3, 0.7, 0.72, 1.25), osc.inputs[7])
    L.new(osc.outputs[2], p.inputs["Base Color"])

    r = mate(nt, "ADD", rug - 0.05, mate(nt, "MULTIPLY", manchas, 0.10))
    r = mate(nt, "ADD", r, mate(nt, "MULTIPLY", mate(nt, "SUBTRACT", medias, 0.5), 0.12), clamp=True)
    L.new(r, p.inputs["Roughness"])
    p.inputs["Metallic"].default_value = METALICO
    if con_uv:      # brillo alargado, atravesado a las rayas de cada placa
        tg = nt.nodes.new("ShaderNodeTangent"); tg.direction_type = "UV_MAP"; tg.uv_map = "UVMap"
        L.new(tg.outputs[0], p.inputs["Tangent"])
        p.inputs["Anisotropic"].default_value = 0.55 * rayado; p.inputs["Anisotropic Rotation"].default_value = 0.25

    b1 = nt.nodes.new("ShaderNodeBump"); b1.inputs["Strength"].default_value = 0.16 * rayado; b1.inputs["Distance"].default_value = 0.0004
    L.new(finas, b1.inputs["Height"])
    b2 = nt.nodes.new("ShaderNodeBump"); b2.inputs["Strength"].default_value = 0.10; b2.inputs["Distance"].default_value = 0.0010
    L.new(manchas, b2.inputs["Height"]); L.new(b1.outputs[0], b2.inputs["Normal"])
    L.new(b2.outputs[0], p.inputs["Normal"])
    return m

def emisivo(nombre, color, fuerza):
    m, nt, out = material(nombre)
    e = nt.nodes.new("ShaderNodeEmission"); e.inputs[0].default_value = lineal(color); e.inputs[1].default_value = fuerza
    nt.links.new(e.outputs[0], out.inputs[0])
    return m, nt, e

M_ARMADURA = metal_cepillado("Armadura negra cepillada")
M_PIEZA    = metal_cepillado("Piezas de metal", con_uv=False, rayado=0.5)
M_OSCURO   = metal_cepillado("Interior oscuro", con_uv=False, color="#0C0C0C", rug=0.5, rayado=0.2)
M_FILO, _, _ = emisivo("Filo rojo", ROJO, FILO_BRILLO)

def material_ojos():
    """Rojo emisivo con LEDs adentro. El parpadeo es un driver: se cambia con PARPADEO_S."""
    m, nt, e = emisivo("Ojos", ROJO, OJOS_BRILLO); L = nt.links
    val = nt.nodes.new("ShaderNodeValue"); val.name = "INTENSIDAD"; val.label = "Intensidad (parpadeo)"
    ciclo = int(PARPADEO_S * FPS)
    d = val.outputs[0].driver_add("default_value").driver
    d.type = "SCRIPTED"
    # Cerrados 4 cuadros antes de terminar cada ciclo; bajan y suben en 3 cuadros
    d.expression = f"{OJOS_BRILLO}*(0.004+0.996*pow(min(1,max(0,abs(fmod(frame,{ciclo})-{ciclo - 6})-1)/3),2.6))"
    tc = nt.nodes.new("ShaderNodeTexCoord"); sp = nt.nodes.new("ShaderNodeSeparateXYZ"); L.new(tc.outputs["UV"], sp.inputs[0])
    # UV en cm: x a lo largo del ojo, y a lo alto
    lx = mate(nt, "PINGPONG", mate(nt, "ADD", sp.outputs[0], 20.0), 0.12)
    leds = rango(nt, lx, 0.010, 0.030, 0.10, 1.0)
    centro = rango(nt, mate(nt, "ABSOLUTE", sp.outputs[1]), 0.10, 0.50, 1.0, 0.0)
    centro = mate(nt, "ADD", mate(nt, "POWER", centro, 2.2), 0.045)
    L.new(mate(nt, "MULTIPLY", val.outputs[0], mate(nt, "MULTIPLY", leds, centro)), e.inputs[1])
    return m
M_OJOS = material_ojos()


# ====================================================================
# JAULA: puntos de media cabeza en cm (x derecha, y negativa = frente, z arriba)
# ====================================================================
P = dict(
    # careta (frente plana)
    a1=(0, -8.95, 11.2), a2=(5.4, -8.45, 13.3), a3=(6.0, -8.35, 9.2), a4=(3.5, -8.65, 7.1), a5=(0, -8.95, 5.6),
    b1=(3.0, -8.45, 3.0), b2=(2.2, -8.1, 0.1), b3=(0, -8.3, 0.0),
    c1=(5.3, -7.4, 3.5), c2=(4.1, -6.8, 0.6),
    # lados
    d1=(7.0, -4.6, 8.8), d2=(6.65, -4.3, 13.0), d3=(6.6, -3.4, 4.0), d4=(5.4, -2.4, 1.7),
    e1=(6.7, 1.0, 5.0), e2=(5.6, 1.2, 3.4), e3=(6.7, 4.4, 12.6), e4=(6.8, 4.2, 6.8),
    # frente alta y cráneo
    f1=(0, -7.3, 16.3), f2=(4.6, -6.4, 15.9), f3=(4.7, -2.6, 18.0), f4=(2.5, -2.9, 19.3), f5=(0, -3.2, 19.6),
    g1=(2.5, 4.0, 19.0), g2=(0, 4.0, 19.3), g3=(4.7, 4.4, 17.3),
    h1=(3.9, 7.7, 13.0), h2=(0, 8.4, 13.3), h3=(3.9, 7.1, 7.4), h4=(0, 7.8, 7.2),
    n1=(0, -2.4, 2.0),
)
# nombre: (caras, dirección del cepillado, escalón interior cm o 0, brillo del filo)
PLACAS = {
    "careta":        ([("a1", "a2", "a3", "a4", "a5")], "x", 0.0),
    "menton":        ([("a5", "a4", "b1", "b2", "b3")], "z", 0.0),
    "pomulo":        ([("a3", "c1", "b1", "a4")], "x", 0.0),
    "mandibula":     ([("b1", "c1", "c2", "b2")], "x", 0.0),
    "sien frontal":  ([("a2", "d2", "d1", "a3")], "z", 0.0),
    "mejilla":       ([("a3", "d1", "d3", "c1")], "z", 0.0),
    "mandibula lado": ([("c1", "d3", "d4", "c2")], "y", 0.0),
    "bisagra":       ([("d3", "e1", "e2", "d4")], "y", 0.0),
    "oido":          ([("d2", "e3", "e4", "e1", "d3", "d1")], "y", 0.0),
    "frente":        ([("a1", "f1", "f2", "a2")], "z", 0.0),
    "sien alta":     ([("a2", "f2", "f3", "d2")], "y", 0.0),
    "craneo lado":   ([("d2", "f3", "g3", "e3")], "y", 0.6),
    "craneo frente": ([("f1", "f5", "f4", "f3", "f2")], "x", 0.0),
    "craneo canto":  ([("f4", "g1", "g3", "f3")], "y", 0.0),
    "craneo arriba": ([("f5", "g2", "g1", "f4")], "y", 0.0),
    "nuca alta":     ([("g2", "h2", "h1", "g3", "g1")], "x", 0.6),
    "nuca lado":     ([("g3", "h1", "e3"), ("e3", "h1", "h3", "e4")], "x", 0.0),
    "nuca baja":     ([("h2", "h4", "h3", "h1")], "x", 0.6),
    "quijada abajo": ([("b3", "b2", "c2", "d4", "n1")], "x", 0.0),
}
CENTRO = Vector((0, 0, 10))
V = {k: Vector(v) for k, v in P.items()}

def aplanar(vueltas=400):
    """Mueve poquito los puntos para que cada placa sea de verdad plana (si no, el metal sale arrugado)."""
    ini = {k: v.copy() for k, v in V.items()}
    polis = [c for caras, *_ in PLACAS.values() for c in caras if len(c) > 3]
    for _ in range(vueltas):
        mueve = {k: [] for k in V}
        for c in polis:
            q = [V[k] for k in c]; cen = sum(q, Vector()) / len(q); n = Vector()
            for a, b in zip(q, q[1:] + q[:1]): n += (a - cen).cross(b - cen)
            n.normalize()
            for k in c: mueve[k].append(-n * (V[k] - cen).dot(n))
        for k, l in mueve.items():
            if l: V[k] += sum(l, Vector()) / len(l) + (ini[k] - V[k]) * 0.002
            if ini[k].x == 0: V[k].x = 0
aplanar()
DIR = {"x": Vector((1, 0, 0)), "y": Vector((0, 1, 0)), "z": Vector((0, 0, 1))}


def objeto(nombre, bm, mats, escala=True):
    if escala: bmesh.ops.scale(bm, vec=(CM,) * 3, verts=bm.verts)
    me = bpy.data.meshes.new(nombre); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new(nombre, me); col.objects.link(o)
    for m in (mats if isinstance(mats, (list, tuple)) else [mats]): me.materials.append(m)
    return o

def jaula():
    """Malla completa (los dos lados), para el núcleo y para apoyar piezas encima."""
    bm = bmesh.new(); vs = {}
    def v(k, s):
        q = V[k]; key = (k, 1 if q.x == 0 else s)
        if key not in vs: vs[key] = bm.verts.new((q.x * s, q.y, q.z))
        return vs[key]
    for caras, *_ in PLACAS.values():
        for c in caras:
            for s in (1, -1):
                w = [v(k, s) for k in c]
                if s < 0: w.reverse()
                w = [x for i, x in enumerate(w) if x is not w[i - 1]]
                bm.faces.new(w)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    return bm

_bm = jaula()
_t = _bm.copy(); bmesh.ops.triangulate(_t, faces=_t.faces); BVH = BVHTree.FromBMesh(_t); _t.free()

def apoyo(origen, hacia):
    """Punto y normal de la cabeza al disparar un rayo (en cm)."""
    loc, n, *_ = BVH.ray_cast(Vector(origen), Vector(hacia).normalized())
    if n.dot(Vector(hacia)) > 0: n = -n
    return loc, n

def marco(loc, n, eje, giro=0.0):
    """Matriz: Z = normal, X = 'eje' acostado en la superficie, girado 'giro' grados."""
    x = (eje - n * eje.dot(n)).normalized(); y = n.cross(x)
    m = Matrix((x, y, n)).transposed().to_4x4(); m.translation = loc
    return m @ Matrix.Rotation(math.radians(giro), 4, "Z")

def caja(m, lx, ly, lz, dz=0.0):
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1)
    bmesh.ops.transform(bm, matrix=m @ Matrix.Translation((0, 0, dz)) @ Matrix.Diagonal((lx, ly, lz, 1)), verts=bm.verts)
    return bm

def unir(lista):
    r = bmesh.new()
    for b in lista:
        me = bpy.data.meshes.new("t"); b.to_mesh(me); b.free(); r.from_mesh(me); bpy.data.meshes.remove(me)
    return r


# ====================================================================
# CORTES: ojos, cejas y rejillas (se restan de las placas)
# ====================================================================
OJO_L, OJO_H, OJO_GIRO = 3.8, 0.95, 18
CEJA_L, CEJA_H, CEJA_GIRO = 4.0, 0.26, 21
marcos_ojos, marcos_cejas, marcos_rejas = [], [], []
for s in (1, -1):
    l, n = apoyo((s * 2.95, -30, 10.25), (0, 1, 0)); marcos_ojos.append(marco(l, n, Vector((s, 0, 0)), OJO_GIRO if s > 0 else -OJO_GIRO))
    l, n = apoyo((s * 2.95, -30, 13.62), (0, 1, 0)); marcos_cejas.append(marco(l, n, Vector((s, 0, 0)), CEJA_GIRO if s > 0 else -CEJA_GIRO))
    for i in range(3):      # de frente, en el pómulo
        l, n = apoyo((s * (4.62 + i * 0.12), -30, 6.75 - i * 0.62), (0, 1, 0))
        marcos_rejas.append(marco(l, n, Vector((s, 0, 0)), s * 33))

cortes = [caja(m, OJO_L + 0.5, OJO_H + 0.5, 3.0) for m in marcos_ojos] + \
         [caja(m, CEJA_L, CEJA_H, 1.6) for m in marcos_cejas] + \
         [caja(m, 1.5, 0.22, 1.6) for m in marcos_rejas]
CORTE = objeto("cortes (invisible)", unir(cortes), [])
CORTE.hide_render = True; CORTE.display_type = "WIRE"; CORTE.hide_viewport = True


# ====================================================================
# PLACAS DE ARMADURA
# ====================================================================
def uv_cepillado(bm, eje):
    uv = (bm.loops.layers.uv.get("UVMap") or bm.loops.layers.uv.new("UVMap"))
    n = sum((f.normal * f.calc_area() for f in bm.faces), Vector()).normalized()
    u = DIR[eje] - n * DIR[eje].dot(n)
    if u.length < 0.2: u = DIR["x"] - n * n.x
    u.normalize(); w = n.cross(u); az = random.uniform(-50, 50)
    for f in bm.faces:
        for lp in f.loops: lp[uv].uv = (lp.vert.co.dot(u) + az, lp.vert.co.dot(w) + az * 0.37)

def placa(nombre, caras, eje, escalon, lado):
    bm = bmesh.new(); vs = {}
    al_centro = any(sum(V[k].x == 0 for k in c) >= 2 for c in caras)
    for s in ((1, -1) if al_centro else (lado,)):
        for c in caras:
            w = []
            for k in c:
                q = V[k]; key = (k, 1 if q.x == 0 else s)
                if key not in vs: vs[key] = bm.verts.new((q.x * s, q.y, q.z))
                w.append(vs[key])
            bm.faces.new(w if s > 0 else w[::-1])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.normal_update()
    f0 = max(bm.faces, key=lambda f: f.calc_area())
    if f0.normal.dot(f0.calc_center_median() - CENTRO) < 0:
        bmesh.ops.reverse_faces(bm, faces=bm.faces)
    # Encoge la orilla: entre placa y placa queda el filo
    r = bmesh.ops.inset_region(bm, faces=bm.faces[:], thickness=FILO_MM / 20, use_even_offset=True, use_boundary=True)
    bmesh.ops.delete(bm, geom=r["faces"], context="FACES")
    if escalon:   # panel interior hundido
        r = bmesh.ops.inset_region(bm, faces=bm.faces[:], thickness=escalon, use_even_offset=True, use_boundary=True)
        adentro = [f for f in bm.faces if f not in set(r["faces"])]
        bmesh.ops.inset_region(bm, faces=adentro, thickness=0.09, depth=-0.12, use_even_offset=True, use_boundary=True)
    bm.normal_update(); uv_cepillado(bm, eje)
    o = objeto(nombre + (" der" if lado > 0 and not al_centro else "" if al_centro else " izq"), bm, M_ARMADURA)
    m = o.modifiers.new("Grosor", "SOLIDIFY"); m.thickness = 0.42 * CM; m.offset = -1; m.use_even_offset = True
    if nombre in ("careta", "frente", "mejilla", "pomulo"):
        b = o.modifiers.new("Cortes", "BOOLEAN"); b.object = CORTE; b.solver = "EXACT"; b.operation = "DIFFERENCE"
    b = o.modifiers.new("Canto", "BEVEL"); b.width = 0.055 * CM; b.segments = 3; b.limit_method = "ANGLE"; b.angle_limit = math.radians(28)
    liso = nombre not in ("careta", "frente")      # las que llevan ojos y cejas van planas: suavizadas salen con grietas
    b.harden_normals = liso
    for f in o.data.polygons: f.use_smooth = liso
    return al_centro

for nombre, (caras, eje, esc) in PLACAS.items():
    if not placa(nombre, caras, eje, esc, 1): placa(nombre, caras, eje, esc, -1)

# Núcleo que brilla entre las placas
_bm.normal_update()
for v in _bm.verts: v.co -= v.normal * 0.30
nucleo = objeto("Nucleo (filos rojos)", _bm, M_FILO)
b = nucleo.modifiers.new("Cortes", "BOOLEAN"); b.object = CORTE; b.solver = "EXACT"


# ====================================================================
# OJOS, CEJAS, REJILLAS
# ====================================================================
def tablero(m, lx, ly, dz, mat, nombre):
    """Rectángulo con UV en cm, hundido dz."""
    bm = bmesh.new(); uv = (bm.loops.layers.uv.get("UVMap") or bm.loops.layers.uv.new("UVMap"))
    pts = [(-lx / 2, -ly / 2), (lx / 2, -ly / 2), (lx / 2, ly / 2), (-lx / 2, ly / 2)]
    f = bm.faces.new([bm.verts.new(m @ Vector((x, y, dz))) for x, y in pts])
    for lp, q in zip(f.loops, pts): lp[uv].uv = q
    return objeto(nombre, bm, mat)

def bisel(o, ancho, seg=3, ang=30):
    b = o.modifiers.new("Canto", "BEVEL"); b.width = ancho * CM; b.segments = seg; b.limit_method = "ANGLE"; b.angle_limit = math.radians(ang)
    b.harden_normals = True
    for f in o.data.polygons: f.use_smooth = True
    return o

def marco_rect(m, lx, ly, borde, z0, z1, mat, nombre):
    """Marco rectangular hueco (bisel alrededor del ojo)."""
    bm = bmesh.new()
    def anillo(x, y, z): return [bm.verts.new(m @ Vector((a * x / 2, b * y / 2, z))) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
    A, B = anillo(lx, ly, z1), anillo(lx - 2 * borde, ly - 2 * borde, z1 - 0.10)
    C, D = anillo(lx - 2 * borde, ly - 2 * borde, z0), anillo(lx, ly, z0)
    for a, b in ((A, B), (B, C), (C, D), (D, A)):
        for i in range(4): bm.faces.new((a[i], a[(i + 1) % 4], b[(i + 1) % 4], b[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    return bisel(objeto(nombre, bm, mat), 0.03, 2)

for i, m in enumerate(marcos_ojos):
    q = "der" if i == 0 else "izq"
    marco_rect(m, OJO_L + 0.48, OJO_H + 0.48, 0.24, -1.05, 0.10, M_PIEZA, f"Marco ojo {q}")
    tablero(m, OJO_L + 0.3, OJO_H + 0.3, -0.75, M_OJOS, f"OJO {q}")
for i, m in enumerate(marcos_cejas):
    tablero(m, CEJA_L + 0.1, CEJA_H + 0.1, -0.20, M_FILO, f"Ceja {i}")
for i, m in enumerate(marcos_rejas):
    tablero(m, 1.6, 0.32, -0.36, M_FILO, f"Rejilla {i}")


# ====================================================================
# PIEZAS ENCIMA: cresta, discos de los lados, tornillos, cuello
# ====================================================================
def cilindro(m, r, h, mat, nombre, lados=48, z=0.0, r2=None, canto=0.04):
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=lados, radius1=r, radius2=r if r2 is None else r2, depth=h)
    bmesh.ops.transform(bm, matrix=m @ Matrix.Translation((0, 0, z + h / 2)), verts=bm.verts)
    return bisel(objeto(nombre, bm, mat), canto, 2, 35)

def aro(m, r1, r2, h, mat, nombre, z=0.0, lados=64):
    bm = bmesh.new(); R = []
    for r, zz in ((r1, z), (r1, z + h), (r2, z + h), (r2, z)):
        R.append([bm.verts.new(m @ Vector((r * math.cos(t), r * math.sin(t), zz))) for t in (2 * math.pi * i / lados for i in range(lados))])
    for a in range(4):
        for i in range(lados): bm.faces.new((R[a][i], R[a][(i + 1) % lados], R[(a + 1) % 4][(i + 1) % lados], R[(a + 1) % 4][i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    return bisel(objeto(nombre, bm, mat), 0.035, 2, 35)

def prisma(perfiles, mat, nombre, eje="x", canto=0.05):
    """Une varios perfiles (listas de puntos) en una pieza cerrada."""
    bm = bmesh.new(); F = [[bm.verts.new(q) for q in pf] for pf in perfiles]; k = len(F[0])
    for a, b in zip(F, F[1:]):
        for i in range(k): bm.faces.new((a[i], a[(i + 1) % k], b[(i + 1) % k], b[i]))
    bm.faces.new(F[0]); bm.faces.new(F[-1][::-1])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.normal_update()
    uv = (bm.loops.layers.uv.get("UVMap") or bm.loops.layers.uv.new("UVMap")); d = DIR[eje]; az = random.uniform(-40, 40)
    for f in bm.faces:
        u = (d - f.normal * d.dot(f.normal))
        u = u.normalized() if u.length > 0.2 else f.normal.orthogonal(); w = f.normal.cross(u)
        for lp in f.loops: lp[uv].uv = (lp.vert.co.dot(u) + az, lp.vert.co.dot(w) + az)
    return bisel(objeto(nombre, bm, mat), canto, 3, 20)

def sobreplaca(pts, alto, nombre, eje="x", lado=False, orilla=0.10):
    """Placa delgada encima. pts = (x, z) de frente, o (y, z) si lado=True. Se hace en los dos lados."""
    for s in (1, -1):
        q = [apoyo((s * 30, a, z), (-s, 0, 0)) if lado else apoyo((s * a, -30, z), (0, 1, 0)) for a, z in pts]
        cen = sum((l for l, _ in q), Vector()) / len(q)
        abajo = [l - n * 0.06 for l, n in q]; medio = [l + n * (alto - orilla * 0.6) for l, n in q]
        arriba = [l + n * alto + (cen - l).normalized() * orilla for l, n in q]
        prisma([abajo, medio, arriba], M_ARMADURA, f"{nombre} {'der' if s > 0 else 'izq'}", eje, 0.03)

# Visera: ceño fruncido que sale sobre los ojos y les hace sombra
for s in (1, -1):
    def corte(x, z, y, sale, a=1.0):
        return [Vector((s * x, y + 0.25, z - 0.42 * a)), Vector((s * x, y - sale, z - 0.34 * a)),
                Vector((s * x, y - sale * 0.86, z + 0.10 * a)), Vector((s * x, y + 0.20, z + 0.86 * a))]
    prisma([corte(0.10, 11.28, -8.93, 0.62, 0.8), corte(1.2, 11.72, -8.84, 0.72), corte(4.9, 13.12, -8.50, 0.60), corte(5.72, 13.42, -8.22, 0.42, 0.75)],
           M_ARMADURA, f"Visera {'der' if s > 0 else 'izq'}", "x", 0.06)

sobreplaca([(1.15, 6.35), (3.45, 7.45), (5.65, 9.35), (5.45, 9.95), (3.5, 8.55), (1.55, 7.45)], 0.24, "Navaja bajo ojo", "x")

# Mandíbula: tres láminas en V encimadas (sin nariz y sin boca)
def frente_y(x, z): return apoyo((x, -30, z), (0, 1, 0))[0].y
for k, (zt, zb, w) in enumerate(((5.25, 3.70, 2.95), (3.95, 2.25, 2.62), (2.50, 0.45, 2.02))):
    pf = []
    for x in (-w, -w * 0.5, 0, w * 0.5, w):
        t, b = zt + 0.43 * abs(x), zb + 0.43 * abs(x) * (0.93 if k < 2 else 0.45)
        yt, yb = frente_y(x, t), frente_y(x, b); sale = 0.66 - 0.16 * abs(x) / w
        pf.append([Vector((x, yb + 0.10, b)), Vector((x, yb - sale, b + 0.06)), Vector((x, yt - 0.06, t)), Vector((x, yt + 0.10, t))])
    prisma(pf, M_ARMADURA, f"Lamina mandibula {k + 1}", "x", 0.045)

# Quijadas: dos cuñas a los lados que hacen angulosa la mandíbula
for s in (1, -1):
    est = [(10.9, (6.45, -5.9), (6.72, -5.5), (6.86, -4.5), (6.6, -4.5)),
           (8.7, (6.45, -6.6), (6.95, -6.0), (7.10, -4.2), (6.6, -4.2)),
           (6.9, (6.05, -7.4), (7.05, -6.5), (7.45, -3.2), (6.6, -3.2)),
           (3.9, (5.60, -7.8), (6.95, -6.8), (7.50, -2.4), (6.3, -2.4)),
           (1.0, (4.75, -7.7), (5.65, -7.2), (6.35, -3.3), (5.2, -3.3)),
           (0.2, (4.60, -7.3), (4.95, -7.1), (5.45, -4.6), (5.0, -4.6))]
    prisma([[Vector((s * x, y, z)) for x, y in q] for z, *q in est], M_ARMADURA, f"Quijada {'der' if s > 0 else 'izq'}", "z", 0.07)

# Cresta: lomo al centro, de la frente a la nuca
perfil = [(-7.0, 16.75, 0.55), (-3.2, 19.6, 1.55), (4.0, 19.3, 1.45), (7.2, 14.9, 0.8)]
bm = bmesh.new(); filas = []
for y, z, w in perfil:
    l = Vector((0, y, z)); nn = Vector((0, y * 0.55, z - 10)).normalized()
    filas.append([bm.verts.new(l + Vector((sx * w, 0, 0)) + nn * alto) for sx, alto in ((-1, -0.15), (-0.8, 0.22), (0.8, 0.22), (1, -0.15))])
for a, b in zip(filas, filas[1:]):
    for i in range(3): bm.faces.new((a[i], a[i + 1], b[i + 1], b[i]))
bm.faces.new(filas[0]); bm.faces.new(filas[-1][::-1])
bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.normal_update(); uv_cepillado(bm, "y")
bisel(objeto("Cresta", bm, M_ARMADURA), 0.07, 3, 12)

for s in (1, -1):
    l, n = apoyo((s * 30, 0.15, 9.5), (-s, 0, 0)); m = marco(l, n, Vector((0, 0, 1)))
    q = "der" if s > 0 else "izq"
    aro(m, 2.55, 2.05, 0.30, M_PIEZA, f"Disco aro {q}", -0.05)
    aro(m, 2.06, 1.84, 0.12, M_FILO, f"Disco luz {q}", -0.02)
    cilindro(m, 1.85, 0.34, M_PIEZA, f"Disco {q}", 64, -0.05)
    aro(m, 1.35, 1.22, 0.05, M_OSCURO, f"Disco ranura {q}", 0.27)
    cilindro(m, 0.75, 0.16, M_PIEZA, f"Disco tapa {q}", 6, 0.28)
    for k in range(8):
        t = 2 * math.pi * (k + 0.5) / 8
        cilindro(m @ Matrix.Translation((1.55 * math.cos(t), 1.55 * math.sin(t), 0)), 0.09, 0.07, M_OSCURO, f"Disco perno {q} {k}", 6, 0.28, canto=0.012)

# Tornillos hexagonales (origen del rayo, dirección)
TORNILLOS = []
for s in (1, -1):
    TORNILLOS += [((s * x, -30, z), (0, 1, 0)) for x, z in ((5.45, 11.9), (4.75, 4.15), (3.75, 6.35), (3.35, 1.15))]
    TORNILLOS += [((s * 30, y, z), (-s, 0, 0)) for y, z in ((-7.4, 12.4), (-5.0, 12.4), (-3.3, 12.2), (3.6, 12.0), (3.6, 7.6), (-2.4, 5.0))]
for i, (o, d) in enumerate(TORNILLOS):
    l, n = apoyo(o, d); m = marco(l, n, Vector((0.3, 0.2, 1)), i * 23)
    cilindro(m, 0.17, 0.09, M_PIEZA, f"Tornillo {i}", 24, -0.02, 0.15, 0.02)
    cilindro(m, 0.085, 0.012, M_OSCURO, f"Tornillo hueco {i}", 6, 0.066, canto=0.002)

# Cuello (no cuenta en la medida): anillos y dos pistones
base = Matrix.Translation((0, 1.2, 0))
cilindro(base, 3.9, 20, M_OSCURO, "Cuello", 48, -8)
for i in range(16): aro(base, 4.4, 3.7, 0.62, M_PIEZA, f"Cuello anillo {i}", -7.4 + i * 1.05)
for s in (1, -1):
    mp = Matrix.Translation((s * 4.5, -3.0, -8)) @ Matrix.Rotation(math.radians(s * 4), 4, "Y")
    cilindro(mp, 0.42, 8.0, M_PIEZA, f"Piston {s}", 32); cilindro(mp, 0.62, 5.2, M_PIEZA, f"Piston camisa {s}", 32)


# ====================================================================
# MEDIDA EXACTA: 20 x 15 x 18 cm (todo menos el cuello)
# ====================================================================
bpy.context.view_layer.update()
dg = bpy.context.evaluated_depsgraph_get()
def caja_total():
    lo, hi = Vector((9,) * 3), Vector((-9,) * 3)
    for o in col.objects:
        if o.type != "MESH" or o.name.startswith(("Cuello", "Piston", "cortes")): continue
        me = o.evaluated_get(dg).to_mesh()
        for v in me.vertices:
            for i in range(3): lo[i] = min(lo[i], v.co[i]); hi[i] = max(hi[i], v.co[i])
    return lo, hi
lo, hi = caja_total(); t = (hi - lo) / CM
esc = Vector((ANCHO / t.x, PROFUNDO / t.y, ALTO / t.z)); mid = (lo + hi) / 2
cabeza = bpy.data.objects.new("CABEZA ULTRON", None); col.objects.link(cabeza)
cabeza.empty_display_size = 0.05
for o in list(col.objects):
    if o is not cabeza: o.parent = cabeza
cabeza.scale = esc
cabeza.location = (-mid.x * esc.x, -mid.y * esc.y, -lo.z * esc.z)      # apoyada en z = 0, centrada
bpy.context.view_layer.update()
MEDIDA = tuple(round(a * b, 2) for a, b in zip(t, esc))
print("Medida antes del ajuste (cm):", [round(x, 2) for x in t], "| final:", MEDIDA)
ojo_mundo = cabeza.matrix_world @ (marcos_ojos[0].translation * CM)


# ====================================================================
# HUMO ROJO Y CHISPAS
# ====================================================================
if HUMO > 0:
    m, nt, out = material("Humo rojo"); L = nt.links
    v = nt.nodes.new("ShaderNodeVolumePrincipled"); L.new(v.outputs[0], out.inputs["Volume"])
    tc = nt.nodes.new("ShaderNodeTexCoord"); pos = tc.outputs["Object"]
    warp = nt.nodes.new("ShaderNodeTexNoise"); warp.inputs["Scale"].default_value = 3.2; warp.inputs["Detail"].default_value = 3; L.new(pos, warp.inputs["Vector"])
    ad = nt.nodes.new("ShaderNodeVectorMath"); ad.operation = "MULTIPLY_ADD"
    L.new(warp.outputs["Color"], ad.inputs[0]); ad.inputs[1].default_value = (0.32,) * 3; L.new(pos, ad.inputs[2])
    n1 = ruido(nt, ad.outputs[0], 5.0, 7, 0.62)
    n2 = ruido(nt, ad.outputs[0], 17.0, 6, 0.65, 0.8)               # hilos finos dentro del humo
    dens = rango(nt, mate(nt, "ADD", n1, mate(nt, "MULTIPLY", mate(nt, "SUBTRACT", n2, 0.5), 0.55)), 0.53, 0.86, 0.0, 1.0)
    # Se desvanece hacia las orillas: el fondo queda negro puro
    ln = nt.nodes.new("ShaderNodeVectorMath"); ln.operation = "LENGTH"
    mp = nt.nodes.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (1.75, 1.0, 2.9); mp.inputs["Location"].default_value = (0, 0, 0.12)
    L.new(pos, mp.inputs[0]); L.new(mp.outputs[0], ln.inputs[0])
    dens = mate(nt, "MULTIPLY", dens, rango(nt, ln.outputs["Value"], 0.10, 0.85, 1.0, 0.0))
    L.new(mate(nt, "MULTIPLY", dens, 9.0 * HUMO), v.inputs["Density"])
    v.inputs["Color"].default_value = (0.25, 0.0, 0.0, 1); v.inputs["Emission Color"].default_value = lineal(ROJO)
    L.new(mate(nt, "MULTIPLY", mate(nt, "POWER", dens, 1.7), 1.25 * HUMO), v.inputs["Emission Strength"])
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1); bmesh.ops.scale(bm, vec=(1.6, 0.5, 0.9), verts=bm.verts)
    h = objeto("HUMO", bm, m, escala=False); h.location = (0, 0.48, 0.10)

if CHISPAS:
    m_ch, _, _ = emisivo("Chispas", ROJO, 14); bm = bmesh.new()
    for _ in range(CHISPAS):
        y = random.uniform(-0.12, 0.55); amp = (0.69 + y) * 0.42
        x, z = random.uniform(-amp, amp), 0.10 + random.uniform(-0.6, 0.6) * amp
        if y < 0.12 and abs(x) < 0.11: continue
        r = random.choice((0.00025, 0.0004, 0.0007)); g = Matrix.Rotation(random.uniform(-0.6, 0.6), 4, "Y")
        bmesh.ops.create_icosphere(bm, subdivisions=1, radius=r, matrix=Matrix.Translation((x, y, z)) @ g @ Matrix.Diagonal((1, 1, random.uniform(1, 5), 1)))
    objeto("Chispas", bm, m_ch, escala=False)


# ====================================================================
# LUCES, CÁMARA, RENDER
# ====================================================================
def luz(nombre, w, color, pos, tam, mira=(0, 0, 0.10)):
    d = bpy.data.lights.new(nombre, "AREA"); d.energy = w; d.color = lineal(color)[:3]; d.shape = "RECTANGLE"; d.size, d.size_y = tam
    o = bpy.data.objects.new(nombre, d); escena.collection.objects.link(o); o.location = pos
    o.rotation_euler = (Vector(mira) - Vector(pos)).to_track_quat("-Z", "Y").to_euler(); o.visible_camera = False
    return o
luz("Principal blanca (arriba)", LUZ_BLANCA_W, "#FFFFFF", (-1.5, -0.75, 3.1), (1.8, 1.8))
luz("Roja (abajo)", LUZ_ROJA_W, ROJO, (0.35, -0.85, -1.25), (1.1, 0.7))
luz("Relleno tenue", LUZ_RELLENO_W, "#FFFFFF", (2.2, 0.6, 0.7), (0.6, 1.4))

mundo = bpy.data.worlds.new("Negro puro"); escena.world = mundo
if not mundo.node_tree: mundo.use_nodes = True
for n in mundo.node_tree.nodes:
    if n.type == "BACKGROUND": n.inputs[0].default_value = (0, 0, 0, 1); n.inputs[1].default_value = 0

cam = bpy.data.cameras.new("Camara"); co = bpy.data.objects.new("Camara", cam); escena.collection.objects.link(co)
cam.lens = LENTE_MM; cam.sensor_width = 36
co.location = (0, -PROFUNDO / 2 * CM - CAMARA_CM * CM, ALTO / 2 * CM); co.rotation_euler = (math.pi / 2, 0, 0)
cam.dof.use_dof = True; cam.dof.aperture_fstop = 8; cam.dof.focus_distance = ojo_mundo.y - co.location.y
cam.clip_start = 0.01
escena.camera = co

r = escena.render; r.engine = "CYCLES"; r.resolution_x, r.resolution_y, r.resolution_percentage = RES_X, RES_Y, ESCALA
r.fps = FPS; escena.frame_start = 1; escena.frame_end = int(PARPADEO_S * FPS); r.image_settings.file_format = "PNG"
c = escena.cycles; c.samples = MUESTRAS; c.use_adaptive_sampling = True; c.adaptive_threshold = 0.01
c.use_denoising = True; c.denoiser = "OPENIMAGEDENOISE"; c.max_bounces = 8; c.volume_bounces = 0
c.sample_clamp_indirect = 6
escena.view_settings.view_transform = "Standard"      # así #FF0000 sale #FF0000 (AgX lo vuelve rosa)

# Resplandor alrededor de lo rojo
g = bpy.data.node_groups.new("Resplandor", "CompositorNodeTree")
g.interface.new_socket("Image", in_out="OUTPUT", socket_type="NodeSocketColor")
rl = g.nodes.new("CompositorNodeRLayers"); gl = g.nodes.new("CompositorNodeGlare"); go = g.nodes.new("NodeGroupOutput")
gl.inputs["Type"].default_value = "Bloom"; gl.inputs["Quality"].default_value = "High"
gl.inputs["Threshold"].default_value = 1.2; gl.inputs["Strength"].default_value = 0.35; gl.inputs["Size"].default_value = 0.45
g.links.new(rl.outputs["Image"], gl.inputs["Image"]); g.links.new(gl.outputs["Image"], go.inputs[0])
escena.compositing_node_group = g; r.use_compositing = True; r.compositor_device = "CPU"

escena.frame_set(1)
if GIRO: cabeza.matrix_world = Matrix.Rotation(math.radians(GIRO), 4, "Z") @ cabeza.matrix_world
if "--blend" in args:
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(SALIDA, "cabeza_ultron.blend"), compress=True)

def render(nombre, cuadro=1):
    escena.frame_set(cuadro); r.filepath = os.path.join(SALIDA, nombre); bpy.ops.render.render(write_still=True); print("Listo:", r.filepath)

ciclo = int(PARPADEO_S * FPS)
if "--render" in args: render(opcion("--nombre", "cabeza_ultron.png"))
if "--fotogramas" in args:
    for i, f in enumerate((1, ciclo - 4, ciclo - 6)): render(f"revision_{i + 1}.png", f)

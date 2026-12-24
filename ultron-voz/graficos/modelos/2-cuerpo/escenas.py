# -*- coding: utf-8 -*-
"""
ULTRON - FOTOS DEL MODO ENTRENADOR (Blender 5.x, Cycles)
  python escenas.py cargando|peso-muerto|press-banca|pulso|avatar|fondo|piso|candado|jarvis   salida.png
         --ancho 800 --alto 1000 --muestras 96 --w 0.0 (solo pulso: -1 gana JARVIS … +1 gana ULTRON)  --blend archivo.blend
"""
import sys, os, math, random
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy, bmesh
bpy.ops.wm.read_factory_settings(use_empty=True)
import cuerpo as c
if "--res" in sys.argv: c.RES = float(sys.argv[sys.argv.index("--res") + 1])
from cuerpo import CM, T, Rx, Ry, Rz, ROJO, AZUL, ORO, N, lineal, mat_simple, mat_luz, torno, bloque, junta
from mathutils import Vector, Matrix

A = sys.argv[1:]
def op(n, d, t=float): return t(A[A.index("--" + n) + 1]) if "--" + n in A else d
QUE, SALE = A[0], A[1]; MUESTRAS = int(op("muestras", 64)); random.seed(7)
E = bpy.context.scene; COL = E.collection

def pon(me, mat=None, m=Matrix(), nombre=None):
    if mat and not me.materials: me.materials.append(mat)
    o = bpy.data.objects.new(nombre or me.name, me); COL.objects.link(o); o.matrix_world = m; return o

# ==================================================================== MATERIALES DEL GYM
def mat_piso(nombre="Piso metal", placa=1.2, mojado=.16):
    """Placas de metal oscuro con rayones, juntas y charcos de brillo"""
    k = N(nombre); p = k.n("ShaderNodeNewGeometry").outputs["Position"]; man = k.ruido(p, 1.7, 7, .62, .4); fino = k.ruido(k.escala(p, (3, 60, 1)), 1, 4)
    br = k.n("ShaderNodeTexBrick"); k.une(p, br.inputs[0]); br.offset = 0
    for n, v in (("Scale", 1.0), ("Mortar Size", .006), ("Mortar Smooth", .3), ("Brick Width", placa), ("Row Height", placa)): br.inputs[n].default_value = v
    br.inputs["Color1"].default_value = (.045, .045, .05, 1); br.inputs["Color2"].default_value = (.028, .028, .032, 1); br.inputs["Mortar"].default_value = (.002, .002, .002, 1)
    b = k.n("ShaderNodeBump"); b.inputs["Strength"].default_value = .22; b.inputs["Distance"].default_value = .004
    k.une(k.mat("ADD", k.mat("MULTIPLY", br.outputs["Fac"], -1.0), k.mat("ADD", k.mat("MULTIPLY", man, .5), k.mat("MULTIPLY", fino, .12))), b.inputs["Height"])
    r = k.rango(man, .32, .68, mojado, .5); k.une(c._principled(k, br.outputs["Color"], r, .8, b.outputs[0]).outputs[0], k.out.inputs[0]); return k.m

def mat_muro():
    k = N("Muro"); p = k.n("ShaderNodeNewGeometry").outputs["Position"]; man = k.ruido(p, 2.2, 8, .65)
    b = k.n("ShaderNodeBump"); b.inputs["Strength"].default_value = .35; b.inputs["Distance"].default_value = .01; k.une(man, b.inputs["Height"])
    k.une(c._principled(k, k.mezcla(man, (.010, .010, .011, 1), (.045, .042, .044, 1)), .62, .2, b.outputs[0]).outputs[0], k.out.inputs[0]); return k.m

def mat_humo(color, fuerza, esc=1.6, semilla=0.0, corte=.42):
    """Plano con humo: ruido que se desvanece a las orillas"""
    k = N("Humo"); tc = k.n("ShaderNodeTexCoord"); mp = k.n("ShaderNodeMapping"); k.une(tc.outputs["Object"], mp.inputs[0]); mp.inputs["Location"].default_value = (semilla, semilla * 1.7, 0)
    n = k.ruido(mp.outputs[0], esc, 7, .58, .9); d = k.rango(n, corte, .80, 0, 1)
    gr = k.n("ShaderNodeTexGradient", gradient_type="QUADRATIC_SPHERE"); k.une(k.escala(tc.outputs["Object"], (1, 1, 1)), gr.inputs[0]); d = k.mat("MULTIPLY", d, k.rango(gr.outputs["Fac"], 0, .35, 0, 1))
    e = k.n("ShaderNodeEmission"); e.inputs[0].default_value = lineal(color); k.une(k.mat("MULTIPLY", d, fuerza), e.inputs[1]); t = k.n("ShaderNodeBsdfTransparent"); s = k.n("ShaderNodeAddShader")
    k.une(e.outputs[0], s.inputs[0]); k.une(t.outputs[0], s.inputs[1]); k.une(s.outputs[0], k.out.inputs[0]); return k.m

ACERO = mat_simple("Acero cromado", "#B8B8BC", .22, 1.0, .05, 200); HIERRO = mat_simple("Hierro fundido", "#26262A", .46, .85, .5, 55); NEGRO = mat_simple("Pintura negra", "#101012", .30, .5, .1, 80, .5)
CUERO = mat_simple("Cuero", "#0C0C0D", .42, 0, .5, 140); LROJA = mat_luz("Neon rojo", ROJO, 16); LBLANCA = mat_luz("Tubo blanco", "#FFE9E0", 9); ROJOMATE = mat_simple("Rojo pintado", "#B00008", .35, .3, .05, 60, .6)

# ==================================================================== PESAS
def disco_pesa(r=22.5, g=5.5, nombre="disco"):
    """Disco olímpico de hierro: rin, rebaje, cubo y letras de adorno. Eje X, centrado."""
    h = g / 2; p = [(2.6, h * .95), (5.2, h * .95), (5.8, h * .55), (r * .72, h * .45), (r * .78, h * .92), (r * .96, h), (r, h * .7)]
    me = torno(p + [(a, -b) for a, b in reversed(p)], nombre, 96, "X"); return me
def aro_pesa(r=22.5, g=5.5):
    h = g / 2; return torno([(r * .80, h * .93), (r * .80, h * 1.03), (r * .835, h * 1.03), (r * .835, h * .93)], "aro", 96, "X"), torno([(r * .80, -h * .93), (r * .80, -h * 1.03), (r * .835, -h * 1.03), (r * .835, -h * .93)], "aro2", 96, "X")

def barra(m, discos=(22.5, 22.5, 17), largo=205, luz=True, medio=64):
    """Barra olímpica cargada; m = centro, acostada en X"""
    gm = N("Moleteado"); tc = gm.n("ShaderNodeTexCoord").outputs["Object"]; w = gm.n("ShaderNodeTexChecker"); gm.une(gm.escala(tc, (260, 260, 260)), w.inputs[0]); b = gm.n("ShaderNodeBump"); b.inputs["Strength"].default_value = .35; b.inputs["Distance"].default_value = .0006; gm.une(w.outputs["Fac"], b.inputs["Height"])
    gm.une(c._principled(gm, lineal("#8C8C92"), .3, 1.0, b.outputs[0]).outputs[0], gm.out.inputs[0])
    pon(torno([(1.45, -medio), (1.45, medio)], "barra", 32, "X"), gm.m, m)
    a, l2 = aro_pesa()
    for s in (1, -1):
        pon(torno([(0, medio), (4.0, medio), (4.0, medio + 2.2), (2.5, medio + 2.4), (2.5, largo / 2), (2.1, largo / 2 + .4), (0, largo / 2 + .4)], "manga", 40, "X"), ACERO, m @ Matrix.Scale(s, 4))
        x = medio + 2.6
        for i, r in enumerate(discos):
            g = 5.6 if r > 20 else 4.2; md = m @ T(s * (x + g / 2), 0, 0) @ Rx(random.uniform(0, 90)); pon(disco_pesa(r, g), HIERRO, md)
            if luz:
                for q in aro_pesa(r, g): pon(q, LROJA if i in (0, len(discos) - 1) else ROJOMATE, md)
            x += g + .25
        pon(torno([(2.5, 0), (4.4, 0), (4.4, 3.4), (2.5, 3.4)], "seguro", 40, "X"), ACERO, m @ T(s * x, 0, 0) @ Matrix.Scale(s, 4))

def mancuerna(m, r=6.5, l=13):
    p = [(0, l / 2 + 7), (r * .7, l / 2 + 7), (r, l / 2 + 5.6), (r, l / 2 + 1), (r * .8, l / 2), (1.7, l / 2)]
    pon(torno(p + [(a, -b) for a, b in reversed(p)], "mancuerna", 8, "X"), HIERRO, m); pon(torno([(r * .55, l / 2 + 7.05), (r * .62, l / 2 + 7.05), (r * .62, l / 2 + 7.2), (r * .55, l / 2 + 7.2)], "am", 32, "X"), LROJA, m)

# ==================================================================== GYM
def viga(x0, y0, z0, x1, y1, z1, g=7, mat=None):
    a, b = Vector((x0, y0, z0)) * CM, Vector((x1, y1, z1)) * CM; m = (b - a).to_track_quat("Z", "Y").to_matrix().to_4x4(); m.translation = (a + b) / 2
    return pon(bloque(g, g, (b - a).length / CM, "viga", .5, 2), mat or NEGRO, m)

def jaula(x, y, rz=0, cargada=True):
    """Rack de sentadillas"""
    b = T(x, y, 0) @ Rz(rz); antes = set(COL.objects)
    for sx in (-55, 55):
        for sy in (-45, 45):
            viga(sx, sy, 0, sx, sy, 235, 8)
            for z in range(20, 230, 10): pon(torno([(0, .1), (1.2, .1)], "hoyo", 12), mat_h, T(sx, sy - 4.05, z) @ Rx(90))
        viga(sx, -45, 231, sx, 45, 231, 8); viga(sx, -70, 4, sx, 50, 4, 8); viga(sx, -44, 70, sx, 44, 70, 5, ROJOMATE)
    viga(-55, 45, 231, 55, 45, 231, 8); viga(-55, -45, 231, 55, -45, 231, 3.4, ACERO); viga(-55, 45, 20, 55, 45, 20, 8)
    if cargada: barra(T(0, -52, 128), (22.5, 22.5))
    for o in set(COL.objects) - antes: o.matrix_world = b @ o.matrix_world

def estante(x, y, rz=0, n=8):
    b = T(x, y, 0) @ Rz(rz); antes = set(COL.objects)
    for z in (35, 75, 112):
        pon(bloque(n * 19, 34, 4, "repisa", .6, 2), NEGRO, T(0, 0, z) @ Rx(12)); pon(bloque(n * 19, .8, .8, "led", .2, 1), LROJA, T(0, -17, z - 3.4))
        for i in range(n): mancuerna(T((i - (n - 1) / 2) * 18.6, -1, z + 7) @ Rz(90) @ Rx(random.uniform(0, 45)), 5.2 + (i % 4) * .7, 11)
    for s in (-1, 1): viga(s * n * 9.7, 6, 0, s * n * 9.7, 12, 124, 7)
    for o in set(COL.objects) - antes: o.matrix_world = b @ o.matrix_world

def arbol(x, y):
    """Discos parados en el piso"""
    for i in range(5):
        m = T(x + i * 6.6, y + i * 1.5, 22.5) @ Ry(-8) @ Rz(14); pon(disco_pesa(22.5, 5.6), HIERRO, m)
        for q in aro_pesa(): pon(q, LROJA if i == 0 else ROJOMATE, m)

mat_h = mat_simple("Hoyo", "#000000", 1, 0)
def gym(humo=1.0, muro=True, muebles=True, piso=True):
    if piso:
        bm = bmesh.new(); bmesh.ops.create_grid(bm, size=9); me = bpy.data.meshes.new("piso"); bm.to_mesh(me); bm.free(); pon(me, mat_piso())
    if muro:
        MU = mat_muro()
        for i in range(-5, 6):
            pon(bloque(116, 8, 380, "panel", 1.5, 2), MU, T(i * 118, 520, 190)); viga(i * 118 - 59, 512, 0, i * 118 - 59, 512, 390, 14)
        for z, g in ((28, 1.6), (262, 2.2)): pon(bloque(1300, 2, g, "neon", .3, 1), LROJA, T(0, 508, z))
        for i in (-2, 0, 2):      # galones de luz en la pared
            for s in (-1, 1): pon(bloque(3, 2, 74, "galon", .3, 1), LROJA, T(i * 118 + s * 24, 507, 165) @ Ry(s * 38))
        for i in range(-3, 4):    # vigas del techo y lámparas
            viga(i * 170, -300, 345, i * 170, 520, 345, 16); pon(bloque(10, 130, 3, "tubo", .5, 1), LBLANCA, T(i * 170 + 85, 210, 322)); pon(bloque(22, 142, 5, "campana", .6, 1), NEGRO, T(i * 170 + 85, 210, 327))
        for s in (-1, 1): pon(bloque(8, 1000, 380, "lado", 1, 1), MU, T(s * 480, 40, 190)); pon(bloque(2, 900, 1.8, "neon", .3, 1), LROJA, T(s * 474, 20, 262))
    if muebles: jaula(-175, 330, 8); jaula(150, 372, -6); estante(-15, 455); estante(330, 300, -70, 6); estante(-370, 250, 72, 6); arbol(-120, 190); arbol(150, 215)
    if humo:
        for i, (x, y, z, e, f) in enumerate(((-90, 260, 70, 2.6, .10), (140, 200, 60, 2.4, .10), (20, 120, 30, 2.2, .085), (-120, 90, 150, 2.0, .05), (120, 60, 190, 2.0, .04))):
            bm = bmesh.new(); bmesh.ops.create_grid(bm, size=1); me = bpy.data.meshes.new("humo"); bm.to_mesh(me); bm.free()
            o = pon(me, mat_humo("#FF2A1E" if i % 2 else "#C8B4B4", f * humo * (1.0 if i % 2 else .55), 1.5, i * 3.1), T(x, y, z) @ Rx(90) @ Matrix.Diagonal((e, e * .62, 1, 1))); o.visible_shadow = o.visible_glossy = o.visible_diffuse = False

def chispas(cx, cy, cz, n, color, rad=45, dire=(0, 0, 1), abre=1.0, largo=(1, 9), f=26, nombre="chispas"):
    """Rayitas de metal encendido que salen de un punto (cm)"""
    bm = bmesh.new(); d0 = Vector(dire)
    for _ in range(n):
        d = (d0 + Vector((random.gauss(0, 1), random.gauss(0, 1), random.gauss(0, .8))) * abre).normalized(); q = random.random()**1.6 * rad; p = Vector((cx, cy, cz)) + d * q - Vector((0, 0, (q / rad)**2 * rad * .35))
        l = random.uniform(*largo) * (1 - .5 * q / rad); m = d.to_track_quat("Z", "Y").to_matrix().to_4x4(); m.translation = p
        bmesh.ops.create_icosphere(bm, subdivisions=1, radius=1, matrix=m @ Matrix.Diagonal((.09, .09, l * .5, 1)))
    bmesh.ops.scale(bm, vec=(CM,) * 3, verts=bm.verts); me = bpy.data.meshes.new(nombre); bm.to_mesh(me); bm.free(); return pon(me, mat_luz(nombre, color, f))

def luz(w, color, pos, tam, mira=(0, 0, 110), blob=False):
    d = bpy.data.lights.new("luz", "AREA"); d.energy = w; d.color = lineal(color)[:3]; d.shape = "RECTANGLE"; d.size, d.size_y = tam[0] * CM, tam[1] * CM
    o = bpy.data.objects.new("luz", d); COL.objects.link(o); o.location = Vector(pos) * CM; o.rotation_euler = ((Vector(mira) - Vector(pos))).to_track_quat("-Z", "Y").to_euler(); o.visible_camera = False; return o

def camara(pos, mira, lente, foco=None, f=2.0, giro=0):
    d = bpy.data.cameras.new("cam"); o = bpy.data.objects.new("cam", d); COL.objects.link(o); E.camera = o; d.lens = lente; d.sensor_width = 36; d.sensor_fit = "HORIZONTAL"; d.clip_start = .02
    o.location = Vector(pos) * CM; o.rotation_euler = (Vector(mira) - Vector(pos)).to_track_quat("-Z", "Y").to_euler(); o.rotation_euler.rotate_axis("Z", math.radians(giro))
    if foco: d.dof.use_dof = True; d.dof.focus_distance = (Vector(foco) - Vector(pos)).length * CM; d.dof.aperture_fstop = f
    return o

def mundo(v=.006):
    w = bpy.data.worlds.new("w"); E.world = w; w.node_tree or setattr(w, "use_nodes", True)
    for n in w.node_tree.nodes:
        if n.type == "BACKGROUND": n.inputs[0].default_value = (v, v * .8, v * .85, 1)

def solo_en(o, *cols):
    """La luz solo pega en estas colecciones (así el piso no se quema de rojo)"""
    g = bpy.data.collections.new("recibe"); [g.children.link(k) for k in cols]; o.light_linking.receiver_collection = g; return o

def rebotes(r, x=0, y=0, z=110):
    """Luces de estudio que dibujan el metal: suave blanca arriba, orillas rojas y roja desde abajo. Todas solo sobre el personaje."""
    m = (x, y, z); k = r.col
    for w, c_, p, t in ((330, "#FFF3EC", (-130, -220, 300), (120, 120)), (120, "#FFFFFF", (190, -260, 190), (30, 200)), (260, "#FF1408", (210, 120, 190), (30, 220)), (260, "#FF1408", (-210, 130, 180), (30, 220)), (60, "#FF1408", (30, -190, -10), (180, 40)), (90, "#FFFFFF", (0, 170, 330), (160, 40))):
        solo_en(luz(w, c_, (p[0] + x, p[1] + y, p[2]), t, m), k)
    luz(240, "#FFF1EA", (-60 + x, -120 + y, 340), (110, 110), (x, y, 0))

# ==================================================================== RENDER
def foto(expo=0.0, brillo=.35, vista="AgX", look="AgX - Medium High Contrast"):
    r = E.render; r.engine = "CYCLES"; r.resolution_x, r.resolution_y, r.resolution_percentage = int(op("ancho", 800)), int(op("alto", 1000)), 100
    y = E.cycles; y.samples = MUESTRAS; y.use_adaptive_sampling = True; y.adaptive_threshold = .02; y.use_denoising = True; y.denoiser = "OPENIMAGEDENOISE"; y.max_bounces = 6; y.transparent_max_bounces = 24; y.sample_clamp_indirect = 4; y.caustics_reflective = y.caustics_refractive = False
    E.view_settings.view_transform = vista; E.view_settings.look = look if vista == "AgX" else "None"; E.view_settings.exposure = expo
    g = bpy.data.node_groups.new("Resplandor", "CompositorNodeTree"); g.interface.new_socket("Image", in_out="OUTPUT", socket_type="NodeSocketColor")
    a, b, o = g.nodes.new("CompositorNodeRLayers"), g.nodes.new("CompositorNodeGlare"), g.nodes.new("NodeGroupOutput")
    for k, v in (("Type", "Bloom"), ("Quality", "High"), ("Threshold", 1.4), ("Strength", brillo), ("Size", .5)): b.inputs[k].default_value = v
    g.links.new(a.outputs["Image"], b.inputs["Image"]); g.links.new(b.outputs["Image"], o.inputs[0])
    if r.film_transparent: 
        s = g.nodes.new("CompositorNodeSetAlpha"); g.links.new(b.outputs["Image"], s.inputs[0]); g.links.new(a.outputs["Alpha"], s.inputs[1]); g.links.new(s.outputs[0], o.inputs[0]); r.image_settings.color_mode = "RGBA"
    E.compositing_node_group = g; r.use_compositing = True; r.compositor_device = "CPU"; r.image_settings.file_format = "PNG"; r.filepath = SALE
    if "--blend" in A: bpy.ops.wm.save_as_mainfile(filepath=op("blend", "", str), compress=True)
    bpy.ops.render.render(write_still=True); print("LISTO", SALE)

def pies(sep, y=2, abre=14): return {l: dict(en=(s * sep, y, c.TOBILLO), giro=(0, 0, s * abre), polo=(s * .35, -1, 0)) for l, s in (("I", 1), ("D", -1))}
def agarra(x, y, z, palma, dedos, polo, **k): return {l: dict(en=(s * x, y, z), palma=(palma[0] * s, *palma[1:]), dedos=(dedos[0] * s, *dedos[1:]), polo=(polo[0] * s, *polo[1:]), **k) for l, s in (("I", 1), ("D", -1))}

def cargando():
    gym(); u = c.Robot("ULTRON"); bz = 134; by = 13
    u.posar(dict(pelvis=(0, 15, 80), giro=(16, 0, 0), cintura=(4, 0, 0), torso=(2, 0, 0), cabeza=(-14, 0, 6), manos=agarra(44, by, bz, (0, -.9, .3), (0, .35, 1), (.2, .5, -1)), pies=pies(25, 0, 22)))
    barra(T(0, by, bz), (22.5, 22.5, 17)); rebotes(u); camara((-84, -240, 108), (1, 0, 108), 43, (0, -10, 150), 1.8); chispas(-40, -10, 4, 46, "#FF3A12", 90, (0, 0, .7), .9)

def peso_muerto():
    gym(); u = c.Robot("ULTRON"); bz, by = 50, -21
    u.posar(dict(pelvis=(0, 22, 76), giro=(46, 0, 0), cintura=(6, 0, 0), torso=(2, 0, 0), cabeza=(-46, 0, 4), manos=agarra(33, by, bz, (0, .9, .25), (0, 0, -1), (.6, .8, 0)), pies=pies(18, 2, 16)))
    barra(T(0, by, bz), (22.5, 22.5, 22.5)); rebotes(u, z=90); camara((-104, -232, 74), (2, -8, 78), 41, (0, -30, 120), 1.8); chispas(30, -20, 4, 46, "#FF3A12", 90, (0, 0, .7), .9)

def press_banca():
    """Acostado: la cabeza hacia la cámara"""
    gym(); u = c.Robot("ULTRON"); alto = 47
    for lx, lz, z, y, l in ((31, 9, alto - 5, 12, 128),): pon(bloque(lx, l, lz, "colchon", 3, 5), CUERO, T(0, y, z))
    pon(bloque(20, 120, 5, "tabla", 1, 2), NEGRO, T(0, 12, alto - 12)); 
    for y in (-38, 62): viga(-26, y, 4, 26, y, 4, 8); viga(0, y, 4, 0, y, alto - 12, 9)
    viga(0, -38, 8, 0, 62, 8, 7, ROJOMATE)
    base = T(0, 60, alto + 10.5) @ Rx(90) @ Rz(180)      # boca arriba, cabeza a -Y
    inv = base.inverted(); g = Vector((0, -20, 122)) * CM
    def loc(v): return tuple((inv @ (Vector(v) * CM)) / CM)
    def dr(v): return tuple(inv.to_3x3() @ Vector(v))
    m = {l: dict(en=loc((s * 37, -22, 116)), palma=dr((0, .98, .2)), dedos=dr((0, -.2, 1)), polo=dr((s * 1, .3, -.5))) for l, s in (("I", -1), ("D", 1))}
    p = {l: dict(en=loc((s * 27, 92, c.TOBILLO)), giro=(-90, 0, 0), polo=dr((s * .4, .5, 1))) for l, s in (("I", -1), ("D", 1))}
    u.posar(dict(base=base, pelvis=(0, 0, 0), giro=(-6, 0, 0), cintura=(4, 0, 0), torso=(6, 0, 0), cabeza=(4, 0, 38), manos=m, pies=p))
    barra(T(0, -22, 116), (22.5, 22.5, 17)); rebotes(u, z=70); solo_en(luz(150, "#FFF3EC", (-190, -190, 150), (90, 60), (0, -40, 70)), u.col); camara((-214, -122, 74), (0, 6, 86), 43, (-10, -30, 76), 2.0); chispas(-40, -10, 4, 46, "#FF3A12", 90, (0, 0, .7), .9)

def avatar():
    gym(); u = c.Robot("ULTRON"); u.posar({**c.DE_PIE, "cabeza": (7, 0, -8), "torso": (0, 0, -10)}); rebotes(u, z=150); camara((22, -150, 162), (0, 0, 159), 82, (0, -10, 168), 1.8); chispas(-30, 20, 130, 60, "#FF3A12", 70, (0, 0, .7), .9)

def prueba():
    u = c.Robot("ULTRON"); u.posar(c.DE_PIE); gym(); rebotes(u); camara((-60, -330, 120), (0, 0, 98), 40, (0, -10, 150), 2.0)

def pulso():
    """w: -1 gana JARVIS, 0 parejos, +1 gana ULTRON. Los codos no se despegan de la mesa."""
    w = max(-1, min(1, op("w", 0.0))); MESA = 104; ALTO = MESA + 8.2
    gym(humo=1.2)
    pon(bloque(220, 66, 7, "mesa", 1.4, 4), mat_piso("Mesa metal", .32, .10), T(0, 2, MESA - 3.5)); pon(bloque(220, 1.2, 1.0, "neon", .3, 1), LROJA, T(0, -31.4, MESA - 3.4)); AZ = mat_luz("Neon azul", AZUL, 16)
    pon(bloque(110, 1.3, 1.1, "neon", .3, 1), AZ, T(55, -31.6, MESA - 3.4))
    for s in (-1, 1):
        pon(bloque(9, 52, 94, "pata", 1.2, 3), NEGRO, T(s * 74, 4, MESA - 54)); pon(bloque(21, 24, 3.6, "cojin", 1.4, 4), CUERO, T(s * 13.5, 0, MESA + 1.8)); pon(bloque(1.2, 1.2, 70, "nl", .3, 1), LROJA if s < 0 else AZ, T(s * 46, -29, MESA - 52))
        pon(torno([(0, 9), (1.5, 9), (1.5, 0), (3.4, 0), (3.4, -.4), (0, -.4)], "agarradera", 32), ACERO, T(s * 52, -14, MESA + .2))
    pon(bloque(220, 4, 86, "frente", 1, 3), mat_piso("Frente", .30, .2), T(0, -26, MESA - 52))
    u, j = c.Robot("ULTRON"), c.Robot("JARVIS", True); t = math.radians(60 * w); R0 = 34.0
    G = Vector((math.sin(t) * R0 + 1 * w, 0, ALTO + math.cos(t) * R0))
    for r, s, l in ((u, 1, "I"), (j, -1, "D")):
        gana = w * s; ec = Vector((-s * (10.5 - (8 if gana > 0 else 4) * gana), 0, ALTO)); giro = s * (30 + 10 * gana)
        # la mano: se gira hasta que la muñeca quede justo a un antebrazo del codo
        mejor = None
        for i in range(-90, 91):
            a = t + math.radians(i); ded = Vector((math.sin(a), 0, math.cos(a))); pal = Vector((s * math.cos(a), 0, -s * math.sin(a))); W = G + Vector((-s * .9, -.9 * s, 0)) - pal * 1.6 - ded * 10.8; e = abs((W - ec).length - c.L_ANTE) + abs(i) * .012
            if mejor is None or e < mejor[0]: mejor = (e, ded, pal, W, i)
        _, ded, pal, W, i = mejor; ded = (ded + Vector((0, -.16 * s, 0))).normalized(); pal = (pal + Vector((0, -.25, 0))).normalized()
        rot = Rz(giro); pose = dict(pelvis=(0, 0, 96), giro=(9 + 7 * gana, 0, 0), cintura=(7 + 5 * gana, s * (4 + 5 * gana), 0), torso=(7 + 5 * gana, s * (4 + 5 * gana), 0), cabeza=(-12 - 8 * gana, -s * (6 + 4 * gana), s * 14 - 0 * gana))
        def g3(g): return Rz(g[2]) @ Ry(g[1]) @ Rx(g[0])
        C = rot @ T(*pose["pelvis"]) @ g3(pose["giro"]) @ T(0, 0, 10) @ g3(pose["cintura"]) @ T(0, 0, c.L_VIENTRE - 2) @ g3(pose["torso"]); S = (C @ (Vector((s * c.HOMBRO[0], c.HOMBRO[1], c.HOMBRO[2])) * CM)) / CM
        meta = ec + Vector((-s * (.50 - .10 * gana), .55, .66 - .12 * gana)).normalized() * (c.L_BRAZO * .995); d = meta - S
        b = T(d.x, d.y, 0) @ rot; inv = b.inverted(); loc = lambda v: tuple((inv @ (Vector(v) * CM)) / CM); dr = lambda v: tuple(inv.to_3x3() @ Vector(v)); o = "D" if l == "I" else "I"
        pose["base"] = b; pose["pelvis"] = (0, 0, 96 + d.z)
        pose["manos"] = {l: dict(en=loc(W), libre=True, palma=dr(pal), dedos=dr(ded), polo=dr(ec - (meta + W) / 2), cierra=.84, pulgar=.95), o: dict(en=loc((-s * 52, -14, MESA + 17)), libre=True, palma=dr((s * .9, .2, 0)), dedos=dr((s * .5, -.2, -.45)), polo=dr((-s, .1, .1)), cierra=.95)}
        pose["pies"] = {q: dict(en=(z * 19, 40, c.TOBILLO), giro=(0, 0, z * 14), polo=(z * .3, -1, 0)) for q, z in (("I", 1), ("D", -1))}
        r.posar(pose); print(r.nombre, "gira", i, "pelvis z", round(96 + d.z, 1), "x", round(d.x, 1), "codo", [round(v / CM, 1) for v in r.o["codo" + l].matrix_world.translation], [round(v, 1) for v in ec])
    # luz dramática: roja de un lado, azul del otro; cada una solo sobre su dueño
    ur, jr = u.col, j.col
    solo_en(luz(420, "#FFF3EC", (-70, -190, 300), (110, 110), (-45, 0, 135)), ur); solo_en(luz(330, "#FF1408", (-240, 20, 190), (40, 220), (-45, 0, 135)), ur); solo_en(luz(230, "#FF1408", (-60, 190, 260), (160, 40), (-45, 0, 140)), ur); solo_en(luz(110, "#FFFFFF", (60, -230, 190), (30, 160), (-45, 0, 140)), ur)
    solo_en(luz(70, "#BFE4FF", (90, -190, 300), (110, 110), (45, 0, 135)), jr); luz(200, "#FFF1EA", (0, -90, 340), (70, 70), (0, 0, 0))
    luz(70, "#FF1408", (-150, -90, 260), (60, 60), (-70, 0, 0)); solo_en(luz(60, "#2E8CFF", (150, -90, 260), (60, 60), (70, 0, 0)), jr)
    d = bpy.data.lights.new("choque", "POINT"); d.energy = 14; d.color = (1, .8, .7); d.shadow_soft_size = .04; o = bpy.data.objects.new("choque", d); COL.objects.link(o); o.location = (G + Vector((0, -15, 3))) * CM
    n = int(op("chispas", 70)); n and chispas(G.x - 4, -9, G.z - 1, n, "#FF2408", 40, (-.9, -.3, .5), .7, (1, 7), 30, "chispas rojas"); n and chispas(G.x + 4, -9, G.z - 1, n, "#37A6FF", 40, (.9, -.3, .5), .7, (1, 7), 30, "chispas azules")
    camara((0, -236, 143), (0, 0, 126), 59, (0, -10, MESA + 34), 3.2)

def candado():
    """Candado de acero negro con ojo de cerradura encendido (fondo transparente)"""
    MT = c.mat_armadura("Candado", "#5A5A62", ROJO, 6, rug=.30); cu = c.Pieza(30, [(0, 17, 8.4, 8.4, 5), (.06, 19, 9.6, 9.6, 5), (.5, 19.4, 10, 10, 5), (.94, 19, 9.6, 9.6, 5), (1, 17, 8.4, 8.4, 5)], True, placas=[([(-62, .10), (62, .10), (62, .90), (-62, .90)], .9, dict(luz=.9, bisel=.9))], res=.16, hondo=.7)
    pon(cu.malla("cuerpo"), MT, T(0, 0, -15)); pon(torno([(0, 0), (4.6, 0), (4.6, 1.2), (3.9, 1.6), (0, 1.6)], "placa", 6), ACERO, T(0, -11, -.2) @ Rx(90) @ Rz(30))
    pon(torno([(0, .4), (1.7, .4)], "ojo", 32), LROJA, T(0, -12.3, 1.0) @ Rx(90)); pon(bloque(1.5, .5, 5, "ojo2", .3, 1, (1.5, 1)), LROJA, T(0, -12.6, -1.6))
    cv = bpy.data.curves.new("arco", "CURVE"); cv.dimensions = "3D"; cv.bevel_depth = 2.7 * CM; cv.bevel_resolution = 8; sp = cv.splines.new("POLY"); pts = [(-11.5, 12), (-11.5, 24)] + [(-11.5 * math.cos(a), 24 + 11.5 * math.sin(a)) for a in (math.pi * i / 24 for i in range(1, 24))] + [(11.5, 24), (11.5, 12)]
    sp.points.add(len(pts) - 1)
    for p, (x, z) in zip(sp.points, pts): p.co = (x * CM, 0, z * CM, 1)
    o = bpy.data.objects.new("arco", cv); COL.objects.link(o); cv.materials.append(ACERO)
    for s in (-1, 1): pon(torno([(2.8, 0), (4.0, 0), (4.0, 1.6), (2.8, 1.6)], "cuello", 32), ACERO, T(s * 11.5, 0, 14.6))
    _icono((0, 0, 9), 62)

def _icono(m, tam):
    E.render.film_transparent = True; mundo(.05)
    luz(26, "#FFFFFF", (-60, -90, 90), (60, 60), m); luz(16, "#FFFFFF", (70, -80, 30), (14, 90), m); luz(26, "#FF1408", (70, 40, -10), (20, 90), m); luz(26, "#FF1408", (-70, 40, 0), (20, 90), m); luz(12, "#FF1408", (0, -40, -70), (70, 20), m)
    camara((-34, -150, m[2] + 26), m, 36 * 158 / tam, None)

def pesa():
    """Mancuerna hexagonal para la lección actual"""
    r = 11; p = [(0, 21), (r * .62, 21), (r * .70, 21.6), (r * .92, 21.6), (r, 20), (r, 9.6), (r * .9, 8.4), (2.4, 8.2), (2.4, 0)]
    b = Ry(-24) @ Rz(14); pon(torno(p[:-1] + [(a, -z) for a, z in reversed(p[:-1])], "pesa", 6, "X"), mat_simple("Hierro claro", "#4A4A50", .32, .95, .35, 60), b @ Rx(12)); pon(torno([(2.6, -8), (2.9, -4), (2.9, 4), (2.6, 8)], "mango", 32, "X"), ACERO, b)
    for s in (1, -1):
        for a, z in ((r * .50, 21.05), ): pon(torno([(a, z), (a + .9, z), (a + .9, z + .5), (a, z + .5)], "aro", 48, "X"), LROJA, b @ Matrix.Scale(s, 4))
        pon(torno([(r * 1.012, 14.0), (r * 1.03, 14.0), (r * 1.03, 15.4), (r * 1.012, 15.4)], "banda", 6, "X"), LROJA, b @ Rx(12) @ Matrix.Scale(s, 4))
    _icono((0, 0, 0), 50)

def palomita():
    """Lección lista: palomita de acero con orilla encendida"""
    cv = bpy.data.curves.new("ok", "CURVE"); cv.dimensions = "2D"; cv.fill_mode = "BOTH"; cv.extrude = 2.6 * CM; cv.bevel_depth = .7 * CM; cv.bevel_resolution = 4; sp = cv.splines.new("POLY"); q = [(-17, 1), (-11.5, 6.5), (-4.5, -.5), (12, 16), (17.5, 10.5), (-4.5, -11.5)]
    sp.points.add(len(q) - 1); sp.use_cyclic_u = True
    for p, (x, y) in zip(sp.points, q): p.co = (x * CM, y * CM, 0, 1)
    o = bpy.data.objects.new("ok", cv); COL.objects.link(o); cv.materials.append(mat_simple("Acero ok", "#C9C9CE", .26, 1, .1, 90)); o.matrix_world = Rx(90)
    cv2 = cv.copy(); cv2.extrude = .5 * CM; cv2.bevel_depth = 0; cv2.offset = 1.0 * CM; cv2.materials.clear(); cv2.materials.append(LROJA); o2 = bpy.data.objects.new("ok2", cv2); COL.objects.link(o2); o2.matrix_world = Rx(90)
    _icono((0, 0, 2), 46)

def fondo():
    """Gym vacío, desenfocado, para el mapa y las demás pantallas"""
    gym(humo=1.6); luz(260, "#FFF1EA", (0, 60, 340), (120, 120), (0, 60, 0)); camara((0, -330, 128), (0, 100, 128), 30, (0, -230, 100), .42)

def piso():
    """Piso de metal visto desde arriba, se repite sin costura (1 placa = 1 imagen)"""
    k = N("Placa"); tc = k.n("ShaderNodeTexCoord"); g = k.n("ShaderNodeSeparateXYZ"); k.une(tc.outputs["Generated"], g.inputs[0]); q = []
    for i in (0, 1):      # coordenadas en círculo: así el ruido empata en las orillas
        a = k.mat("MULTIPLY", g.outputs[i], math.tau); q += [k.mat("COSINE", a), k.mat("SINE", a)]
    v = k.n("ShaderNodeCombineXYZ"); [k.une(q[i], v.inputs[i]) for i in range(3)]
    def r4(e, d, rg=.6):
        x = k.n("ShaderNodeTexNoise", noise_dimensions="4D"); k.une(v.outputs[0], x.inputs["Vector"]); k.une(q[3], x.inputs["W"]); x.inputs["Scale"].default_value = e; x.inputs["Detail"].default_value = d; x.inputs["Roughness"].default_value = rg; return x.outputs[0]
    man, fino = r4(1.1, 8, .68), r4(5, 8, .75); b = k.n("ShaderNodeBump"); b.inputs["Strength"].default_value = .5; b.inputs["Distance"].default_value = .004; k.une(k.mat("ADD", man, k.mat("MULTIPLY", fino, .4)), b.inputs["Height"])
    k.une(c._principled(k, k.mezcla(man, (.03, .03, .034, 1), (.16, .16, .175, 1)), k.rango(man, .3, .7, .28, .58), .9, b.outputs[0]).outputs[0], k.out.inputs[0])
    pon(bloque(99.0, 99.0, 6, "placa", .5, 3), k.m, T(0, 0, -3)); bm = bmesh.new(); bmesh.ops.create_grid(bm, size=1); me = bpy.data.meshes.new("abajo"); bm.to_mesh(me); bm.free(); pon(me, NEGRO, T(0, 0, -5))
    for x in (-43, 43):
        for y in (-43, 43): pon(torno([(0, .9), (1.3, .9), (1.9, .3), (2.2, -.1)], "tornillo", 32), ACERO, T(x, y, .1)); pon(torno([(0, .95), (.8, .95)], "hex", 6), mat_h, T(x, y, .1))
    S_ = pon(torno([(0, .2), (.9, .2), (0.6, .8), (0, .9)], "x", 6), HIERRO, T(0, 0, -20))
    # rombos antiderrapantes
    d = c.bloque(6.4, 1.5, .9, "rombo", .4, 2); d.materials.append(k.m)
    for i in range(9):
        for j in range(9): pon(d, None, T((i - 4) * 10, (j - 4) * 10, .1) @ Rz(45 if (i + j) % 2 else -45)) if not (i in (0, 8) and j in (0, 8)) else None
    s = bpy.data.lights.new("sol", "SUN"); s.energy = 1.6; s.angle = .5; o = bpy.data.objects.new("sol", s); COL.objects.link(o); o.rotation_euler = (.75, .35, 0); mundo(.10)
    d = bpy.data.cameras.new("cam"); d.type = "ORTHO"; d.ortho_scale = 1.0; o = bpy.data.objects.new("cam", d); COL.objects.link(o); o.location = (0, 0, 3); E.camera = o

def jarvis():
    """Retrato de JARVIS"""
    gym(); j = c.Robot("JARVIS", True); j.posar({**c.DE_PIE, "cabeza": (4, 0, 10), "torso": (0, 0, 10)}); solo_en(luz(120, "#BFE4FF", (120, -190, 300), (110, 110), (0, 0, 135)), j.col); camara((-22, -150, 162), (0, 0, 159), 82, (0, -10, 168), 1.8)

def busto():
    """Busto de frente en dos capas (--parte cuerpo | cabeza): la app le encima gorra, lentes, corona y trajes"""
    u = c.Robot("ULTRON"); u.posar({**c.DE_PIE, "cabeza": (5, 0, 0)}); parte = op("parte", "cuerpo", str)
    for n, o in u.o.items():
        if n.startswith("cab"): o.matrix_world = T(0, 0, -5) @ o.matrix_world; o.hide_render = parte != "cabeza"
        elif parte == "cabeza": o.is_holdout = True
    E.render.film_transparent = True; z = 168
    for w, k, p, t in ((44, "#FFF3EC", (-60, -130, 250), (80, 80)), (26, "#FFFFFF", (90, -120, 170), (20, 120)), (26, "#FF1408", (90, 50, 175), (20, 110)), (26, "#FF1408", (-90, 50, 175), (20, 110)), (12, "#FF1408", (0, -70, 100), (90, 20)), (30, "#FFFFFF", (0, 60, 250), (80, 30))): luz(w, k, p, t, (0, 0, z))
    camara((0, -200, 169.2), (0, 0, 169.2), 50); E.camera.data.type = "ORTHO"; E.camera.data.ortho_scale = .515

if QUE not in ("candado", "pesa", "palomita", "piso"): mundo()
{"cargando": cargando, "peso-muerto": peso_muerto, "press-banca": press_banca, "avatar": avatar, "prueba": prueba, "candado": candado, "pesa": pesa, "palomita": palomita, "fondo": fondo, "piso": piso, "jarvis": jarvis, "pulso": pulso, "busto": busto}[QUE]()
foto(op("expo", 0.0))

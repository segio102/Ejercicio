# -*- coding: utf-8 -*-
"""
ULTRON - LOS 44 EJERCICIOS EN 3D (Blender 5.x, Cycles)
Lee las posturas de ejercicios.json (las mismas que ya usaba la app, en un lienzo de 200 x 170) y pone a ULTRON en cada una.
  python figuras.py carpeta [ejercicio ...] --cuadros 4 --muestras 20 --ancho 400
Salen carpeta/<ejercicio>-<cuadro>.png con fondo transparente.
"""
import sys, os, math, json
AQUI = os.path.dirname(os.path.abspath(__file__)); ARG = sys.argv[1:]; sys.argv = ["escenas.py", "nada", "x.png", "--res", "0.3"]
FUENTE = open(os.path.join(AQUI, "escenas.py"), encoding="utf-8").read().split("if QUE not in (")[0]
exec(compile(FUENTE, os.path.join(AQUI, "escenas.py"), "exec"))
def opc(n, d, t=int): return t(ARG[ARG.index("--" + n) + 1]) if "--" + n in ARG else d
CARPETA = ARG[0]; CUAD, MUES, ANCHO = opc("cuadros", 4), opc("muestras", 20), opc("ancho", 400); PO = json.load(open(os.path.join(AQUI, "ejercicios.json")))
Q = [a for i, a in enumerate(ARG[1:]) if not a.startswith("--") and not ARG[i].startswith("--")] or list(PO)
K = 1.62; GU = PO["jab"]["a"]                    # cm por punto del dibujo; guardia de box
# Ajustes para el tamaño real de ULTRON: en la plancha los codos van en el piso, en la escaladora las manos
for k_ in ("plan", "planh", "planp"):
    for q_ in "ab":
        d_ = PO[k_][q_] = dict(PO[k_][q_]); d_.update(h=[152, 121], n=[139, 126], p=[93, 134 + (2 if k_ == "plan" and q_ == "b" else 0)]); d_["k"] = [62, 139]; d_["f"] = [32, 145]
        if not (k_ == "planp" and q_ == "b"): d_["k2"], d_["f2"] = [62, 139], [32, 145]
        if not (k_ == "planh" and q_ == "b"): d_["e"], d_["a"] = [139, 145], [158, 146]
        else: d_["e"], d_["a"] = [150, 134], [139, 124]
for q_ in "ab": PO["esc"][q_] = dict(PO["esc"][q_], e=[140, 128], a=[140, 148])
BOX, PESAS, OTRO = ("jab", "cross", "hook", "upper", "dodge"), ("press", "bench", "rdl", "farmer"), ("cam", "farmer")

mundo(.02); u = c.Robot("ULTRON"); ACC = {}
def acc(n, me, mat):
    o = pon(me, mat); o.hide_render = True; ACC.setdefault(n, []).append(o); return o
def usa(n, m):
    for o in ACC[n]: o.hide_render = False; o.matrix_world = m
GUANTE = mat_simple("Guante", "#6E0408", .42, .0, .12, 90, .25)
for l in "ID":
    g = c.Pieza(17, [(0, 4.6, 4.6, 4.6, 2.2), (.12, 5.4, 5.2, 5.4, 2.3), (.30, 5.2, 5.0, 5.4, 2.3), (.52, 7.0, 6.8, 7.6, 2.4), (.80, 7.4, 7.6, 7.2, 2.4), (.95, 5.2, 5.4, 5.0, 2.2), (1, 2.4, 2.6, 2.4, 2.0)], lineas=[([(-180, .30), (0, .30), (179, .30)], .5, .3, .7), ([(-178, .07), (0, .07), (178, .07)], .4, .3, 0)]).malla("guante"); acc("guante" + l, g, GUANTE)
    r = 7.5; p = [(0, 15), (r * .6, 15), (r, 13.6), (r, 8), (r * .8, 6.8), (1.7, 6.6)]; acc("pesa" + l, torno(p + [(a, -b) for a, b in reversed(p)], "pesa", 6, "Y"), HIERRO); acc("pesa" + l, junta([(torno([(r * .5, 15.05), (r * .6, 15.05), (r * .6, 15.3), (r * .5, 15.3)], "a", 40, "Y"), Matrix.Diagonal((1, q, 1, 1))) for q in (1, -1)], "aros"), LROJA)
acc("disco", disco_pesa(20, 6), HIERRO); a1, a2 = aro_pesa(20, 6); acc("disco", a1, LROJA); acc("disco", a2, LROJA)
acc("mochila", bloque(34, 20, 44, "mochila", 4, 5), CUERO); acc("mochila", junta([(bloque(26, .8, 1.2, "l", .3, 1), T(0, 10.1, z)) for z in (-12, 0, 12)], "li"), LROJA)
acc("caja", bloque(46, 34, 34, "caja", 1.6, 3), mat_piso("Caja", .5, .3)); acc("caja", junta([(bloque(47, 35, 1.2, "l", .3, 1), T(0, 0, z)) for z in (-12, 12)], "li"), LROJA)
acc("barra", torno([(0, -75), (1.9, -75), (1.9, 75), (0, 75)], "barra", 32, "X"), ACERO); acc("toalla", torno([(0, -16), (3.4, -16), (4.0, -8), (3.6, 0), (4.0, 8), (3.4, 16), (0, 16)], "toalla", 32, "X"), mat_simple("Toalla", "#7A0A10", .95, 0, .8, 120))
acc("banca", bloque(34, 100, 8, "banca", 2.5, 4), CUERO); acc("banca", junta([(bloque(7, 7, 60, "p", .6, 2), T(0, y, -33)) for y in (-40, 40)] + [(bloque(36, 7, 5, "p", .6, 2), T(0, y, -4)) for y in (-40, 40)], "patas"), NEGRO)
acc("cajon", bloque(44, 40, 60, "cajon", 1.6, 3), mat_piso("Cajon", .5, .3)); acc("cajon", bloque(45, 41, 1.2, "li", .3, 1), LROJA)

for w, k, p, t in ((620, "#FFF3EC", (-250, -150, 280), (170, 170)), (260, "#FFFFFF", (-270, 170, 150), (60, 200)), (210, "#FF1408", (190, -190, 200), (30, 220)), (210, "#FF1408", (180, 220, 190), (30, 220)), (45, "#FF1408", (-170, 0, -40), (200, 60)), (110, "#FFFFFF", (60, 0, 330), (90, 200))): luz(w, k, p, t, (0, 0, 80))
r_ = E.render; r_.film_transparent = True; r_.resolution_x, r_.resolution_y = ANCHO, int(ANCHO * .85); r_.use_persistent_data = True
def u3(p): return Vector((0, -(p[0] - 100) * K, (150 - p[1]) * K))       # del dibujo (de lado) a 3D
az = math.radians(22); D = 760; m0 = Vector((0, 0, 68 * K)); cp = m0 + Vector((-math.cos(az) * D, -math.sin(az) * D, 95)); camara(cp, m0, 36 * (cp - m0).length / (200 * K * .97), None)

def angulo(d): return math.degrees(math.atan2(-d.y, d.z))                      # 0 = derecho, + = hacia el frente
def cuadro(k, t):
    a, b = PO[k]["a"], PO[k]["b"]; mezcla = lambda A, B: {q: [A[q][0] + (B[q][0] - A[q][0]) * t, A[q][1] + (B[q][1] - A[q][1]) * t] for q in A}; P = mezcla(a, b); Z = mezcla(b, a)
    for l in ACC.values():
        for o in l: o.hide_render = True
    J = {q: u3(v) for q, v in P.items()}; tor = angulo(J["n"] - J["p"]); banca = k in ("bench", "hip", "dragon", "dragonA")
    if banca: J["p"] = J["n"] - (J["n"] - J["p"]).normalized() * 58.5            # la espalda no se mueve de la banca
    cab = angulo(J["h"] - J["n"]) - tor; cab = (cab + 180) % 360 - 180
    pose = dict(pelvis=tuple(J["p"]), giro=(tor, 0, 0), cintura=(0, 0, 0), torso=(0, 0, 0), cabeza=(max(-38, min(38, -(-cab) * .6)), 0, 0)); base = T(*pose["pelvis"]) @ Rx(tor); pies, hip = {}, {}; bajo = [(base @ T(0, 0, 0)).translation.z / CM - 11]
    if k in ("sent", "sentS", "cam"): pose["cintura"] = (3, 0, 0)
    for l, s, kn, ft in (("D", -1, "k", "f"), ("I", 1, "k2", "f2")):
        h = (base @ (Vector((c.CADERA[0] * s, c.CADERA[1], c.CADERA[2])) * CM)) / CM; d1 = (J[kn] - J["p"]).normalized(); d2 = (J[ft] - J[kn]).normalized(); ab = Vector((s * .10, 0, 0)); kn3 = h + (d1 + ab).normalized() * c.L_MUSLO; an = kn3 + (d2 + ab * .2).normalized() * c.L_PIERNA
        th = math.degrees(math.atan2(d2.y, -d2.z)); piso = P[ft][1] >= 144; th = 0 if piso and abs(th) < 52 else th
        if th > 52 and piso: th = max(62, min(th, 88))
        if banca and piso and th == 0: an.z = c.TOBILLO
        if k == "bulg" and l == "I": an = Vector((s * 11, u3((44, 0)).y, 52)); th = 60
        polo = kn3 - (h + an) / 2; polo = polo if polo.length > 3 else (base.to_3x3() @ Vector((0, -1, 0))) * 5
        pies[l] = dict(en=an, giro=(th, 0, s * 8 if th == 0 else 0), polo=tuple(polo + Vector((s * 1.5, 0, 0)))); bajo += [an.z - (c.TOBILLO if th == 0 else 8 if th > 0 else 5), kn3.z - 7]
    if k not in ("dom", "colg"): sube = -min(bajo + [((base @ T(0, 0, 45)).translation.z / CM - 13)] if not PO[k]["bench"] else [x for x in bajo[1:3]])
    else: sube = 0
    if banca: sube = 0
    if k in ("salt", "burp") and not PO[k]["bench"] and P["f"][1] < 140: sube += (148 - P["f"][1]) * K
    pose["pelvis"] = tuple(J["p"] + Vector((0, 0, sube))); base = T(*pose["pelvis"]) @ Rx(tor); C = base @ T(0, 0, 10) @ Rx(pose["cintura"][0]) @ T(0, 0, c.L_VIENTRE - 2)
    for l in pies: pies[l]["en"] = tuple(pies[l]["en"] + Vector((0, 0, 0 if k == "bulg" and l == "I" else sube)))
    man = {}
    for l, s in (("D", -1), ("I", 1)):
        R = P
        if l == "I" and k in OTRO: R = Z
        if l == "I" and k in BOX: R = dict(P, e=GU["e"], a=GU["a"]) if k != "dodge" else P
        S_ = (C @ (Vector((c.HOMBRO[0] * s, c.HOMBRO[1], c.HOMBRO[2])) * CM)) / CM; n0 = Vector(u3(P["n"])) if R is P else u3(P["n"]); d1 = (u3(R["e"]) - n0).normalized(); d2 = (u3(R["a"]) - u3(R["e"])).normalized(); junto = -s * (.38 if k in BOX or k in ("sentB", "sent", "sentS", "toalla", "pist") else .06)
        el = S_ + (d1 + Vector((s * .16, 0, 0))).normalized() * c.L_BRAZO; wr = el + (d2 + Vector((junto, 0, 0))).normalized() * c.L_ANTE; ded = (d2 + Vector((junto, 0, 0))).normalized(); pal = Vector((-s, 0, 0)); cierra, pul = .32, None; polo = el - (S_ + wr) / 2; polo = polo if polo.length > 3 else Vector((s * 2, 0, 0)) + (base.to_3x3() @ Vector((0, 5, 0)))
        suelo = R["a"][1] >= 143 and (tor > 50 or tor < -50) and k not in ("hollow",)
        if suelo:
            wr.z = 5.5; cierra = .06; ded = Vector((s * .12, -1, -.10)) if tor > 0 else Vector((s * .12, -1 if k != "puen" else -1, -.05)); pal = Vector((0, 0, -1)); pul = .1; polo = Vector((s * 5, polo.y, polo.z + 1))
        elif k in ("dom", "colg"): wr = Vector((s * 27, u3((100, 20)).y, (150 - 20) * K - 7)); ded = Vector((0, 0, 1)); pal = Vector((0, -1, 0)); cierra = 1; polo = Vector((s * 3, 2, -4))
        elif k in BOX: cierra = 1
        elif k in PESAS: cierra = 1
        elif k == "cargar": cierra = .2
        man[l] = dict(en=tuple(wr), libre=True, palma=tuple(pal), dedos=tuple(ded), polo=tuple(polo), cierra=cierra, pulgar=pul)
    pose["manos"], pose["pies"] = man, pies; u.posar(pose); M = {l: u.o["mano" + l].matrix_world for l in "ID"}; ag = {l: M[l] @ T(*(c.AGARRE / CM)) for l in "ID"}
    for l in "ID":
        if k in BOX: usa("guante" + l, M[l].to_3x3().normalized().to_4x4() if False else Matrix.Translation(M[l].translation) @ M[l].to_3x3().normalized().to_4x4() @ T(0, 0, 3))
        if k in PESAS: usa("pesa" + l, Matrix.Translation(ag[l].translation) @ (Rz(90) if k in ("press", "bench", "rdl") else Matrix()))
    med = (ag["I"].translation + ag["D"].translation) / 2
    if k in ("dom", "colg"): usa("barra", Matrix.Translation(med))
    if k == "toalla": usa("toalla", Matrix.Translation(med))
    if k == "cargar": usa("caja", Matrix.Translation(med + Vector((0, -.16, -.02))))
    if k == "sentB": usa("mochila", u.o["pecho"].matrix_world @ T(0, 26, 17))
    if k == "hip": usa("disco", u.o["pelvis"].matrix_world @ T(0, -16, -6) @ Rz(90))
    if PO[k]["bench"]:
        bx, by, bw, bh = PO[k]["bench"]
        if k == "bulg": usa("cajon", Matrix.Translation((0, u3((bx + bw / 2 - 6, 0)).y * CM, (pies["I"]["en"][2] - 11 - 30) * CM)))
        elif k == "hip": usa("cajon", Matrix.Translation((0, u3((bx + bw / 2 - 12, 0)).y * CM, (u3(P["n"]).z - 12 - 30) * CM)))
        else: usa("banca", Matrix.Translation((0, (u3((PO[k]["a"]["n"][0], 0)).y - (34 if k == "bench" else -14)) * CM, (u3(PO[k]["a"]["n"]).z - 13 - 4) * CM)))
    bpy.context.view_layer.update()

foto_ = None
def arranca():
    global foto_
    y = E.cycles; r_.engine = "CYCLES"; y.samples = MUES; y.use_adaptive_sampling = True; y.adaptive_threshold = .04; y.use_denoising = True; y.max_bounces = 4; y.sample_clamp_indirect = 4; E.view_settings.view_transform = "AgX"; E.view_settings.look = "AgX - Medium High Contrast"; r_.image_settings.file_format = "PNG"; r_.image_settings.color_mode = "RGBA"; E.view_settings.exposure = .25
arranca()
for k in Q:
    for i in range(CUAD):
        cuadro(k, i / max(1, CUAD - 1)); r_.filepath = os.path.join(CARPETA, f"{k}-{i}.png"); bpy.ops.render.render(write_still=True)
    print("LISTO", k, flush=True)

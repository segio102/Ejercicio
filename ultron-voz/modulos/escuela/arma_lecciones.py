#!/usr/bin/env python3
"""Junta las lecciones de 1°, 2° y 3° (partes/<grado>-<slug>.json) en assets/escuela_1.json, escuela_2.json y escuela_3.json.

  python3 ultron-voz/modulos/escuela/arma_lecciones.py              arma los tres; si algo está mal, no escribe nada
  python3 ... --partes DIR --salida DIR --parcial                   para probar con las materias que ya haya

1° y 2° tienen que venir completos. De 3° sale lo que ya esté escrito, y se dice qué falta; si no hay nada, no se arma escuela_3.json.

Los id no se cambian nunca: con ellos se guarda el avance del alumno."""
import argparse, collections, json, pathlib, re, sys

AQUI = pathlib.Path(__file__).resolve().parent
ASSETS = AQUI.parent.parent / 'app/src/main/assets'
CICLO = '2026-2027'
COLECCION = {1: 'Ximhai', 2: "Sk'asolil", 3: 'Nanahuatzin'}
LEN, SAB, ETI, HUM = 'Lenguajes', 'Saberes y pensamiento científico', 'Ética, naturaleza y sociedades', 'De lo humano y lo comunitario'
MUL, ING = 'Múltiples lenguajes', 'Projects and Readings'
# En este orden salen en la app: slug → (nombre, campo formativo, grados en que se lleva)
MATERIAS = {
    'espanol': ('Español', LEN, (1, 2, 3)),
    'matematicas': ('Matemáticas', SAB, (1, 2, 3)),
    'biologia': ('Biología', SAB, (1,)),
    'fisica': ('Física', SAB, (2,)),
    'quimica': ('Química', SAB, (3,)),
    'historia': ('Historia', ETI, (1, 2, 3)),
    'geografia': ('Geografía', ETI, (1,)),
    'fcye': ('Formación Cívica y Ética', ETI, (1, 2, 3)),
    'ingles': ('Inglés', LEN, (1, 2, 3)),
    'artes': ('Artes', LEN, (1, 2, 3)),
    'tecnologia': ('Tecnología / Taller', HUM, (1, 2)),
    'edfisica': ('Educación Física', HUM, (1, 2)),
}
PAGINAS = {LEN: 323, MUL: 163, ING: 187, SAB: 339, ETI: 355, HUM: 259}  # la última página de cada libro
FEO = re.compile(r'</?[a-z]+>|\*\*|\$|\\\\frac|—|–|```')
# La app revuelve las opciones: una que hable del lugar de otra dejaría de ser cierta
LUGAR = re.compile(r'\b(todas|ninguna|cualquiera) (las|de las) (anteriores|de arriba)|\b(all|none) of the above|\b(opci[oó]n|inciso|option) [abcd]\b|^[abcd] y [abcd]$', re.I)


def texto(x):
    return isinstance(x, str) and bool(x.strip())


def pregunta(q):
    """Lo que tiene mal una pregunta de 4 opciones, o ''"""
    if not isinstance(q, dict): return 'no es una pregunta'
    o = q.get('o')
    if not texto(q.get('q')) or not texto(q.get('e')): return 'falta la pregunta o su porqué'
    if not isinstance(o, list) or len(o) != 4 or not all(map(texto, o)) or len({x.strip().lower() for x in o}) != 4: return 'opciones: deben ser 4 distintas'
    if type(q.get('a')) is not int or not 0 <= q['a'] <= 3: return 'respuesta: "a" va de 0 a 3'
    if any(LUGAR.search(x) for x in o): return 'una opción depende del orden ("todas las anteriores") y la app las revuelve'
    return ''


def revisa(d, grado, slug):
    nombre, campo, _ = MATERIAS[slug]
    mal = []
    def x(donde, que): mal.append(f'{donde}: {que}')
    if not isinstance(d, dict) or not isinstance(d.get('lecciones'), list) or not d['lecciones']: return ['no trae lecciones']
    for k, v in (('grado', grado), ('slug', slug), ('materia', nombre), ('campo', campo)):
        if d.get(k) != v: x(k, f'dice {d.get(k)!r} y va {v!r}')
    L = d['lecciones']
    if not all(isinstance(l, dict) for l in L): return mal + ['una lección no tiene la forma correcta']
    for k in ('id', 'titulo'):
        for v, n in collections.Counter(str(l.get(k)) for l in L).items():
            if n > 1: x(k, f'repetido {v!r}')
    letras, larga = collections.Counter(), 0
    for n, l in enumerate(L, 1):
        i = str(l.get('id'))
        if not re.fullmatch(rf'{grado}-{slug}-\d\d+', i): x(i, f'el id debe ser {grado}-{slug}-NN')
        elif int(i.rsplit('-', 1)[1]) != n: x(i, f'fuera de orden, aquí va la {n:02}')
        if l.get('materia') != nombre: x(i, f'materia {l.get("materia")!r}')
        if l.get('libro') not in PAGINAS: x(i, f'libro {l.get("libro")!r}')
        elif type(l.get('pagina')) is not int or not 8 <= l['pagina'] <= PAGINAS[l['libro']]: x(i, f'página {l.get("pagina")!r}')
        f = FEO.search(json.dumps(l, ensure_ascii=False))
        if f: x(i, f'formato: trae {f.group()!r} (html, markdown, latex o guion largo)')
        if not texto(l.get('titulo')): x(i, 'sin título')
        else:
            tope = 75 if 'examen' in l else 60
            if len(l['titulo']) > tope: x(i, f'título de más de {tope} letras')
        if slug == 'biologia' and 'examen' in l:      # las 28 ya aprobadas: su mini examen es de 5
            if not isinstance(l.get('explica'), list) or not l['explica'] or not all(map(texto, l['explica'])): x(i, 'explica')
            if not isinstance(l['examen'], list) or len(l['examen']) != 5: x(i, 'el examen debe traer 5 preguntas'); continue
            for k, q in enumerate(l['examen'], 1):
                if pregunta(q): x(i, f'pregunta {k}, {pregunta(q)}')
            continue
        if not texto(l.get('explicacion')) or not texto(l.get('ejemplo')): x(i, 'falta la explicación o el ejemplo'); continue
        p, e = len(l['explicacion'].split()), len(l['ejemplo'].split())
        if not 65 <= p <= 170: x(i, f'explicación de {p} palabras (65 a 170)')
        if not 18 <= e <= 95: x(i, f'ejemplo de {e} palabras (18 a 95)')
        r = l.get('reto'); q = pregunta(r)
        if q: x(i, f'reto, {q}'); continue
        letras[r['a']] += 1; larga += len(r['o'][r['a']]) == max(map(len, r['o']))
    k = sum(letras.values())
    if k >= 8 and max(letras.values()) - min(letras.get(j, 0) for j in range(4)) > max(2, k // 6): x('respuestas', f'disparejas {dict(letras)}')
    if k >= 8 and larga > k * .55: x('respuestas', f'la correcta es la más larga en {larga} de {k}')
    if any(l.get('tema') for l in L):                 # Biología va agrupada por temas
        ids = {t.get('id') for t in d.get('temas') or [] if isinstance(t, dict) and texto(t.get('titulo'))}
        for t in sorted({str(l.get('tema')) for l in L} - ids): x('temas', f'falta el título del tema {t!r} (lista "temas" del archivo)')
    return mal


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument('--partes', type=pathlib.Path, default=AQUI / 'partes')
    a.add_argument('--salida', type=pathlib.Path, default=ASSETS)
    a.add_argument('--parcial', action='store_true', help='solo para probar: deja que falten materias')
    o = a.parse_args()
    if not o.partes.is_dir(): sys.exit(f'No existe la carpeta {o.partes}')
    errores, sale, van = [], {}, {f'{g}-{s}.json' for s, m in MATERIAS.items() for g in m[2]}
    for f in sorted(o.partes.glob('*.json')):
        if f.name not in van: errores.append(f'{f.name}: sobra, ese grado no lleva esa materia o está mal escrita')
    for g in (1, 2, 3):
        mats, todas, faltan = [], [], []
        for s, (nombre, campo, grados) in MATERIAS.items():
            if g not in grados: continue
            f = o.partes / f'{g}-{s}.json'
            if not f.exists():
                faltan.append(nombre)
                if g < 3 and not o.parcial: errores.append(f'{f.name}: falta')
                continue
            try: d = json.loads(f.read_text(encoding='utf-8'))
            except ValueError as e: errores.append(f'{f.name}: no es JSON válido ({e})'); continue
            mal = revisa(d, g, s)
            errores += [f'{f.name}: {m}' for m in mal]
            if mal: continue
            m = dict(slug=s, nombre=nombre, campo=campo, lecciones=len(d['lecciones']))
            if d.get('temas'): m['temas'] = [dict(id=t['id'], titulo=t['titulo']) for t in d['temas']]
            mats.append(m); todas += d['lecciones']
        if g == 3 and faltan: print('3° todavía sin: ' + ', '.join(faltan))
        if g == 3 and not mats: continue
        sale[g] = dict(v=1, grado=g, ciclo=CICLO, coleccion=COLECCION[g], materias=mats, lecciones=todas)
    if errores:
        print('\n'.join(errores), file=sys.stderr)
        sys.exit(f'MAL: {len(errores)} cosas por arreglar. No se escribió nada.')
    o.salida.mkdir(parents=True, exist_ok=True)
    for g, d in sale.items():
        t = json.dumps(d, ensure_ascii=False, separators=(',', ':')) + '\n'
        (o.salida / f'escuela_{g}.json').write_text(t, encoding='utf-8')
        print(f'escuela_{g}.json: {len(d["lecciones"])} lecciones, {len(t.encode()) // 1024} KB. ' + ', '.join(f'{m["nombre"]} {m["lecciones"]}' for m in d['materias']))


if __name__ == '__main__': main()

"""Hace el .zip y la .firma de cada módulo que ULTRON descarga aparte. El zip siempre sale igual si no cambió nada.

Módulo nuevo: su carpeta aquí y su línea en MODULOS. Si cambias uno, súbele la versión.
Firmar: KS=firma.keystore KS_CLAVE=... KS_ALIAS=ultron python3 arma.py   (la llave nunca toca el disco; sin ellas hace los zips y avisa)
Publicar: 1) sube los .zip y .firma a GitHub; 2) pon ese commit en Paquete.COMMIT (Fuercitas.kt) y la línea que sale aquí en el .kt del módulo;
3) si cambió, deja la huella anterior al final de esa línea, para que siga abriendo en quien no ha actualizado."""
import base64, hashlib, os, re, ssl, subprocess, sys, tempfile, threading, zipfile

MODULOS = {      # módulo: versión
    'fuercitas': 1,
    'escuela': 3,
}
HUELLA = 'e888b57044c7f5efb59bd6aeb8c5e27de004d7e52bf75321e2f17e03f153d5ed'      # el certificado de Sergio
aqui = os.path.dirname(os.path.abspath(__file__))


def openssl(args, entra=b'', secreto=b''):
    """[secreto] llega por una tubería: no pasa por el disco ni por los argumentos. En los argumentos es {}."""
    r, w = os.pipe()
    def echa():
        with os.fdopen(w, 'wb') as f:
            try: f.write(secreto)
            except BrokenPipeError: pass
    h = threading.Thread(target=echa); h.start()
    try: p = subprocess.run(['openssl'] + [a.replace('{}', f'/dev/fd/{r}') for a in args], input=entra, stdout=subprocess.PIPE, stderr=subprocess.PIPE, pass_fds=[r])
    finally: os.close(r); h.join()
    if p.returncode: sys.exit('No se pudo firmar o revisar: ' + p.stderr.decode(errors='replace')[:300])
    return p.stdout


def llave():
    """(la que firma, el certificado), o None si faltan los datos"""
    ks = os.environ.get('KS', '')
    if not os.environ.get('KS_CLAVE') or not os.path.isfile(ks): return None
    saca = lambda *q: openssl(['pkcs12', '-in', ks, '-passin', 'env:KS_CLAVE', *q])
    l = re.findall(rb'-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----', saca('-nokeys', '-clcerts'), re.S)
    cert = next((c for c in l if hashlib.sha256(ssl.PEM_cert_to_DER_cert(c.decode())).hexdigest() == HUELLA), None)
    if not cert: sys.exit('Esa no es la firma de Sergio. No firmé nada.')
    # Si el archivo trae varias, la que se llama KS_ALIAS
    trozos = re.split(rb'(?=friendlyName: )', saca('-nocerts', '-noenc')); alias = os.environ.get('KS_ALIAS', 'ultron').encode()
    mia = next((t for t in trozos if t.startswith(b'friendlyName: ' + alias + b'\n')), trozos[-1])
    return re.search(rb'-----BEGIN PRIVATE KEY-----.*?-----END PRIVATE KEY-----\n', mia, re.S).group(), cert


def revisa(texto, firma, cert):
    """Truena si ese certificado no firmó ese texto. Aquí todo es público."""
    with tempfile.TemporaryDirectory() as d:
        p, f = os.path.join(d, 'publica'), os.path.join(d, 'firma')
        open(p, 'wb').write(openssl(['x509', '-pubkey', '-noout'], cert)); open(f, 'wb').write(firma)
        openssl(['dgst', '-sha256', '-verify', p, '-signature', f], texto)


k = llave()
if not k: print('SIN FIRMAR: faltan KS y KS_CLAVE. Hago solo los zips; sin su .firma nueva, ULTRON no instala lo que cambió.\n')
for m, version in MODULOS.items():
    de = os.path.join(aqui, m); sale = os.path.join(aqui, m + '.zip'); fir = os.path.join(aqui, m + '.firma')
    l = sorted(os.path.relpath(os.path.join(r, n), de) for r, _, fs in os.walk(de) for n in fs)
    with zipfile.ZipFile(sale, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for n in l:
            i = zipfile.ZipInfo(n.replace(os.sep, '/'), (2026, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
            z.writestr(i, open(os.path.join(de, n), 'rb').read(), compresslevel=9)
    b = open(sale, 'rb').read(); sha = hashlib.sha256(b).hexdigest(); abierto = sum(os.path.getsize(os.path.join(de, n)) for n in l)
    texto = f'ultron-modulo 1 {m} {version} {len(b)} {sha}'
    antes = open(fir).read().split('\n')[0] if os.path.exists(fir) else ''
    if antes and antes != texto and int(antes.split(' ')[3]) >= version: sys.exit(f'{m} cambió: súbele la versión en MODULOS (ya se firmó la {antes.split(" ")[3]}).')
    print(f'{m.upper()} v{version}: {len(l)} archivos, {abierto:,} bytes abiertos')
    print(f'  Paquete("{m}", {version}, {len(b):_}L, "{sha}", ...)')
    if k:
        f = openssl(['dgst', '-sha256', '-sign', '{}'], texto.encode(), k[0])
        revisa(texto.encode(), f, k[1])
        with open(fir, 'w') as o: o.write(texto + '\n' + base64.b64encode(f).decode() + '\n')
        print(f'  Firmado: {m}.firma')
    elif antes != texto: print(f'  OJO: {m}.firma falta o es de otro zip')

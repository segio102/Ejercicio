"""Hace fuercitas.zip, el módulo que ULTRON descarga aparte. Siempre sale igual si no cambió nada. Al final dice el peso y la huella que van en Fuercitas.kt."""
import hashlib, os, zipfile
aqui = os.path.dirname(os.path.abspath(__file__)); de = os.path.join(aqui, 'fuercitas'); sale = os.path.join(aqui, 'fuercitas.zip')
l = sorted(os.path.relpath(os.path.join(r, n), de) for r, _, fs in os.walk(de) for n in fs)
with zipfile.ZipFile(sale, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for n in l:
        i = zipfile.ZipInfo(n.replace(os.sep, '/'), (2026, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
        z.writestr(i, open(os.path.join(de, n), 'rb').read(), compresslevel=9)
b = open(sale, 'rb').read()
print(len(l), 'archivos', sum(os.path.getsize(os.path.join(de, n)) for n in l), 'bytes abiertos'); print('BYTES', len(b)); print('SHA256', hashlib.sha256(b).hexdigest())

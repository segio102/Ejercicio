"""Arma la carpeta para Netlify con el APK que ya está en ultron-voz/ULTRON-Voz.apk.

  python3 ultron-voz/netlify/arma.py                                   # sin saber todavía el link
  python3 ultron-voz/netlify/arma.py https://TU-SITIO.netlify.app      # ya con tu link: ULTRON busca ahí las versiones nuevas

Sale ultron-descarga/ (index.html, ultron.apk, icono.png) y, si pones --zip RUTA, el mismo contenido en un ZIP.
El diseño se cambia en pagina.html. El link se guarda en sitio.txt.
"""
import base64, os, re, shutil, sys, zipfile
A = os.path.dirname(os.path.abspath(__file__)); V = os.path.dirname(A); R = os.path.dirname(V); D = os.path.join(R, 'ultron-descarga')
args = sys.argv[1:]; zip_ = None
if '--zip' in args: i = args.index('--zip'); zip_ = args[i + 1]; del args[i:i + 2]
guardado = os.path.join(A, 'sitio.txt')
sitio = args[0].rstrip('/') if args else (open(guardado).read().strip() if os.path.exists(guardado) else '')
if sitio and not re.fullmatch(r'https://[a-z0-9-]+\.netlify\.app', sitio): sys.exit('El link debe ser como https://tu-sitio.netlify.app')
if args: open(guardado, 'w').write(sitio + '\n')
codigo, version = re.search(r'android:versionCode="(\d+)" android:versionName="([\d.]+)"', open(os.path.join(V, 'build-local.sh')).read()).groups()
apk = os.path.join(V, 'ULTRON-Voz.apk'); peso = os.path.getsize(apk)
if peso > 50_000_000: sys.exit('El APK pasa de 50 MB: súbelo a GitHub Releases y deja en Netlify solo la página.')
b64 = lambda *p: base64.b64encode(open(os.path.join(V, *p), 'rb').read()).decode()
h = open(os.path.join(A, 'pagina.html'), encoding='utf8').read()
for k, x in {'CODIGO': codigo, 'VERSION': version, 'BYTES': str(peso), 'MB': f'{peso / 1e6:.1f}', 'SITIO': sitio, 'CARA': b64('app', 'src', 'main', 'res', 'drawable-nodpi', 'ultron_entrada.webp'), 'METAL': b64('app', 'src', 'main', 'assets', 'metal', 'metal-negro.webp'),
             'ORBITRON': b64('modulos', 'fuercitas', 'orbitron-900.woff2'), 'CHAKRA': b64('modulos', 'fuercitas', 'chakra-600.woff2')}.items(): h = h.replace(f'@@{k}@@', x)
assert '@@' not in h
shutil.rmtree(D, ignore_errors=True); os.makedirs(D)
open(os.path.join(D, 'index.html'), 'w', encoding='utf8').write(h)
shutil.copyfile(apk, os.path.join(D, 'ultron.apk')); shutil.copyfile(os.path.join(V, 'graficos', 'icono_512.png'), os.path.join(D, 'icono.png'))
if zip_:
    with zipfile.ZipFile(zip_, 'w', zipfile.ZIP_DEFLATED) as z:
        for n in ('index.html', 'ultron.apk', 'icono.png'): z.write(os.path.join(D, n), n)
print(f'Lista: ultron-descarga/ · ULTRON {version} ({codigo}) · {peso / 1e6:.1f} MB · link: {sitio or "todavía no"}')

#!/bin/bash
# Compila ULTRON.apk (WebView con index.html local). Requiere: android-sdk-platform-23 aapt dalvik-exchange zipalign apksigner (apt)
set -e
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
[ -f "$SDK" ] || SDK=$(ls /usr/lib/android-sdk/platforms/*/android.jar | head -1)
KS=${KS:-$HOME/.ultron.keystore}
rm -rf build && mkdir -p build/gen build/obj build/assets build/res
cp ../index.html ../icon-192.png ../icon-512.png build/assets/
python3 - <<'PY'
from PIL import Image
im=Image.open('../icon-512.png')
for d,n in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]:
    import os;os.makedirs(f'build/res/mipmap-{d}',exist_ok=True)
    im.resize((n,n),Image.LANCZOS).save(f'build/res/mipmap-{d}/ic_launcher.png')
PY
aapt package -f -m -J build/gen -M AndroidManifest.xml -S build/res -A build/assets -I "$SDK" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$SDK" -d build/obj $(find src build/gen -name '*.java') 2>&1 | grep -v "^warning\|^Note\|^1 warning" || true
dalvik-exchange --dex --output=build/classes.dex build/obj
(cd build && aapt add sin_firmar.apk classes.dex >/dev/null)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ultron123 -keypass ultron123 -alias ultron -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:ultron123 --key-pass pass:ultron123 --out ../ULTRON.apk build/alineado.apk
apksigner verify ../ULTRON.apk && echo "APK listo: $(cd ..; pwd)/ULTRON.apk"

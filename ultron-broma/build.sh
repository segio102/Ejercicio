#!/bin/bash
# Compila ULTRON-Broma.apk sin Android Studio (aapt + javac + dx). Uso: FW=/ruta/android-all.jar ./build.sh
set -e
cd "$(dirname "$0")"
FW=${FW:?ruta a android-all.jar}
KS=${KS:-$HOME/.ultron-broma.keystore}
rm -rf build && mkdir -p build/gen build/obj
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/broma/R.java $(find src -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/obj
(cd build && aapt add sin_firmar.apk classes.dex >/dev/null)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass broma123 -keypass broma123 -alias broma -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON Broma" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:broma123 --key-pass pass:broma123 --out ULTRON-Broma.apk build/alineado.apk
rm -f ULTRON-Broma.apk.idsig
apksigner verify ULTRON-Broma.apk && echo "APK listo: $(pwd)/ULTRON-Broma.apk"

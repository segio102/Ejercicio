#!/bin/bash
# Compila Mi Ajedrez como APK, sin Gradle.
# Necesita (Ubuntu): android-sdk-platform-23 android-sdk-build-tools apksigner zipalign default-jdk
# Uso: ./build.sh [keystore] [contraseña]   → genera MiAjedrez.apk
set -euo pipefail
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk
JAR=$SDK/platforms/android-23/android.jar
BT=$SDK/build-tools/debian
KS=${1:-mi-ajedrez.keystore}
PASS=${2:-miajedrez}
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT"/{gen,obj,assets/www}

# La app web va completa dentro del APK (sin el resumen)
cp -r ../ajedrez-analisis/. "$OUT/assets/www/"
rm -f "$OUT/assets/www/RESUMEN.md"

"$BT/aapt" package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -I "$JAR"
javac -nowarn -Xlint:-options -Xlint:-deprecation --release 8 -encoding UTF-8 -classpath "$JAR" -d "$OUT/obj" \
  src/com/miajedrez/app/*.java "$OUT"/gen/com/miajedrez/app/R.java
"$BT/dx" --dex --output="$OUT/classes.dex" "$OUT/obj"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -A "$OUT/assets" -I "$JAR" -0 arsc -0 wasm -F "$OUT/unsigned.apk"
(cd "$OUT" && "$BT/aapt" add unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass "$PASS" -keypass "$PASS" -alias miajedrez \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Mi Ajedrez" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass "pass:$PASS" --ks-key-alias miajedrez --out MiAjedrez.apk "$OUT/aligned.apk"
apksigner verify --print-certs MiAjedrez.apk | head -1
ls -la MiAjedrez.apk

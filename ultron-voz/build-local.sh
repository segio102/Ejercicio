#!/bin/bash
# Compila ULTRON-Voz.apk sin Android Studio (aapt + kotlinc + d8). Uso interno.
set -e
cd "$(dirname "$0")"
FW=${FW:?ruta a android-all.jar}        # org.robolectric:android-all:14-robolectric-10818077
KOTLINC=${KOTLINC:?ruta a kotlinc/}     # kotlin-compiler-2.4.0
KS=${KS:-$HOME/.ultron.keystore}
LIBS=${LIBS:-$HOME/.cache/ultron-libs}  # d8 y lo de cifrar las keys (se bajan solos la primera vez)

# ===== Librerías =====
G=https://dl.google.com/dl/android/maven2; M=https://maven-central.storage-download.googleapis.com/maven2
mkdir -p "$LIBS"
# baja nombre link sha256: si la huella no cuadra, la borra y no se arma
baja() {
  [ -s "$LIBS/$1" ] || { curl -fsSL --retry 3 -o "$LIBS/$1.tmp" "$2" && mv "$LIBS/$1.tmp" "$LIBS/$1"; }
  echo "$3  $LIBS/$1" | sha256sum -c --quiet || { rm -f "$LIBS/$1"; echo "Mala descarga: $1"; return 1; }
}
baja r8.jar $G/com/android/tools/r8/9.7.0-alpha04/r8-9.7.0-alpha04.jar 68c5da348b57769f0b4e8039336653a1c727cda5b82e78bce0a27ca70cf0eefb
# EncryptedSharedPreferences (las keys van cifradas) y lo que ocupa
baja seguridad.aar $G/androidx/security/security-crypto/1.1.0/security-crypto-1.1.0.aar 2831ec1b455e8cc2ff861e8384d7893b42b3307c00f3be843feb02af8ac04b56
baja tink.jar $M/com/google/crypto/tink/tink-android/1.8.0/tink-android-1.8.0.jar 5efe8f1cb6e75814ae06793d5ff8d9b01e6f88ef97ecc062d14ebc27027dbf78
baja collection.jar $G/androidx/collection/collection-jvm/1.4.2/collection-jvm-1.4.2.jar 984ce9bd780055eafb8a105aca3f514686bf7b1b6272ec7c645a98ce40fc7db4
baja annotation-1.3.0.jar $G/androidx/annotation/annotation/1.3.0/annotation-1.3.0.jar 97dc45afefe3a1e421da42b8b6e9f90491477c45fc6178203e3a5e8a05ee8553

rm -rf build && mkdir -p build/gen build/obj build/res build/dex build/aar build/ocr build/assets/licencias
cp -r app/src/main/res/* build/res/; cp -r app/src/main/assets/* build/assets/; cp -r app/src/main/jniLibs build/lib

# ===== Leer fotos sin internet: ML Kit con el modelo adentro (Ocr.kt) =====
# app/ocr/librerias.txt: cada librería con su versión fija y su sha256; si no cuadra, no se arma
cat app/ocr/reglas.pro > build/ocr/reglas.pro
while read -r suma ruta; do
  f=$(basename "$ruta")
  case $ruta in javax/*) baja "$f" "$M/$ruta" $suma;; *) baja "$f" "$G/$ruta" $suma;; esac
  if [[ $f == *.jar ]]; then cp "$LIBS/$f" build/ocr/; continue; fi
  unzip -p "$LIBS/$f" classes.jar > "build/ocr/${f%.aar}.jar"
  # Las reglas de recorte que trae cada librería
  if unzip -l "$LIBS/$f" proguard.txt >/dev/null; then unzip -p "$LIBS/$f" proguard.txt >> build/ocr/reglas.pro; echo >> build/ocr/reglas.pro; fi
done < app/ocr/librerias.txt
# Sin estadísticas a Google: quien las manda por internet (CctBackendFactory) no entra al APK ni al manifest
zip -qd build/ocr/transport-backend-cct-2.3.3.jar '*/CctBackendFactory.class'
# Se recorta una sola vez; se rehace si cambian las librerías o las reglas
OCR="$LIBS/ocr-$(cat build/ocr/reglas.pro app/ocr/librerias.txt "$LIBS/r8.jar" | sha256sum | cut -c1-12).zip"
if [ ! -s "$OCR" ]; then
  java -cp "$LIBS/r8.jar" com.android.tools.r8.R8 --release --min-api 26 --no-data-resources --map-diagnostics info none \
    --lib "$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")" --lib "$FW" --classpath "$LIBS/collection.jar" --classpath "$LIBS/annotation-1.3.0.jar" \
    --pg-conf build/ocr/reglas.pro --output build/ocr/ocr.zip build/ocr/*.jar
  mv build/ocr/ocr.zip "$OCR"
fi
unzip -qo "$LIBS/text-recognition-16.0.1.aar" 'assets/*' -d build
unzip -p "$LIBS/text-recognition-bundled-common-17.0.0.aar" jni/arm64-v8a/libmlkit_google_ocr_pipeline.so > build/lib/arm64-v8a/libmlkit_google_ocr_pipeline.so
unzip -p "$LIBS/text-recognition-bundled-common-17.0.0.aar" third_party_licenses.txt | xz -9e > build/assets/licencias/mlkit.txt.xz

sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="mx.ultron.voz" android:versionCode="53" android:versionName="7.6">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />#' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
# -0 tflite: el modelo va sin comprimir, como lo hace Gradle
aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S build/res -A build/assets -0 tflite -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/voz/R.java
unzip -p "$LIBS/seguridad.aar" classes.jar > build/aar/seguridad.jar
"$KOTLINC/bin/kotlinc" -nowarn -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xno-call-assertions -Xno-param-assertions \
  -classpath "$FW:build/obj:build/aar/seguridad.jar:$(ls build/ocr/*.jar | tr '\n' :)" -d build/obj $(find app/src/main/java -name '*.kt')
# app/hogar/hogar.dex: TV, Bocinas, Alarmas e Internet, ya compilados
java -cp "$LIBS/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$FW" --output build/dex $(find build/obj -name '*.class') \
  app/hogar/hogar.dex build/aar/seguridad.jar "$KOTLINC/lib/kotlin-stdlib.jar" "$LIBS"/{tink,collection}.jar "$OCR"
# build/lib: el motor del cerebro local (nativo/compila.sh) y el que lee fotos. En 32 bits no corren: libnada.so solo es para que Android deje instalar ULTRON.
(cd build && zip -qj sin_firmar.apk dex/*.dex && zip -qr sin_firmar.apk lib)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ultron123 -keypass ultron123 -alias ultron -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:ultron123 --key-pass pass:ultron123 --out "${SALE:=ULTRON-Voz.apk}" build/alineado.apk
rm -f "$SALE.idsig"
apksigner verify "$SALE" && echo "APK listo: $SALE"

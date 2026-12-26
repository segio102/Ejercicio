#!/bin/bash
# Compila ULTRON-Voz.apk sin Android Studio (aapt + kotlinc + R8). Uso interno.
# Firma: KS=archivo KS_ALIAS=alias KS_CLAVE=contraseña, por variables. La contraseña nunca se escribe aquí ni se pasa como argumento.
set -e
cd "$(dirname "$0")"
FW=${FW:?ruta a android-all.jar}        # org.robolectric:android-all:14-robolectric-10818077
KOTLINC=${KOTLINC:?ruta a kotlinc/}     # kotlin-compiler-2.4.0
LIBS=${LIBS:-$HOME/.cache/ultron-libs}  # R8 y lo de cifrar las keys (se bajan solos la primera vez)
# PRUEBA=1 ./build-local.sh saca ULTRON Prueba: el mismo código con otro paquete, para instalarla junto a la normal
APP=mx.ultron.voz
if [ "$PRUEBA" = 1 ]; then APP=mx.ultron.voz.prueba; SALE=${SALE:-ULTRON-Prueba.apk}; fi
SALE=${SALE:-ULTRON-Voz.apk}

# ===== La firma de Sergio =====
# Huella de su certificado (es pública). Sin su firma no hay APK, y aquí NUNCA se hace una nueva: nadie podría actualizar sin desinstalar.
HUELLA=e888b57044c7f5efb59bd6aeb8c5e27de004d7e52bf75321e2f17e03f153d5ed
alto() { echo "ALTO: $1" >&2; exit 1; }
# Sin sus lecciones, Escuela saldría vacía
ESCUELA=modulos/escuela/index.html
for f in $ESCUELA app/src/main/assets/escuela_1.json app/src/main/assets/escuela_2.json app/src/main/assets/escuela_3.json; do [ -s "$f" ] || alto "falta $f, de Modo Escuela. Las lecciones se hacen con: python3 modulos/escuela/arma_lecciones.py"; done
[ -n "$KS" ] && [ -s "$KS" ] || alto "falta el archivo de la firma de Sergio (KS). No se hace una nueva: pídesela."
[ -n "$KS_ALIAS" ] || alto "falta KS_ALIAS, el alias de la firma."
[ -n "$KS_CLAVE" ] || alto "falta KS_CLAVE, la contraseña de la firma."
export KS_CLAVE
CERT=$(keytool -exportcert -keystore "$KS" -alias "$KS_ALIAS" -storepass:env KS_CLAVE 2>/dev/null | sha256sum | cut -d' ' -f1)
[ "$CERT" = "$HUELLA" ] || alto "esa no es la firma de Sergio, o la contraseña o el alias están mal."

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
# Solo para compilar: anotaciones que menciona la de arriba
baja jspecify.jar $M/org/jspecify/jspecify/1.0.0/jspecify-1.0.0.jar 1fad6e6be7557781e4d33729d49ae1cdc8fdda6fe477bb0cc68ce351eafdfbab

rm -rf build && mkdir -p build/gen build/obj build/res build/dex build/aar build/ocr build/assets/licencias
cp -r app/src/main/res/* build/res/; cp -r app/src/main/assets/* build/assets/; cp -r app/src/main/jniLibs build/lib
# Modo Escuela viene en el APK: su página se edita en modulos/escuela. Los JSON los hace modulos/escuela/arma_lecciones.py
mkdir -p build/assets/escuela; cp "$ESCUELA" build/assets/escuela/index.html

# ===== Leer fotos sin internet: ML Kit con el modelo adentro (Ocr.kt) =====
# app/ocr/librerias.txt: cada librería con su versión fija y su sha256; si no cuadra, no se arma
cat app/reglas.pro app/ocr/reglas.pro > build/ocr/reglas.pro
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
unzip -qo "$LIBS/text-recognition-16.0.1.aar" 'assets/*' -d build
unzip -p "$LIBS/text-recognition-bundled-common-17.0.0.aar" jni/arm64-v8a/libmlkit_google_ocr_pipeline.so > build/lib/arm64-v8a/libmlkit_google_ocr_pipeline.so
unzip -p "$LIBS/text-recognition-bundled-common-17.0.0.aar" third_party_licenses.txt | xz -9e > build/assets/licencias/mlkit.txt.xz

sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="mx.ultron.voz" android:versionCode="60" android:versionName="7.9.2">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />#' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
RES=(-S build/res)
if [ "$PRUEBA" = 1 ]; then
  # El paquete de los recursos también cambia: Canva.kt y hogar.dex los buscan por packageName (con --rename-manifest-package no los hallarían).
  # Las clases y R siguen en mx.ultron.voz, por eso aquí van con su nombre completo.
  sed -i -e 's#package="mx.ultron.voz" android:versionCode="[0-9]*" android:versionName="[^"]*"#package="'$APP'" android:versionCode="60" android:versionName="7.9.2 prueba 1"#' -e 's#android:name="\.#android:name="mx.ultron.voz.#' build/AndroidManifest.xml
  RES=(-S app/src/prueba/res -S build/res)      # sus nombres, encima de los normales
fi
sed -i 's#${applicationId}#'$APP'#g' build/AndroidManifest.xml
# -0 tflite: el modelo va sin comprimir, como lo hace Gradle
# -G: qué clases nombran el manifest y las pantallas
aapt package -f -m -J build/gen -G build/pantallas.pro --custom-package mx.ultron.voz -M build/AndroidManifest.xml "${RES[@]}" -A build/assets -0 tflite -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/voz/R.java
unzip -p "$LIBS/seguridad.aar" classes.jar > build/aar/seguridad.jar
"$KOTLINC/bin/kotlinc" -nowarn -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xno-call-assertions -Xno-param-assertions \
  -classpath "$FW:build/obj:build/aar/seguridad.jar:$LIBS/jspecify.jar:$(ls build/ocr/*.jar | tr '\n' :)" -d build/obj $(find app/src/main/java -name '*.kt')

# ===== R8: recorta, optimiza y ofusca todo junto =====
# app/hogar/hogar.dex (TV, Bocinas, Alarmas e Internet) ya viene compilado: entra tal cual, y lo que usa de ULTRON y de Kotlin se queda con su nombre
R8() { java -cp "$LIBS/r8.jar" "$@"; }
JDK=$(dirname "$(dirname "$(readlink -f "$(command -v java)")")"); STD="$KOTLINC/lib/kotlin-stdlib.jar"
(cd build/obj && zip -qr ../ultron.jar .)
R8 com.android.tools.r8.tracereferences.TraceReferences --keep-rules --lib "$JDK" --lib "$FW" --target build/ultron.jar --target "$STD" --source app/hogar/hogar.dex --output build/hogar.pro
R8 com.android.tools.r8.R8 --release --min-api 26 --no-data-resources --map-diagnostics info none --lib "$JDK" --lib "$FW" --classpath "$LIBS/annotation-1.3.0.jar" --classpath "$LIBS/jspecify.jar" \
  --pg-conf build/ocr/reglas.pro --pg-conf build/pantallas.pro --pg-conf build/hogar.pro --pg-map-output build/mapa.txt --output build/dex \
  build/ultron.jar build/aar/seguridad.jar "$STD" "$LIBS"/{tink,collection}.jar build/ocr/*.jar
# build/mapa.txt traduce los errores del APK. No va al repo: quien lo tenga deshace la ofuscación.
#   java -cp r8.jar com.android.tools.r8.retrace.Retrace mapa.txt error.txt
cp app/hogar/hogar.dex "build/dex/classes$(($(ls build/dex/*.dex | wc -l) + 1)).dex"
# build/lib: el motor del cerebro local (nativo/compila.sh) y el que lee fotos. En 32 bits no corren: libnada.so solo es para que Android deje instalar ULTRON.
(cd build && zip -qj sin_firmar.apk dex/*.dex && zip -qr sin_firmar.apk lib)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
# v2 y v3: con minSdk 26 la v1 no se usa
rm -f "$SALE"
apksigner sign --ks "$KS" --ks-key-alias "$KS_ALIAS" --ks-pass env:KS_CLAVE --key-pass env:KS_CLAVE --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --out build/firmado.apk build/alineado.apk
rm -f build/firmado.apk.idsig
SALIO=$(apksigner verify --print-certs build/firmado.apk 2>/dev/null | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
[ "$SALIO" = "$HUELLA" ] || { rm -f build/firmado.apk; alto "el APK no salió con la firma de Sergio. Se borró."; }
if aapt dump badging build/firmado.apk | grep -q '^application-debuggable'; then rm -f build/firmado.apk; alto "el APK salió en modo de pruebas (debuggable). Se borró."; fi
# Que nunca salga una por la otra
aapt dump badging build/firmado.apk | grep -q "^package: name='$APP' " || { rm -f build/firmado.apk; alto "el APK no salió como $APP. Se borró."; }
mv build/firmado.apk "$SALE"
echo "APK listo: $SALE"

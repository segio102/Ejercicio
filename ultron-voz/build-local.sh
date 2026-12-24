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
baja() { [ -s "$LIBS/$1" ] || { curl -fsSL --retry 3 -o "$LIBS/$1.tmp" "$2" && mv "$LIBS/$1.tmp" "$LIBS/$1"; }; }
baja r8.jar $G/com/android/tools/r8/9.7.0-alpha04/r8-9.7.0-alpha04.jar
# EncryptedSharedPreferences (las keys van cifradas) y lo que ocupa
baja seguridad.aar $G/androidx/security/security-crypto/1.1.0/security-crypto-1.1.0.aar
baja tink.jar $M/com/google/crypto/tink/tink-android/1.8.0/tink-android-1.8.0.jar
baja collection.jar $G/androidx/collection/collection-jvm/1.4.2/collection-jvm-1.4.2.jar

rm -rf build && mkdir -p build/gen build/obj build/res build/dex build/aar
cp -r app/src/main/res/* build/res/
sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="mx.ultron.voz" android:versionCode="51" android:versionName="7.4.1">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />#' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S build/res -A app/src/main/assets -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/voz/R.java
unzip -p "$LIBS/seguridad.aar" classes.jar > build/aar/seguridad.jar
"$KOTLINC/bin/kotlinc" -nowarn -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xno-call-assertions -Xno-param-assertions \
  -classpath "$FW:build/obj:build/aar/seguridad.jar" -d build/obj $(find app/src/main/java -name '*.kt')
# app/hogar/hogar.dex: TV, Bocinas, Alarmas e Internet, ya compilados
java -cp "$LIBS/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$FW" --output build/dex $(find build/obj -name '*.class') \
  app/hogar/hogar.dex build/aar/seguridad.jar "$KOTLINC/lib/kotlin-stdlib.jar" "$LIBS"/{tink,collection}.jar
# El motor del cerebro local (nativo/compila.sh). En 32 bits no corre: libnada.so solo es para que Android deje instalar ULTRON.
cp -r app/src/main/jniLibs build/lib
(cd build && zip -qj sin_firmar.apk dex/*.dex && zip -qr sin_firmar.apk lib)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ultron123 -keypass ultron123 -alias ultron -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:ultron123 --key-pass pass:ultron123 --out "${SALE:=ULTRON-Voz.apk}" build/alineado.apk
rm -f "$SALE.idsig"
apksigner verify "$SALE" && echo "APK listo: $SALE"

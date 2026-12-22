#!/bin/bash
# Compila ULTRON-Voz.apk sin Android Studio (aapt + kotlinc + d8). Uso interno.
set -e
cd "$(dirname "$0")"
FW=${FW:?ruta a android-all.jar}        # org.robolectric:android-all:14-robolectric-10818077
KOTLINC=${KOTLINC:?ruta a kotlinc/}     # kotlin-compiler-2.4.0
KS=${KS:-$HOME/.ultron.keystore}
LIBS=${LIBS:-$HOME/.cache/ultron-libs}  # el motor del cerebro y d8 (se bajan solos la primera vez)
ABIS=${ABIS:-arm64-v8a}                 # para probar en emulador: "arm64-v8a x86_64"

# ===== Librerías: LiteRT-LM (Google) y lo que ocupa =====
G=https://dl.google.com/dl/android/maven2; M=https://maven-central.storage-download.googleapis.com/maven2
mkdir -p "$LIBS"
baja() { [ -s "$LIBS/$1" ] || { curl -fsSL --retry 3 -o "$LIBS/$1.tmp" "$2" && mv "$LIBS/$1.tmp" "$LIBS/$1"; }; }
baja r8.jar $G/com/android/tools/r8/9.7.0-alpha04/r8-9.7.0-alpha04.jar
baja litertlm.aar $G/com/google/ai/edge/litertlm/litertlm-android/0.21.0/litertlm-android-0.21.0.aar
baja litert.aar $G/com/google/ai/edge/litert/litert-ynnpack/2.5.0/litert-ynnpack-2.5.0.aar
baja litert-api.aar $G/com/google/ai/edge/litert/litert-api/2.5.0/litert-api-2.5.0.aar
baja gson.jar $M/com/google/code/gson/gson/2.14.0/gson-2.14.0.jar
baja reflect.jar $M/org/jetbrains/kotlin/kotlin-reflect/2.4.0/kotlin-reflect-2.4.0.jar
baja coroutines.jar $M/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.11.0/kotlinx-coroutines-core-jvm-1.11.0.jar
baja coroutines-android.jar $M/org/jetbrains/kotlinx/kotlinx-coroutines-android/1.11.0/kotlinx-coroutines-android-1.11.0.jar
# EncryptedSharedPreferences (la key de Groq va cifrada) y lo que ocupa
baja seguridad.aar $G/androidx/security/security-crypto/1.1.0/security-crypto-1.1.0.aar
baja tink.jar $M/com/google/crypto/tink/tink-android/1.8.0/tink-android-1.8.0.jar
baja collection.jar $G/androidx/collection/collection-jvm/1.4.2/collection-jvm-1.4.2.jar

rm -rf build && mkdir -p build/gen build/obj build/res build/dex build/lib build/aar
cp -r app/src/main/res/* build/res/
python3 - <<'PY'
from PIL import Image; import os
im=Image.open('app/src/main/res/mipmap-xxxhdpi/ic_launcher.png')
for d,n in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144)]:
    os.makedirs(f'build/res/mipmap-{d}',exist_ok=True); im.resize((n,n),Image.LANCZOS).save(f'build/res/mipmap-{d}/ic_launcher.png')
PY
sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="mx.ultron.voz" android:versionCode="33" android:versionName="6.1">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />#' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S build/res -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/voz/R.java
unzip -p "$LIBS/litertlm.aar" classes.jar > build/aar/litertlm.jar
unzip -p "$LIBS/seguridad.aar" classes.jar > build/aar/seguridad.jar
"$KOTLINC/bin/kotlinc" -nowarn -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xno-call-assertions -Xno-param-assertions \
  -classpath "$FW:build/obj:build/aar/litertlm.jar:build/aar/seguridad.jar" -d build/obj $(find app/src/main/java -name '*.kt')
java -cp "$LIBS/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$FW" --output build/dex $(find build/obj -name '*.class') \
  build/aar/{litertlm,seguridad}.jar "$KOTLINC/lib/kotlin-stdlib.jar" "$LIBS"/{gson,reflect,coroutines,coroutines-android,tink,collection}.jar
# Librerías nativas. En 32 bits el cerebro no corre, pero sin una carpeta v7a Android ni dejaría instalar la app.
for a in $ABIS; do
  mkdir -p build/lib/$a
  unzip -qjo "$LIBS/litertlm.aar" "jni/$a/*.so" -d build/lib/$a; unzip -qjo "$LIBS/litert.aar" "jni/$a/*.so" -d build/lib/$a
done
mkdir -p build/lib/armeabi-v7a && unzip -qjo "$LIBS/litert-api.aar" "jni/armeabi-v7a/*.so" -d build/lib/armeabi-v7a
(cd build && zip -qj sin_firmar.apk dex/*.dex && zip -qr sin_firmar.apk lib)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ultron123 -keypass ultron123 -alias ultron -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:ultron123 --key-pass pass:ultron123 --out "${SALE:=ULTRON-Voz.apk}" build/alineado.apk
rm -f "$SALE.idsig"
apksigner verify "$SALE" && echo "APK listo: $SALE"

#!/bin/bash
# Compila ULTRON-Voz.apk sin Android Studio (aapt + kotlinc + dx). Uso interno.
set -e
cd "$(dirname "$0")"
FW=${FW:?ruta a android-all.jar}        # org.robolectric:android-all:14-robolectric-10818077
KOTLINC=${KOTLINC:?ruta a kotlinc/}     # kotlin-compiler-2.0.21
KS=${KS:-$HOME/.ultron.keystore}
rm -rf build && mkdir -p build/gen build/obj build/res build/std
cp -r app/src/main/res/* build/res/
python3 - <<'PY'
from PIL import Image; import os
im=Image.open('app/src/main/res/mipmap-xxxhdpi/ic_launcher.png')
for d,n in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144)]:
    os.makedirs(f'build/res/mipmap-{d}',exist_ok=True); im.resize((n,n),Image.LANCZOS).save(f'build/res/mipmap-{d}/ic_launcher.png')
PY
sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="mx.ultron.voz" android:versionCode="21" android:versionName="5.6.1">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />#' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S build/res -I "$FW" -F build/sin_firmar.apk
javac -nowarn --release 8 -classpath "$FW" -d build/obj build/gen/mx/ultron/voz/R.java
"$KOTLINC/bin/kotlinc" -nowarn -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xno-call-assertions -Xno-param-assertions \
  -classpath "$FW:build/obj" -d build/obj $(find app/src/main/java -name '*.kt')
(cd build/std && unzip -q -o "$KOTLINC/lib/kotlin-stdlib.jar" -x 'META-INF/*' && find . -name 'module-info.class' -delete)
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/obj build/std
(cd build && aapt add sin_firmar.apk classes.dex >/dev/null)
zipalign -f 4 build/sin_firmar.apk build/alineado.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ultron123 -keypass ultron123 -alias ultron -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ULTRON" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:ultron123 --key-pass pass:ultron123 --out ULTRON-Voz.apk build/alineado.apk
rm -f ULTRON-Voz.apk.idsig
apksigner verify ULTRON-Voz.apk && echo "APK listo: $(pwd)/ULTRON-Voz.apk"

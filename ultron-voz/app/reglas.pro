# Recorte y ofuscación del APK (R8). A esto build-local.sh le suma: lo del manifest y las pantallas XML (aapt),
# lo que ocupa hogar.dex, app/ocr/reglas.pro y las reglas de cada librería.
# Regla: solo se deja con su nombre lo que alguien busca POR su nombre.
-repackageclasses u
-allowaccessmodification
-keepattributes RuntimeVisible*Annotation*,AnnotationDefault,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute U

# Fuera los logs de desarrollo. Quedan i, w y e: nunca llevan keys ni lo que dices.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

# Cerebro local: libcerebro7b*.so busca Java_mx_ultron_voz_Llama_* y llama a leyendo() y trozo()
-keep class mx.ultron.voz.Llama { native <methods>; }
-keep interface mx.ultron.voz.Llama$Oye { *; }
-keepclassmembers class * implements mx.ultron.voz.Llama$Oye {
    public void leyendo(int, int);
    public void trozo(byte[]);
}
-keepclasseswithmembernames class * { native <methods>; }

# Modo Entrenador y Modo Escuela: la página llama a UltronApp.<método>
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

# res/drawable/tarjeta.xml lo crea por su nombre
-keep class mx.ultron.voz.PlacaTarjeta { <init>(); }

# valueOf("POST") y lo que se guarda por el nombre del enum
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class * implements android.os.Parcelable { public static final ** CREATOR; }

# Keys cifradas: Tink lee sus campos por reflexión (también viene en su propio jar)
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**

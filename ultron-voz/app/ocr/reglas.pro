# Recorte de ML Kit (solo sus librerías, no el código de ULTRON). Las reglas propias de cada librería salen de su .aar
-dontobfuscate
-dontoptimize
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
# Lo que usa Ocr.kt
-keep class com.google.mlkit.vision.text.TextRecognition { public *; }
-keep class com.google.mlkit.vision.text.TextRecognizer { public *; }
-keep class com.google.mlkit.vision.text.Text { public *; }
-keep class com.google.mlkit.vision.text.Text$* { public *; }
-keep class com.google.mlkit.vision.text.latin.** { public *; }
-keep class com.google.mlkit.vision.common.InputImage { public *** fromBitmap(...); }
-keep class com.google.mlkit.common.sdkinternal.MlKitContext { public *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { public *; }
-keep class com.google.android.gms.tasks.Tasks { public *; }
-keep class com.google.android.gms.tasks.Task { public *; }
# No vienen y no se usan aquí: ventanas de error e iconos de Play Services. Lo que falte de más, truena al compilar.
-dontwarn androidx.fragment.app.**
-dontwarn androidx.versionedparcelable.CustomVersionedParcelable
-dontwarn com.google.android.gms.base.R$*
-dontwarn com.google.android.gms.common.R$*
-dontwarn kotlin.jvm.internal.**

# ML Kit (leer fotos): lo que se busca por su nombre. Las reglas propias de cada librería salen de su .aar
-keep class * implements com.google.firebase.components.ComponentRegistrar { public *; }
# Lo carga el motor por texto (DynamiteModule)
-keep class com.google.mlkit.vision.text.bundled.common.BundledTextRecognizerCreator { public *; }
-keep class com.google.android.gms.dynamite.descriptors.** { public *; }
# libmlkit_google_ocr_pipeline.so llama a sus métodos por nombre
-keep class com.google.android.libraries.vision.visionkit.pipeline.alt.NativePipelineImpl { *; }
-keep class com.google.android.libraries.vision.visionkit.pipeline.AndroidAssetUtil { *; }
# No vienen y no se usan aquí: ventanas de error e iconos de Play Services. Lo que falte de más, truena al compilar.
-dontwarn androidx.fragment.app.**
-dontwarn androidx.versionedparcelable.CustomVersionedParcelable
-dontwarn com.google.android.gms.base.R$*
-dontwarn com.google.android.gms.common.R$*

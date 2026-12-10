-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class app.dipash.pipstudio.**$$serializer { *; }
-keepclassmembers class app.dipash.pipstudio.** { *** Companion; }
-keepclasseswithmembers class app.dipash.pipstudio.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# MediaPipe LLM inference (JNI and protobuf-lite reflection)
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**
-dontwarn javax.annotation.**

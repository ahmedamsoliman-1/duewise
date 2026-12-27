# Keep the serialized wire contract and generated serializers when R8 shrinks release builds.
-keep class com.duewise.app.data.model.** { *; }
-keepclasseswithmembers class com.duewise.app.data.model.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.duewise.app.data.model.**$$serializer { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-dontnote kotlinx.serialization.**
-dontnote okhttp3.**
-dontnote okio.**

# Tink (androidx.security) references compile-only Error Prone annotations.
-dontwarn com.google.errorprone.annotations.**

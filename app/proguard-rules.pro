# Shiori ProGuard / R8 Rules

# Lyricon (Status bar lyrics provider)
-keep class io.github.proify.lyricon.** { *; }
-dontwarn io.github.proify.lyricon.**

# TagLib JNI
-keep class com.kyant.taglib.** { *; }

# libPhonograph
-keep class uk.akane.libphonograph.** { *; }
-dontwarn uk.akane.libphonograph.**

# Media3 FFmpeg decoder extension
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn androidx.media3.decoder.ffmpeg.**

# Overscroll module
-keep class com.cormor.overscroll.core.OverScrollKt { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.asahi.shiori.**$$serializer { *; }
-keepclassmembers class com.asahi.shiori.** {
    *** Companion;
}
-keepclasseswithmembers class com.asahi.shiori.** {
    kotlinx.serialization.KSerializer serializer(...);
}

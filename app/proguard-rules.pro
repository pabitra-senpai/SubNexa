# JNI entry points must keep their native method names and classes.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.subnexa.engine.whisper.** { *; }

# Room generated implementations and entities.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# Hilt / Dagger generated code.
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# kotlinx.serialization serializers are generated reflectively.
-keep class kotlinx.serialization.json.** { *; }
-keep class com.subnexa.app.data.**$$serializer { *; }
-keepclassmembers class **$$serializer { *; }
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions

# Media3 and Compose.
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }
-dontwarn androidx.compose.**
-keep class com.subnexa.app.core.designsystem.** { *; }

# Debug information for readable crash reports without uploading anything.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

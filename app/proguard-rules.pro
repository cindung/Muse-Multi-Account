# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.masdien.musemulti.android.data.**$$serializer { *; }
-keepclassmembers class com.masdien.musemulti.android.data.** { *** Companion; }

# Compile-time ErrorProne annotations referenced by Tink
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi

# Keep background Worker & Foreground Service instantiated via reflection
-keep class com.masdien.musemulti.android.data.DiscussionNotifyWorker { *; }
-keep class com.masdien.musemulti.android.data.OAuthKeepAliveService { *; }

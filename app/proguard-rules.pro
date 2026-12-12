# Preserve JNI native methods and signatures
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# TDLib (Client, TdApi, and all TdApi$* nested classes/fields/callbacks)
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-keep class org.drinkless.tdlib.TdApi$* { *; }
-keepclassmembers class org.drinkless.tdlib.TdApi$* { *; }
-dontwarn org.drinkless.tdlib.**

# AndroidX Media3 (ExoPlayer, DataSource, UI)
-keep class androidx.media3.** { *; }
-keepclassmembers class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Google Tink & AndroidX DataStore
-keep class com.google.crypto.tink.** { *; }
-keepclassmembers class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# Jetpack Compose Runtime
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.runtime.**

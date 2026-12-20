# R8 obfuscation & class repackaging
-repackageclasses
-allowaccessmodification
-keepattributes Signature,InnerClasses,EnclosingMethod

# Strip verbose/debug/info/warning logs from release bytecode
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# Preserve JNI native methods, signatures & runtime integrity guard
-keep class com.nyxplayer.app.security.NativeSecretsProvider {
    native <methods>;
}
-keep class com.nyxplayer.app.security.SecurityGuard {
    *;
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# TDLib (Client, TdApi, and all TdApi$* nested classes/fields/callbacks)
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-keep class org.drinkless.tdlib.TdApi$* { *; }
-keepclassmembers class org.drinkless.tdlib.TdApi$* { *; }
-dontwarn org.drinkless.tdlib.**

# AndroidX Media3 (ExoPlayer, DataSource, UI) & NextLib FFmpeg extension
-keep class androidx.media3.** { *; }
-keepclassmembers class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keepclassmembers class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn io.github.anilbeesetti.nextlib.**

# Kotlinx Coroutines & OkHttp
-keepnames class kotlinx.coroutines.** { *; }
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Google Tink & AndroidX DataStore
-keep class com.google.crypto.tink.** { *; }
-keepclassmembers class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# Jetpack Compose Runtime
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.runtime.**

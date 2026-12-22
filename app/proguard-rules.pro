# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve line numbers and file names for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room Database (entities, DAOs, and generated database implementation)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# AndroidX Media3 (ExoPlayer, MediaSession, and extractors)
-keepclassmembers class androidx.media3.** {
    public <init>(...);
}
-keep class * extends androidx.media3.session.MediaSessionService { *; }
-dontwarn androidx.media3.**

# Discord Social SDK JNI bridge (native methods & callback entry points)
-keep class com.example.discord.DiscordSocialNativeBridge {
    native <methods>;
    public static *;
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# Jetpack DataStore Preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Coil image loader
-dontwarn coil.**

# Mozilla Rhino (interpreted JS sandbox)
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**

# WorkManager workers
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

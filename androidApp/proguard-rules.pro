-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.ktor.util.debug.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

-keep class io.ktor.client.engine.okhttp.OkHttpEngineContainer { *; }
-keepnames class io.ktor.** { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }


-keep class id.my.aurely.app.playback.PlaybackService { *; }
-keep class id.my.aurely.app.download.** { *; }

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-dontwarn coil3.**

-keep class com.atilika.kuromoji.** { *; }

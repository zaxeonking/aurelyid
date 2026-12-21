# Aturan R8 untuk build "preview". Belum diuji di perangkat: bila crash ClassNotFound/NoSuchMethod, bangun ulang
# dengan -PMINIFY=false lalu kirim logcat/stack trace.

# Pustaka JVM-only yang dirujuk tapi tidak ada di Android.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.ktor.util.debug.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Ktor + OkHttp memakai ServiceLoader/refleksi untuk engine.
-keep class io.ktor.client.engine.okhttp.OkHttpEngineContainer { *; }
-keepnames class io.ktor.** { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }

# SQLDelight: kelas yang dibuat dipanggil langsung (bukan refleksi), jadi R8 bebas membuang yang tak terpakai.
# Bila crash "no such table" / ClassNotFound di database: kembalikan dua baris keep lama
#   -keep class app.cash.sqldelight.** { *; }   -keep class com.musicverse.shared.db.** { *; }

# Pemutar: Media3 membawa aturan konsumen sendiri; layanan/receiver dipanggil dari manifest.
-keep class com.musicverse.app.playback.PlaybackService { *; }
-keep class com.musicverse.app.download.** { *; }

# Jejak stack yang terbaca.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Coil 3: fetcher jaringan + decoder GIF didaftarkan eksplisit di MusicVerseApp.newImageLoader, jadi tidak perlu keep penuh.
# Bila sampul/foto tidak muncul di build release: kembalikan `-keep class coil3.** { *; }`.
-dontwarn coil3.**

# Kuromoji memuat kamus lewat nama kelas.
-keep class com.atilika.kuromoji.** { *; }

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.google.services)
}

// Fase 9.2 (D9-4 a): host CADANGAN pihak ketiga hanya lewat konfigurasi build, bukan di kode. Urutan sumber:
// properti Gradle (-PNEXA_BASE_URL=...), variabel lingkungan (CI), lalu local.properties (tidak masuk Git).
// Kosong = klien nexadev mengembalikan MvError.Unsupported. URL ini ikut masuk ke APK: BUKAN rahasia, jangan isi
// dengan kunci/token. Hanya https:// tanpa spasi, tanda kutip, atau garis miring terbalik (aman sebagai literal Java).
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }

fun buildConfigValue(name: String): String? =
    (
        providers.gradleProperty(name).orNull
            ?: providers.environmentVariable(name).orNull
            ?: localProperties.getProperty(name)
    )?.trim()?.takeIf { it.isNotEmpty() }

val nexaBaseUrl: String = buildConfigValue("NEXA_BASE_URL").orEmpty()
if (nexaBaseUrl.isNotEmpty() && !Regex("""https://[^\s"\\]+""").matches(nexaBaseUrl)) {
    throw GradleException("NEXA_BASE_URL harus URL https:// tanpa spasi, tanda kutip, atau garis miring terbalik")
}

// Fase 9.5d (D9-4): host backend audio cadangan kyzz, sama aturannya dengan NEXA_BASE_URL (https, kosong = nonaktif).
val kyzzBaseUrl: String = buildConfigValue("KYZZ_BASE_URL").orEmpty()
if (kyzzBaseUrl.isNotEmpty() && !Regex("""https://[^\s"\\]+""").matches(kyzzBaseUrl)) {
    throw GradleException("KYZZ_BASE_URL harus URL https:// tanpa spasi, tanda kutip, atau garis miring terbalik")
}

// Bagikan playlist tanpa akun (Supabase): URL proyek + kunci PUBLIK. Kunci rahasia/service_role ditolak di sini supaya
// tidak sengaja ikut masuk ke APK. Kosong = fitur bagikan mengembalikan MvError.Unsupported.
val supabaseShareUrl: String = buildConfigValue("SUPABASE_SHARE_URL").orEmpty()
if (supabaseShareUrl.isNotEmpty() && !Regex("""https://[A-Za-z0-9.-]+\.supabase\.co""").matches(supabaseShareUrl)) {
    throw GradleException("SUPABASE_SHARE_URL harus berbentuk https://<proyek>.supabase.co (tanpa garis miring penutup)")
}
val supabaseShareKey: String = buildConfigValue("SUPABASE_SHARE_KEY").orEmpty()
if (supabaseShareKey.isNotEmpty() && !Regex("sb_publishable_[0-9A-Za-z_-]{20,}").matches(supabaseShareKey)) {
    throw GradleException("SUPABASE_SHARE_KEY harus kunci PUBLIK berawalan sb_publishable_ (jangan kunci rahasia atau service_role)")
}

// Worker R2 (backup + hapus total data akun). Kosong = langkah hapus data R2 dilewati (Worker belum di-deploy).
val backupApiUrl: String = buildConfigValue("BACKUP_API_URL").orEmpty().trimEnd('/')
if (backupApiUrl.isNotEmpty() && !Regex("""https://[^\s"\\]+""").matches(backupApiUrl)) {
    throw GradleException("BACKUP_API_URL harus berbentuk https://... (alamat Worker R2)")
}

// Worker Listen Together (`cloudflare/together`, nama "musicverse-together"). Kosong = fitur Dengar bareng tidak aktif.
val togetherApiUrl: String = buildConfigValue("TOGETHER_API_URL").orEmpty().trimEnd('/')
if (togetherApiUrl.isNotEmpty() && !Regex("""https://[^\s"\\?#]+""").matches(togetherApiUrl)) {
    throw GradleException("TOGETHER_API_URL harus berbentuk https://... (alamat Worker musicverse-together, tanpa ? atau #)")
}

// Supabase Account (login) terpisah dari proyek Guest/Share. Keduanya hanya memakai publishable key.
val supabaseAccountUrl: String = buildConfigValue("SUPABASE_ACCOUNT_URL").orEmpty()
if (supabaseAccountUrl.isNotEmpty() && !Regex("""https://[A-Za-z0-9.-]+\.supabase\.co""").matches(supabaseAccountUrl)) {
    throw GradleException("SUPABASE_ACCOUNT_URL harus berbentuk https://<proyek>.supabase.co")
}
val supabaseAccountKey: String = buildConfigValue("SUPABASE_ACCOUNT_KEY").orEmpty()
if (supabaseAccountKey.isNotEmpty() && !Regex("sb_publishable_[0-9A-Za-z_-]{20,}").matches(supabaseAccountKey)) {
    throw GradleException("SUPABASE_ACCOUNT_KEY harus kunci PUBLIK sb_publishable_ (jangan secret/service_role)")
}

// Fase 9.5 (D9-4): hash persisted-query API partner Spotify tidak ditanam di kode. Kosong = jalur partner dilewati.
fun hashConfigValue(name: String): String {
    val value = buildConfigValue(name).orEmpty()
    if (value.isNotEmpty() && !Regex("[0-9a-f]{64}").matches(value)) {
        throw GradleException("$name harus 64 karakter heksadesimal huruf kecil")
    }
    return value
}

val spotifyFetchPlaylistHash: String = hashConfigValue("SPOTIFY_FETCH_PLAYLIST_HASH")
val spotifyQueryPlaylistHash: String = hashConfigValue("SPOTIFY_QUERY_PLAYLIST_HASH")

// Fase 9.5c (D9-4): kunci `key=` youtubei tidak ditanam di kode. Kosong = pencarian/lirik YouTube dan saran YouTube
// Music mengembalikan MvError.Unsupported (pengambilan stream tidak butuh kunci). Kunci API Google berbentuk
// "AIza" + 35 karakter [0-9A-Za-z_-]; kunci ikut masuk ke APK, jadi BUKAN rahasia: jangan isi dengan token akun.
fun apiKeyConfigValue(name: String): String {
    val value = buildConfigValue(name).orEmpty()
    if (value.isNotEmpty() && !Regex("AIza[0-9A-Za-z_-]{35}").matches(value)) {
        throw GradleException("$name harus kunci API berbentuk AIza diikuti 35 karakter [0-9A-Za-z_-]")
    }
    return value
}

val ytmApiKey: String = apiKeyConfigValue("YTM_API_KEY")
val ytmSuggestApiKey: String = apiKeyConfigValue("YTM_SUGGEST_API_KEY")

android {
    namespace = "com.musicverse.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // App baru Aurely (terpisah dari com.musicverse.app). namespace kode sengaja tidak diubah.
        applicationId = "id.my.aurely.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // CI (apk.yml) mengisi dari berkas VERSION; build lokal tetap 1 / 0.0.1. Skala versionCode sama dengan legacy
        // ((maj*100+min)*100+pat)*100+rev) supaya APK native bisa menimpa APK legacy (versionCode legacy 0.5.54.7 = 505407).
        versionCode = buildConfigValue("MV_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = buildConfigValue("MV_VERSION_NAME") ?: "0.0.1"
        buildConfigField("String", "NEXA_BASE_URL", "\"$nexaBaseUrl\"")
        buildConfigField("String", "SPOTIFY_FETCH_PLAYLIST_HASH", "\"$spotifyFetchPlaylistHash\"")
        buildConfigField("String", "SPOTIFY_QUERY_PLAYLIST_HASH", "\"$spotifyQueryPlaylistHash\"")
        buildConfigField("String", "YTM_API_KEY", "\"$ytmApiKey\"")
        buildConfigField("String", "YTM_SUGGEST_API_KEY", "\"$ytmSuggestApiKey\"")
        buildConfigField("String", "KYZZ_BASE_URL", "\"$kyzzBaseUrl\"")
        buildConfigField("String", "SUPABASE_SHARE_URL", "\"$supabaseShareUrl\"")
        buildConfigField("String", "SUPABASE_SHARE_KEY", "\"$supabaseShareKey\"")
        buildConfigField("String", "BACKUP_API_URL", "\"$backupApiUrl\"")
        buildConfigField("String", "TOGETHER_API_URL", "\"$togetherApiUrl\"")
        buildConfigField("String", "SUPABASE_ACCOUNT_URL", "\"$supabaseAccountUrl\"")
        buildConfigField("String", "SUPABASE_ACCOUNT_KEY", "\"$supabaseAccountKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            // Build debug terpasang berdampingan dengan APK legacy (Fase 31: jalan paralel).
            applicationIdSuffix = ".dev"
        }
        release {
            // Sama dengan build "preview" yang terbukti ringan: R8 + pengecilan resource. Matikan hanya bila R8 membuat crash: -PMINIFY=false.
            val minify = buildConfigValue("MINIFY") != "false"
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Build uji untuk dipasang: pengoptimalan release (Compose jauh lebih cepat dari debug), tanda tangan debug,
        // id aplikasi .dev (berdampingan dengan APK legacy). R8 bisa dimatikan: -PMINIFY=false bila ada crash R8.
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".dev"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            val minify = buildConfigValue("MINIFY") != "false"
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.kuromoji.ipadic) // romaji lirik Jepang
    implementation(project(":shared"))
    implementation(libs.kotlinx.serialization.json) // FirestoreShareBackend membaca/menulis JSON lagu (di shared hanya `implementation`, tidak terlihat di sini)
    implementation(libs.androidx.activity.compose)
    // MainActivity uses registerForActivityResult; pin Fragment >= 1.3.0 to satisfy Activity Result contract.
    implementation(libs.androidx.fragment.ktx)
    // Firebase project lock: aurely-id only. Auth + Firestore are the account backend.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging) // Push FCM (push/PushRegistrar, MvMessagingService); versi dari BoM
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.profileinstaller) // Baseline Profile (baseline-prof.txt) dikompilasi AOT saat dipasang
    implementation(libs.androidx.work.runtime) // Fase 16.7: penjaga foreground unduhan
    implementation(libs.kotlinx.coroutines.android) // Dispatchers.Main di Android
    implementation(libs.coil.compose) // Fase 21.4b (D21-15): pemuat gambar jaringan untuk sampul
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif) // Foto profil bergerak (GIF / WebP animasi)
    implementation(libs.camera.core) // Pemindai QR Listen Together: kamera (pratinjau + analisis bingkai), tanpa layanan eksternal
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core) // QR undangan Listen Together, dibuat lokal tanpa layanan eksternal
    implementation(libs.androidx.media3.exoplayer) // Sampul bergerak: pemutar video berulang tanpa suara
    implementation(libs.androidx.media3.datasource.okhttp) // Video sampul/mode Video lewat OkHttp (sama dengan mesin audio)
    implementation(libs.androidx.media3.exoplayer.hls) // Video sampul Apple Music berbentuk HLS (.m3u8)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.material3)
}

composeCompiler {
    // Info posisi sumber hanya berguna untuk debugging; di APK rilis cuma menambah kerja tiap komposisi.
    includeSourceInformation.set(gradle.startParameter.taskNames.none { it.contains("Release", true) || it.contains("Preview", true) })
    // Daftar tipe yang dianggap stabil (List/Map/model :shared): kurangi rekomposisi yang sia-sia.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_compiler_config.conf"))
}

// Dua jar Kuromoji membawa berkas META-INF bernama sama.
android {
    packaging {
        resources.excludes += setOf("META-INF/CONTRIBUTORS.md", "META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }
}

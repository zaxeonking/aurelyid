import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.google.services)
}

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

val kyzzBaseUrl: String = buildConfigValue("KYZZ_BASE_URL").orEmpty()
if (kyzzBaseUrl.isNotEmpty() && !Regex("""https://[^\s"\\]+""").matches(kyzzBaseUrl)) {
    throw GradleException("KYZZ_BASE_URL harus URL https:// tanpa spasi, tanda kutip, atau garis miring terbalik")
}

val backupApiUrl: String = buildConfigValue("BACKUP_API_URL").orEmpty().trimEnd('/')
if (backupApiUrl.isNotEmpty() && !Regex("""https://[^\s"\\]+""").matches(backupApiUrl)) {
    throw GradleException("BACKUP_API_URL harus berbentuk https://... (alamat Worker R2)")
}

val togetherApiUrl: String = buildConfigValue("TOGETHER_API_URL").orEmpty().trimEnd('/')
if (togetherApiUrl.isNotEmpty() && !Regex("""https://[^\s"\\?#]+""").matches(togetherApiUrl)) {
    throw GradleException("TOGETHER_API_URL harus berbentuk https://... (alamat Worker aurely-together, tanpa ? atau #)")
}

fun hashConfigValue(name: String): String {
    val value = buildConfigValue(name).orEmpty()
    if (value.isNotEmpty() && !Regex("[0-9a-f]{64}").matches(value)) {
        throw GradleException("$name harus 64 karakter heksadesimal huruf kecil")
    }
    return value
}

val spotifyFetchPlaylistHash: String = hashConfigValue("SPOTIFY_FETCH_PLAYLIST_HASH")
val spotifyQueryPlaylistHash: String = hashConfigValue("SPOTIFY_QUERY_PLAYLIST_HASH")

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
    namespace = "id.my.aurely.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "id.my.aurely.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = buildConfigValue("MV_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = buildConfigValue("MV_VERSION_NAME") ?: "0.0.1"
        buildConfigField("String", "NEXA_BASE_URL", "\"$nexaBaseUrl\"")
        buildConfigField("String", "SPOTIFY_FETCH_PLAYLIST_HASH", "\"$spotifyFetchPlaylistHash\"")
        buildConfigField("String", "SPOTIFY_QUERY_PLAYLIST_HASH", "\"$spotifyQueryPlaylistHash\"")
        buildConfigField("String", "YTM_API_KEY", "\"$ytmApiKey\"")
        buildConfigField("String", "YTM_SUGGEST_API_KEY", "\"$ytmSuggestApiKey\"")
        buildConfigField("String", "KYZZ_BASE_URL", "\"$kyzzBaseUrl\"")
        buildConfigField("String", "BACKUP_API_URL", "\"$backupApiUrl\"")
        buildConfigField("String", "TOGETHER_API_URL", "\"$togetherApiUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
        }
        release {
            val minify = buildConfigValue("MINIFY") != "false"
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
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
    implementation(libs.kuromoji.ipadic)
    implementation(project(":shared"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.material3)
}

composeCompiler {
    includeSourceInformation.set(gradle.startParameter.taskNames.none { it.contains("Release", true) || it.contains("Preview", true) })
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_compiler_config.conf"))
}

android {
    packaging {
        resources.excludes += setOf("META-INF/CONTRIBUTORS.md", "META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }
}

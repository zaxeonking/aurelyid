plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.sqldelight)
}

kotlin {
    androidLibrary {
        namespace = "com.musicverse.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        // Menjalankan commonTest di JVM host (tanpa emulator). Nama API ini [I]; lihat 06-foundation.md.
        withHostTest { }
    }

    // iOS dan desktop ditunda (keputusan pemilik, 04 §10). commonMain WAJIB bebas tipe Android.
    sourceSets {
        commonMain.dependencies {
            // api: CoroutineDispatcher muncul di antarmuka publik (AppDispatchers).
            api(libs.kotlinx.coroutines.core)
            // Fase 8: pembaca JSON defensif (JsonElement). Tanpa plugin @Serializable; lihat 08 §3.
            implementation(libs.kotlinx.serialization.json)
            // Fase 9 (D9-3 b): Ktor langsung. HttpClient muncul di antarmuka publik (createApiHttpClient), jadi api.
            api(libs.ktor.client.core)
            // Fase 10 (D10-1 = SQLDelight): api karena MusicVerseDb (turunan Transacter) muncul di antarmuka publik
            // (LegacyImportWriter, SqlKeyValueStore). Driver per platform di source set masing-masing.
            api(libs.sqldelight.runtime)
            // Flow dari kueri (asFlow) untuk repository yang dipantau UI.
            implementation(libs.sqldelight.coroutines)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.sqldelight.android.driver)
            // Fase 12 (D12-1): mesin audio Android. Dipakai androidMain saja; commonMain tetap bebas tipe Android.
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.inspector)
            implementation(libs.androidx.media3.datasource.okhttp)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        // Fase 22.10: tes persistensi membuka berkas SQLite sungguhan di JVM (tanpa emulator). [I] nama source set host test.
        getByName("androidHostTest").dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

// Fase 10: skema di src/commonMain/sqldelight/com/musicverse/shared/db/*.sq (nama basis data = kelas hasil generate).
sqldelight {
    databases {
        create("MusicVerseDb") {
            packageName.set("com.musicverse.shared.db")
        }
    }
}

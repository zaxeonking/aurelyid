plugins {
    alias(libs.plugins.android.test)
}

android {
    namespace = "com.musicverse.macrobenchmark"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // Baseline Profile / macrobenchmark butuh API 28+ (tanpa root: API 33+).
        minSdk = 28
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Aplikasi yang diuji: build "preview" (R8 aktif, bukan debuggable, id .dev) = yang dipasang ke HP.
    targetProjectPath = ":androidApp"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        create("preview") {
            isDebuggable = true // modul uji sendiri; yang diukur tetap aplikasi non-debuggable
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

androidComponents {
    beforeVariants(selector().all()) { variant ->
        // Hanya varian "preview" yang dipakai (sama dengan build uji aplikasi).
        variant.enable = variant.buildType == "preview"
    }
}

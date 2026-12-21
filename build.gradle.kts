plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.google.services) apply false
}

val ktlintVersion = libs.versions.ktlint.get()

spotless {
    kotlin {
        target("shared/**/*.kt", "androidApp/**/*.kt")
        targetExclude("**/build/**")
        ktlint(ktlintVersion)
    }
    kotlinGradle {
        target("*.gradle.kts", "shared/*.gradle.kts", "androidApp/*.gradle.kts")
        ktlint(ktlintVersion)
    }
}

// Kunci versi transitif. Berkas kunci dibuat dengan `--write-locks` (lihat docs/migration/06-foundation.md).
allprojects {
    dependencyLocking {
        lockAllConfigurations()
    }
}

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "MusicVerse"

// Fase 6: mulai kecil. Modul fitur diekstrak nanti, hanya bila ada batas tanggung jawab yang nyata.
// Kode legacy (React/Capacitor/Java) ada di legacy/ dan SENGAJA tidak di-include di build Gradle.
include(":shared")
include(":androidApp")
include(":macrobenchmark") // Pembuat Baseline Profile + uji jank/start (jalankan manual di HP; lihat macrobenchmark/README.md)

# Aurely

Aplikasi musik Android yang dibuat dengan Kotlin dan Jetpack Compose, lengkap dengan dengar bareng dan chat.

Situs: [aurely.my.id](https://aurely.my.id)

## Fitur

- Pencarian lagu, album, artis, dan podcast
- Pustaka, playlist, unduhan untuk diputar offline, dan musik lokal di HP
- Lirik tersinkron, termasuk per kata, dengan romanisasi dan terjemahan
- Listen Together: room bareng, undangan lewat kode, tautan, atau QR
- Teman, chat pribadi, dan playlist bareng
- Sinkron akun antar perangkat, cadangan, riwayat, dan Listening Recap
- Impor playlist dari layanan lain, equalizer, tema, dan cast ke perangkat lain

## Struktur

| Folder | Isi |
| --- | --- |
| `androidApp/` | Aplikasi Android (UI Compose, layanan pemutar, notifikasi) |
| `shared/` | Logika bersama Kotlin Multiplatform dan tesnya |
| `cloudflare/together/` | Server dengar bareng, chat, teman, tautan, dan cadangan |
| `macrobenchmark/` | Baseline Profile dan uji performa |
| `remotion/` | Sumber animasi lencana judul |
| `.github/workflows/` | Build APK lewat GitHub Actions |

## Build

Kebutuhan: JDK 21, Android SDK (compileSdk 37, minSdk 26), dan Gradle dengan versi yang tertulis di `gradle/wrapper/gradle-wrapper.properties`.

```bash
gradle :androidApp:assembleDebug
```

### Konfigurasi untuk fork

Nilai bawaan di repo ini mengarah ke layanan milik Aurely. Kalau kamu membuat versi sendiri, ganti dulu:

- `androidApp/google-services.json` dan `google-services-dev.json`: proyek Firebase kamu
- `TOGETHER_API_URL` dan `BACKUP_API_URL`: alamat server sendiri, diisi di GitHub Actions Variables (kosong = fitur server mati)
- `gradle.properties`: alamat penyedia lain
- `firestore.rules`: deploy ke proyek Firebase kamu

### Rilis lewat GitHub Actions

Workflow `apk.yml` membaca `VERSION` dan `RELEASE_NOTES.md`. Isi secret berikut di repo:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## Server

```bash
cd cloudflare/together
node --test test/*.test.js
```

Konfigurasi VPS ada di `node/deploy/` (contoh env di `together.env.example`), konfigurasi Cloudflare Workers di `wrangler.toml`.

## Kredit

- Sebagian kode lirik, gerak, dan navigasi diport dari **Mochy Music** (GPL-3.0).
- Lisensi font ada di `androidApp/src/main/assets/licenses/`.

## Penafian

Aurely tidak berafiliasi dengan YouTube, Spotify, Apple, Deezer, atau penyedia lain yang disebut di kode. Kamu bertanggung jawab mematuhi ketentuan layanan dan hak cipta yang berlaku.

## Lisensi

[GPL-3.0](LICENSE)

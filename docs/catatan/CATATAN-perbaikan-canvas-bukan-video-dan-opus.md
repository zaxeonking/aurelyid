# Perbaikan: canvas bukan video + Opus bukan AAC (18 Des 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests` lalu build `:androidApp`.

## 1. Video muncul di filter Music (harusnya canvas)
Penyebab: rantai sampul bergerak per lagu punya cadangan `AppleMusicVideoCoverSource` (klip video musik iTunes 16:9, sumber
`apple-video`) yang diputar sebagai "canvas" saat lagu tak punya Canvas Spotify. Mochy tidak punya sumber itu.
- `MusicVerseApp.kt`: `AppleMusicVideoCoverSource` dicabut dari `trackSources` (class + tesnya tetap ada, tak terpakai).
- `AnimatedCoverLookupStore.kt`: entri cache lama bersumber `apple-video` dibuang saat dibaca.
- `VideoMode.kt`: `SONG_VIDEO_PILL = false`; lagu biasa tak lagi mencari klip YouTube (pil Audio | Video hilang untuk filter
  Music). Video tetap untuk filter Video (`ytv-`, langsung mode Video) dan podcast.

## 2. Audio AAC padahal ada Opus
Penyebab: `YoutubeStreamSession.streams()` berhenti di klien PERTAMA yang memberi stream audio apa pun. Urutan klien VISIONOS
(UA Safari, cenderung hanya M4A/AAC) -> ANDROID_VR -> ANDROID -> IOS, jadi ANDROID_VR yang punya Opus tak pernah dicoba.
- `YoutubeSourcePlugin.kt`: bila daftar sebuah klien tak punya Opus, simpan sebagai cadangan lalu coba klien berikutnya;
  kembalikan yang pertama berisi Opus, atau AAC cadangan bila tak ada. Biaya: sampai 3 permintaan `player` tambahan untuk
  video yang memang tanpa Opus (hasil resolve di-cache seperti biasa).
- `YoutubeSourcePluginTest.kt`: fixture `PLAYER_OK` jadi Opus, tambah `PLAYER_AAC_ONLY` + dua tes baru.
- TIDAK diubah: aturan 0,75 di `orderStreamsForQuality` (`SourceModels.kt`) karena dikunci `Match181GoldenTest`. Akun Premium
  (AAC 256k) bisa tetap AAC; longgarkan aturan itu + perbarui data golden bila mau Opus selalu.
- Cek di perangkat: log `PlaybackAudioDiagnostics` / lencana format harus Opus untuk lagu biasa dan video.

# Halaman Lyrics Translation gaya Mochy

## Tampilan
- Sheet "Lyrics translation" disusun ulang mengikuti rekaman Mochy: Translate from, To, saklar *Translate this whole session*,
  Translation engine (+ API key / Server address / Model), How to translate (tiga pil, yang aktif disorot),
  Your wishes for the AI, lalu tombol utama **Translate!** (berubah jadi *Translating… (tap to stop)* dan *Show original*).
- Pilihan bahasa dan mesin membuka sheet kedua yang menumpuk di atas sheet terjemahan (kolom cari untuk daftar bahasa, A-Z).
- Saklar *Show romanization* dan *Show translation* dari versi sebelumnya dipertahankan.

## Perilaku
- Mesin: Google Translate (tanpa akun), OpenRouter, atau Custom (endpoint chat-completions kompatibel OpenAI).
  Tanpa API key (OpenRouter) atau tanpa alamat server (Custom), terjemahan memakai Google Translate.
- Mode meaning/pronunciation/romanization juga diteruskan ke AI beserta "wishes" pengguna.
- Translate! dan Show original langsung menutup sheet; terjemahan berjalan di `LyricsHost` sehingga tetap lanjut. Galat terlihat saat sheet dibuka lagi.
- *Translate this whole session*: lagu yang diputar diterjemahkan otomatis saat lirik berwaktu siap, dan diulang bila
  bahasa/mode/mesin berubah.
- Hasil AI disimpan di SharedPreferences privat (`lyrics_ai_translation_cache`); "Clear translation cache" menghapus keduanya.

## File
- baru: `ui/player/LyricsTranslationSheet.kt`, `playback/LyricsTranslationConfig.kt`, `playback/ChatCompletionLyricsTranslator.kt`
- diubah: `ui/player/LyricsPanel.kt`, `playback/LyricsHost.kt`, `playback/GoogleEndpointLyricsTranslationEngine.kt`,
  `designsystem/MvSettingRow.kt` (`MvSwitchVisual` jadi internal)

## Catatan
- Kode ditulis sendiri berdasarkan tangkapan layar/rekaman; tidak menyalin kode Mochy (GPL-3.0).
- API key disimpan lokal di SharedPreferences biasa (tidak dienkripsi).
- Belum dikompilasi atau diuji di perangkat: lingkungan ini tidak punya Gradle/Android SDK.

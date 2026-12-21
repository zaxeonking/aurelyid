# Catatan: romaji otomatis lirik Jepang dihidupkan lagi

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

**Gejala:** romaji tidak muncul otomatis lagi di lirik Jepang.
**Penyebab:** saat animasi lirik dikembalikan ke versi lama (`CATATAN-animasi-lirik-kembali-ke-lama.md`), pemanggilan
`rememberRomajiModifier` (Romaji.kt, kuromoji) ikut hilang dari `LyricRow`; `Romaji.kt` dan dependensi kuromoji masih ada tapi tidak
dipakai (variabel `japanese` di `LyricsPanel` juga tidak terpakai). Yang tersisa hanya romanisasi bawaan sumber lirik.

**Perubahan (`ui/player/LyricsPanel.kt`, `LyricRow`):** baris non-latar yang mengandung kana, tidak membawa romanisasi dari sumber,
dan sakelar "Show Romanization" menyala -> romaji digambar di bawah tiap kata lewat `rememberRomajiModifier`, dipasang pada teks
utama (versi sapuan `KaraokeText` maupun `BasicText`). Romanisasi dari sumber tetap diutamakan.
**Perlu dicek di HP:** posisi romaji di bawah kata, tinggi baris bertambah 14 dp, dan beban kuromoji (kamus dimuat di thread latar saat baris pertama tampil).

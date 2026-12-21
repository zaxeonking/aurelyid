# Animasi lirik gaya Apple Music (rata kiri, blur, jangkar atas) + default LyricsPlus/BetterLyrics

Belum dikompilasi/dijalankan (tidak ada Kotlin compiler di lingkungan penulis); coba build dan tes dulu.

## Tampilan (`androidApp/.../ui/player/LyricsPanel.kt`)
- Semua baris rata kiri (sebelumnya tengah, dan duet: penyanyi kedua rata kanan). `lyricSides` di `shared` tidak diubah
  (tesnya tetap), hanya tidak dipakai lagi oleh UI. Kepala catatan dan kredit juga rata kiri.
- Teks 28 sp tebal (latar 20 sp), jarak baris 1.3. Tidak ada skala; baris aktif pekat (`ink`), baris lain abu-abu sama
  (`ink` 45%), termasuk kata yang belum tersapu. Warna sekarang mengikuti tema (`ink`), bukan `Color.White`.
- Blur menurut jarak dari baris aktif (0,9 dp per baris, maksimal 4 dp), dianimasikan 300 ms lewat `renderEffect` di fase
  layer (tanpa komposisi ulang). Hanya API 31+; di bawahnya diabaikan.
- Baris aktif naik ke posisi atas = 30% tinggi daftar (bukan tengah). `contentPadding` atas 30% dan bawah 70% supaya baris
  pertama/terakhir pun bisa sampai ke jangkar. Kurva gulir tetap 480 ms.
- Menggulir sendiri: blur mati dan gulir otomatis ditahan; 2,5 detik setelah dilepas, daftar kembali ke baris aktif.
- Tepi atas/bawah daftar memudar (mask gradien).

## Default sumber lirik
- `LyricProviderPrefs.priority` bawaan = `Word` (LyricsPlus lalu BetterLyrics), sebelumnya `YtMusic` (legacy). Nilai
  rusak/hilang di penyimpanan juga jatuh ke `Word`. Pilihan yang SUDAH disimpan pengguna (mis. `ytmusic`) tidak diubah.
- Aturan `shouldPreferWord` tidak diubah: hasil per kata menang bila waktu kata asli ada dan barisnya >= 60% sumber lain;
  selain itu sumber lama dipakai.
- Tes disesuaikan: `Lyrics175GoldenTest` (bawaan baru), `LyricPrefsEditTest.isDefaultMengenaliBawaan`, dan
  `LyricsFetcherTest` (FakeSettings dan dua kasus urutan provider diberi `priority = YtMusic` eksplisit agar yang diuji
  tetap perilaku legacy).

# Catatan: animasi lirik mirip Mochy (15 Des 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
Acuan: `MochyLyrics.kt` (tingkat baris) dan `LyricsV2.kt` (`AnimatedWordV2`, tingkat kata).

## Tingkat baris (`LyricsPanel.kt`, `LyricRow`)
- Skala: baris aktif 1,05 (400 ms, dari tepi kiri), lainnya 1 (dulu 0,88–0,93). Padding kanan baris 16 dp supaya 5% pembesaran tidak keluar layar.
- Alpha baris menurut jarak dari baris aktif: 0 -> 1, 1 -> 0,65, 2 -> 0,45, lainnya 0,35 (300 ms). Baris SESUDAH aktif juga 45% (kata belum tersapu).
- Blur menurut jarak: 0/0/2/4/6 dp untuk jarak <=2 / 3 / 4 / >=5, animasi 1000 ms (dulu 0,9 dp per baris, maks 4, 110 ms).
- Mode "Kurangi gerak": skala/alpha/blur tanpa animasi.
- Kurva gulir (`LYRIC_SCROLL_MS` 280) TIDAK diubah.

## Tingkat kata (`KaraokeText.kt`)
- `WORD_EMPHASIS` dinyalakan. Kata aktif digambar terpisah: naik ~4 dp dan membesar 1,5% mengikuti sin(pi x kemajuan),
  glow warna teks tumbuh sampai alpha 0,45 / radius 12 dp (di 50% kata), tepi sapuan lebih tajam (FEATHER 0,2 -> 0,1 ~ gradien +-5% Mochy).
- Teks dasar dilubangi (`ClipOp.Difference`) di persegi kata aktif supaya tidak ganda. Kata yang terpotong 2 baris tidak diberi efek.
- Mini player (`MiniLyricStrip`) ikut memakai efek ini; baris romanisasi tidak (`emphasis = false`).

Perlu dicek di perangkat: posisi vertikal kata aktif di baris pertama vs baris lain (perbedaan trim tinggi baris), dan kinerja blur 1000 ms.

## Tombol transport pemutar penuh dikecilkan (15 Des 2026)
`FlagshipParts.kt`: putar/jeda 88/ikon 60 dp -> 72/ikon 48 dp; sebelumnya/berikutnya kotak 80 -> 66 dp, ikon segitiga 54x40 -> 42x31 dp
(sudut tumpul 8 -> 6 dp, geser animasi 6 -> 5 dp). Kecilkan/besarkan lagi di angka-angka itu.

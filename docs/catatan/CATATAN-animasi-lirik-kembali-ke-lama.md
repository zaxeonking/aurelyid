# Catatan: animasi lirik dikembalikan ke versi merge-embedded-lyrics (15 Des 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
Menggantikan bagian "animasi lirik mirip Mochy" di `CATATAN-animasi-lirik-ala-mochy-v2.md` (bagian tombol transport di sana tetap berlaku).

## Dikembalikan (acuan: musicverse-merged-embedded-lyrics-fixed)
- `LyricsPanel.kt` (`LyricRow`): skala istirahat lagi 1 / 0,93 (berikutnya) / 0,9 / 0,88 (lewat), tanpa skala 1,05 dan tanpa alpha per jarak.
  Blur 0,9 dp per baris (maks 4 dp) selama 300 ms (bukan 0/0/2/4/6 dp selama 1000 ms). Padding baris kembali 4 dp kiri-kanan.
  Warna: baris aktif pekat, lainnya abu-abu sama (`ink` 45%).
- `KaraokeText.kt`: `WORD_EMPHASIS = false` (tanpa kata terangkat/glow), `FEATHER` 0,2, `FRONT_TAU_S` 0,025, `FRONT_LEAD_S` 0,02. Berkas disalin utuh dari versi lama.
- `LyricClock.kt` (`CLOCK_TAU_S` 0,045) dan `MiniLyricLine.kt` (`MINI_POSITION_TICK_MS` 33) juga dari versi lama.

## Tidak diubah
Terjemahan lirik, pasangan duet, menu sumber lirik, gulir lewat `scroll { }`, `LyricMotion.kt` (sama di kedua versi: 950 ms).
Romaji otomatis Jepang dari versi lama TIDAK dibawa (memang sudah tidak ada di versi ini).

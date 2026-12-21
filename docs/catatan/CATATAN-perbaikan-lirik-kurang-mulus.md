# Perbaikan: animasi lirik kurang mulus (15 Des 2026)

Belum dikompilasi / dites di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

Penyebab (dibanding Mochy `LyricsScreen.kt` + `LyricsStagger.kt`):
- Gulir antar baris hanya 280 ms (Mochy 950 ms) -> di rekaman 24 fps hanya ~6 frame, terlihat melompat.
- Stagger baris bawah 22 ms/baris maks 5 baris (Mochy 55 ms, maks 9) -> hampir tak terlihat.
- Gulir memakai `dispatchRawDelta`, tidak lewat `scroll {}` seperti Mochy.
- Kata aktif: tepi sapuan keras (10%) beda dengan gradien baris (0,9 em) -> "pop" saat kata selesai;
  huruf Jepang yang sangat pendek naik-turun 4 dp tiap ~100 ms -> berkedip.

Perubahan:
- `LyricMotion.kt`: LYRIC_SCROLL_MS 950, LAG_MS_PER_ROW 55, LAG_MAX_ROWS 9.
- `LyricsPanel.kt`: gulir otomatis lewat `listState.scroll { scrollBy }`.
- `KaraokeText.kt`: kata aktif memakai gradien baris yang sama; angkat/zoom/glow diskalakan menurut lama kata (penuh >= 0,4 dtk).

## Full player: header dihapus, titik tiga, animasi ala Mochy (15 Des 2026)
- Header (chevron, "Sedang diputar", titik tiga) di mode lirik/video dihapus; titik tiga bulat (52 dp) di samping tombol suka.
- Lirik layar penuh (`FullInfoRow`): tombol Minimize dihapus (ketuk sampul 48 dp untuk keluar), titik tiga jadi bulat sama dengan lainnya.
- Animasi: sheet mini<->penuh pegas 0,94 / 240 (`MochyMotion.PlayerSheetDp`); sampul<->lirik pegas buka 0,84/290, tutup 0,96/340 (`PlayerPageTransition`).
- BELUM diport: gestur geser-naik lirik yang tumbuh dari kartu (`PlayerPageTransition` penuh, ~500 baris + `MorphingCover`).
- Mode lirik: jarak 14 dp antara sampul dan judul (judul tertimpa sampul); lencana format dan tombol panah disembunyikan saat lirik terbuka (ruang sempit).

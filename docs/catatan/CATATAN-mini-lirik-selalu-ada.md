# Mini player: baris lirik selalu ada dan menempel di kartu

Sebelumnya baris lirik kartu mini disembunyikan (`lyricLine == null`) saat lirik belum dimuat, tidak ditemukan, instrumental, atau galat,
jadi kartu kadang tampil tanpa lirik dan tingginya berubah-ubah. Sekarang:

- `rememberMiniLyricLine` (ui/player/MiniLyricLine.kt) mengembalikan `String` non-null: baris aktif, atau keterangan
  (`lyric_loading`, `lyric_none`, `lyric_instrumental`, `lyric_error`, `lyric_error_offline`), atau tanda nada saat intro.
- `MvMiniPlayer` (ui/player/MiniPlayer.kt) selalu menggambar baris lirik (ikon nada + teks + garis pemisah) di dalam kartu,
  tepat di bawah pegangan seret; `lyricLine == null` dipakai sebagai tanda nada.
- Tidak ada string/API baru; tanda tangan MvAppShell/MvMiniDock tidak berubah.

Belum dikompilasi/diuji di perangkat (sama seperti patch lain di repo ini).

## Sorotan per kata + geser (padanan LyricLine.tsx / KaraokeWords.tsx / MarqueeText.tsx legacy)

- `MiniLyric` (sealed) menggantikan `String?` di rantai AppRoot -> MvAppShell -> MvMiniDock -> MvMiniPlayer:
  `Text(text, dim)` untuk teks biasa/keterangan, `Words(words, now)` untuk baris berwaktu.
- Baris berwaktu (mode Exact/Scaled): `wordsFor` (waktu kata ASLI bila ada, perkiraan dari panjang kata bila LRC biasa; batas atas =
  waktu baris berikutnya). Mode Estimated: teks biasa tanpa sorotan, seperti legacy.
- Sapuan per HURUF dengan tepi lembut 20% (padanan `sweepGradient`), diperbarui ~30 fps hanya saat memutar. Waktu = posisi audio
  (dibagi rasio bila Scaled) + penyelarasan manual + LEAD_S 0,45. "Kurangi gerakan": kata menyala utuh saat gilirannya.
- Baris lebih lebar dari strip: bergeser agar kata aktif di tengah (animasi 300 ms ease-out, dibatasi ke ujung teks); muat = diam di tengah.
- Teks biasa/keterangan yang kepanjangan menggulir ke samping (jeda 1,6 dtk, 42 dp/dtk, kembali 0,7 dtk, berulang); gerak dikurangi = elipsis.
- File baru: ui/player/MiniLyricStrip.kt. Diubah: MiniLyricLine.kt, MiniPlayer.kt, MiniDock.kt, MvAppShell.kt, DesignSystemGallery.kt.
- Belum dikompilasi/diuji di perangkat. Perlu dicek: posisi kata aktif saat teks sangat panjang, dan kehalusan sapuan 30 fps.

## Pemutar penuh: sapuan per huruf (LyricsPanel.kt)

- `letterSweep` (di MiniLyricStrip.kt) dipakai bersama kartu mini dan pemutar penuh, menggantikan `sweepText` per KATA di LyricsPanel.
- PERBAIKAN: warna "belum dinyanyikan" baris aktif sebelumnya = warna terang (`ink`), jadi sapuan tidak terlihat. Sekarang `ink` 45% (vokal latar 35%) -> `ink`, seperti `REST_COLOR` legacy. Romanisasi tetap putih 35% -> `ink`.
- Syarat sapuan tetap seperti legacy full player: hanya waktu kata ASLI dan mode Exact (`lyricSweepAllowed`); selain itu baris disorot utuh. "Kurangi gerakan": kata menyala utuh.
- Baris di pemutar penuh membungkus (multi-baris), jadi tidak ada geser horizontal di sana.

## Perbaikan: daftar Antrean tidak bisa digulir (MvAppShell.kt)

Sebab: `blockPointerInput()` (dipasang di sheet Antrean HP dan panel Antrean lebar) mengonsumsi SEMUA perubahan pointer di fase Main,
termasuk gerakan geser. Compose membatalkan deteksi gulir anak bila geserannya sudah dikonsumsi induk sebelum melewati ambang geser,
jadi `verticalScroll` daftar lagu tidak pernah mulai. Sekarang `pointerInput(Unit) { detectTapGestures { } }` (pola yang sama dengan
`MvOverlayHost`): area tetap jadi sasaran sentuh (tidak tembus ke belakang) tanpa mengonsumsi geseran. Tahan-seret pegangan 6 titik tidak berubah.
Belum dikompilasi/diuji di perangkat.

## Sorotan kata mulus (per frame) + zoom-angkat + glow (KaraokeText.kt)

Keluhan: sorotan kata terasa ~2 Hz, tidak semulus legacy. Dua sebab:
1. SUMBER POSISI kasar: `host.state.positionSeconds` hanya diperbarui mesin tiap 250 ms (`Media3PlaybackEngine.TICK_MS`), dan kartu mini
   membacanya tiap 200 ms. Legacy memakai `audioEngine.getLiveTime()` (posisi hidup). Sekarang: `Media3PlaybackEngine.livePositionSeconds()`
   (`player.currentPosition`) dan `PlaybackHost.livePositionSeconds()` dipakai untuk sapuan DAN pergantian baris (tick baris 50 ms).
2. PENGGAMBARAN: sapuan dulu = `delay(33)` + bangun ulang `AnnotatedString` per huruf + komposisi ulang tiap tick. Sekarang `KaraokeText`
   menggambar di fase DRAW dari satu variabel frame (`withFrameNanos`, ikut refresh rate layar), tanpa komposisi/tata letak ulang.
   Sapuan = gradien per piksel di dalam kata (tepi lembut 20%, padanan `sweepGradient`), bukan per huruf.

Efek baru (hanya kata yang sedang disorot; dimatikan oleh "Kurangi gerakan"):
- Zoom + angkat: kata aktif membesar `ZOOM` (9%) dan naik `LIFT_EM` (0,16 em); naik cepat di awal kata, bertahan, turun di akhir kata.
- Glow: bayangan lembut pada huruf kata aktif + bercak cahaya (warna aksen) di belakang dan sedikit di bawah teks yang mengikuti tepi sapuan,
  memudar 0,35 dtk setelah kata selesai supaya berpindah mulus antar kata.
- Dipakai bersama kartu mini (`MiniLyricStrip`, strip hanya dipotong kiri/kanan agar glow boleh meluap atas/bawah) dan pemutar penuh (`LyricsPanel`).
  Baris romanisasi di pemutar penuh hanya disapu (tanpa zoom/glow).
- `LyricsPanel` kini menambah `LEAD_S` ke waktu sapuan (sama dengan legacy `KaraokeWords` dan kartu mini).
- `letterSweep` dihapus (tidak dipakai lagi). Konstanta `ZOOM`, `LIFT_EM`, `GLOW_TAIL_S`, dan ukuran bercak (`drawGlow`) ada di KaraokeText.kt untuk disetel.

Belum dikompilasi/diuji di perangkat (tidak ada Android SDK di lingkungan ini). Perlu dicek di HP: posisi gradien kata di baris yang membungkus
(pemutar penuh), kata yang terbelah antar baris (sapuan per potongan, tanpa angkat), dan kesan zoom/glow (setel konstanta bila terlalu kuat).

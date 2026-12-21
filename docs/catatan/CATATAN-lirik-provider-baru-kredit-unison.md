# Lirik: lrc.red, subtitle/teks otomatis YouTube, kredit Unison

Status: BELUM dikompilasi / dites (tidak ada kotlinc/Gradle) dan BELUM dicoba ke server asli.
Jalankan `:shared:allTests` dan `:androidApp:assembleDebug`.

## Kredit Unison (tenggat 7 Februari 2027)
- "Lyrics from Unison" bertaut ke `/song/<videoId>`, nama pengirim bertaut ke `/curator/<keyId>`.
- Tampil di akhir daftar lirik penuh dan di bawah lirik mode ambient.
- Tampil di bawah baris lirik mini player dan strip lirik pemutar penuh (`MiniLyricCredit`).
- Layar kunci: tidak menampilkan lirik, jadi tidak perlu kredit. Kalau pratinjau lirik ditambahkan, kreditnya ikut.
- Simpanan lama Unison tanpa kredit diabaikan dan dicari ulang.

## Sumber baru
- lrc.red: `/s/{ISRC}.ttml`, atau `/search.json?q=` bila tanpa ISRC. Bentuk JSON pencarian belum diverifikasi.
- Subtitle dan teks otomatis YouTube: hanya lagu yang berasal dari YouTube. Teks otomatis = pilihan terakhir.
- Semuanya ikut saklar "Lirik per kata". Pengguna lama mendapat sumber baru di urutan paling bawah.

## Sebelum rilis
- lrc.red meminta User-Agent berisi tautan proyek + email kontak (`LRC_RED_HEADERS`). Sudah diisi. Baca syarat di https://lrc.red/api.

## Belum dikerjakan
- Apple Music langsung (lrc.red menyajikan lirik Apple Music tanpa token, menurut proyek lain yang memakainya).
- Deezer: tidak ada API lirik publik yang terverifikasi.

## Menu "Sumber" per lagu menampilkan semua provider (18 Des 2026)
Dulu sheet Sumber di panel lirik hanya punya 5 baris lama (YT Music, "LyricsPlus / BetterLyrics", LRCLIB, NetEase, ovh),
jadi provider baru tak terlihat dan tak bisa dipilih. Sekarang 14 baris, urutan = urutan bawaan pencarian:
YouTube Music, LyricsPlus, BetterLyrics, lrc.red, SimpMusic, Kugou, Unison, QQ Music, LRCLIB, NetEase, lyrics.ovh,
subtitle YouTube, teks otomatis YouTube.
- `LyricSourceId` bertambah 9 entri provider kata (id sama dengan `WordProviderId.id`; properti `wordProvider`).
  `Word` ("semua provider kata") tetap ada supaya pin lama terbaca; barisnya hanya tampil bila lagu itu masih memakainya.
- `LyricsFetcher.fromSource`: provider tunggal dijalankan sendiri dan dipaksa (saklar "Lirik per kata" / provider yang
  dimatikan di pengaturan diabaikan); tanpa hasil = "tidak ada di sumber ini", tidak pindah diam-diam ke sumber lain.
- Cek badge di sheet dibatasi 4 sekaligus (14 sumber tak membanjiri jaringan). Subtitle/teks otomatis YouTube hanya
  berhasil untuk lagu yang berasal dari YouTube; di lagu lain barisnya tampil "Not found".
- Tes baru: `LyricSourceIdTest`. Belum dikompilasi/dijalankan.

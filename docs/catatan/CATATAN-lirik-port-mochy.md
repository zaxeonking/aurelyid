# Port logic lirik Mochy ke MusicVerse (animasi & susunan UI tidak diubah)

Baru (shared/domain/lyrics): LyricScript (deteksi aksara/bahasa), LyricRomanizer (Hangul, Sirilik, Devanagari, Gurmukhi),
LyricRepair (gabung potongan suku kata, spasi hilang, entitas HTML, lirik polos berbungkus LRC), LyricLanguagePick
(pilih lirik berbahasa asli, bukan terjemahan; sumber Tiongkok untuk lagu non-Mandarin jadi pemutus seri; duet/latar menang seri).
Diubah: LyricBestPick (judul lagu ikut jadi bukti bahasa, canStop menunggu hasil beraksara asli), LyricsFetcher (repair di setiap hasil),
LyricsScreenLogic (baris tanpa agent = suara utama), LEAD_S 0.45 -> 0.3 dan sapuan kata tanpa LEAD_S, LyricsPanel (romanisasi otomatis).
Tes baru: LyricMochyRulesTest. Belum dikompilasi di Android (tidak ada SDK di sini); logic shared sudah dites JVM.
Sumber Mochy berlisensi GPL-3.0: pastikan lisensi MusicVerse kompatibel.

# Perbaikan Video tidak terambil (18 Des 2026)
Gejala (rekaman layar): stream video berhasil diambil (`fetch done ok=true`) tetapi ExoPlayer langsung galat (`playErr`), lalu "Video isn't available".
Dugaan: jalur baru ChunkedDataSource (Range 2 MB) + cache disk/prefetch yang belum pernah diuji di perangkat. Perbaikan:
- Galat putar pertama -> coba ulang stream yang SAMA lewat HTTP polos (tanpa potongan/cache/prefetch, cara lama) sebelum menolak klien (VideoModeState.plain).
- Penyebab galat dicatat di toast diagnosis: `exo <kode> <jenis>: <pesan>`. Bila masih gagal, kirim teks toast itu.
Belum dikompilasi (tidak ada Android SDK di sini).

# Musik buffering terus di menit yang sama (18 Des 2026)
Tangga pemulihan stall (Reopen / Proxy / FailNetwork) tidak membuang cache lagu, jadi buka ulang membaca potongan cache yang sama dan macet lagi.
Sekarang: tiap pemulihan membuang cache lagu itu dan membuka ulang TANPA cache dari posisi sekarang (`reopen`, `switchToProxy`, `FailNetwork`).
Belum dibuild/dites di perangkat. Bila masih macet: kirim rekaman + info apakah ada unduhan berjalan; langkah berikut = permintaan Range berpotongan untuk audio.

## Lanjutan: audio macet di menit yang sama (18 Des 2026)
Pola "macet di menit yang sama, diulang dari 0 macet lagi di situ" = server googlevideo melambatkan permintaan terbuka (`Range: bytes=N-`).
Audio kini dibaca per potongan Range 2 MiB (`ChunkedAudioDataSource`, salinan logika video) HANYA untuk tautan langsung YouTube (`directUa`); proxy/file lokal lewat apa adanya.
Jaring pengaman: galat putar pertama yang bukan 401/403/410 dan bukan jaringan putus mematikan potongan (`chunkingOff`) lalu buka ulang cara lama.
Belum dibuild/dites di perangkat (tidak ada media3 di sandbox). Bila rusak: set `chunkingOff = true` sebagai nilai awal.

# Ketuk poster = simpan ke Galeri (27 Nov 2026, belum dikompilasi/diuji di HP)

Sheet bagikan (lagu & playlist): ketuk poster dulu membuka menu bagikan HP. Sekarang ketuk poster = **simpan ke Galeri**
(`Pictures/MusicVerse`), lalu toast "Poster tersimpan di Galeri". Membagikan tautan tetap lewat tombol di sheet (Salin/Bagikan tautan).

## Yang berubah
- `ui/library/SharePosterPreview.kt`: aksi ketuk diganti. Yang disimpan = bitmap yang sudah tampil (tidak dirender ulang, tanpa unduh
  sampul lagi). Ketukan ganda diabaikan selama menyimpan. Android 6-9 meminta izin `WRITE_EXTERNAL_STORAGE` (manifest sudah punya,
  `maxSdkVersion=28`); ditolak = toast minta izin. Android 10+ lewat MediaStore tanpa izin.
- `ui/ShareSave.kt`: baru `saveBitmapToGallery` (PNG sementara di cache -> `saveImageToGallery` -> berkas sementara dihapus).
- Strings en/in: `share_poster_hint` ("Ketuk poster untuk menyimpannya ke Galeri"), baru `share_poster_saved`,
  `share_poster_save_failed`, `share_poster_need_permission`.
- Kartu "Sedang diputar" di pemutar (`shareNowPlayingCard`) dan rekap TIDAK diubah (masih bagikan).
- `share_card_chooser_playlist` kini tidak dipakai (hanya peringatan lint).

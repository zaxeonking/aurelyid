# Sync YTM / Spotify / Apple Music: pilih lagu atau masukkan semua ke playlist yang sudah ada (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Sebelumnya, membuka playlist di Pustaka > Spotify / YouTube Music / Apple Music hanya bisa "Tambah ke Pustaka" (membuat playlist baru) atau
"Sinkron ulang". Sekarang ada dua jalur tambahan ke playlist MusicVerse yang SUDAH ada (atau buat baru di pemilih):

- **Pilih lagu**: tombol di bawah "Tambah ke Pustaka". Mode pilih (kotak centang per baris, ketuk / tahan lama untuk memilih, ikon pilih semua,
  "N dipilih"), lalu "Tambah ke playlist" membuka pemilih playlist. Sukses = keluar dari mode pilih; menutup sheet saja tidak menghapus pilihan.
  Tombol Kembali saat mode menyala = keluar dari mode dulu.
- **Tambah ke playlist**: semua lagu playlist remote dimasukkan ke playlist pilihan. Untuk Artis/Album tombol ini tidak diulang
  (tombol utamanya sudah membuka pemilih yang sama).
- Lagu yang sudah ada di playlist tujuan dilewati (aturan `addTracks`, sama seperti di tempat lain). Tidak ada yang ditulis ke layanan remote.
- Berlaku untuk semua penyedia karena lewat `RemoteLibraryScreen`/`RemotePlaylistDetail` yang sama.

## Berkas diubah
`RemotePlaylistDetail.kt` (mode pilih, baris lagu bisa dipilih, `RemoteSelectionBar`), `RemoteLibraryScreen.kt` (status pilihan + sambungan ke
`PlaylistSheets`), `PlaylistSheets.kt` (`addTo(tracks, onDone)`), strings EN+ID (`remote_add_to_playlist`; teks pilih memakai `mypl_select_tracks`, `selbar_*`).

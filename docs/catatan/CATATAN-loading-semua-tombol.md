# Loading titik di semua tombol yang butuh (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle).

## Komponen dasar
Parameter baru `loading: Boolean = false` (titik memuat; tidak bisa diketuk tapi tidak diredupkan):
`MvSheetAction`, `MvIconButton`, `MvRoundAction`, `MvPill`. Pemanggil lama tidak berubah.

## Tombol yang kini memakai loading
- Backup: ekspor, pulihkan berkas, unggah cloud, pulihkan cloud, pulihkan sebelumnya (tombol terakhir diketuk dicatat lokal karena model hanya punya satu `busy`).
- PlaylistLinkPanel: sinkron, buat baru, lepas tautan, tautkan ke yang ada (cara sama).
- Impor tautan bagikan: tombol simpan (dua susunan).
- Pustaka remote: Tambah/Sinkron (`open.adding`); "Ikuti semua artis" (flag baru `RemoteLibraryUi.followingAll`, sekaligus cegah ketukan ganda).
- Cari: `searchBusy` per mode (Lagu/Artis/Podcast) ke `SearchInput.loading`.
- Pengaturan: Sinkron akun, Cari perangkat cast (Pengaturan + sheet player), Last.fm, ListenBrainz, pilih font, cek pembaruan.
- Bagikan Rekap, simpan temuan Rekap, AccountGate lanjut, onboarding Ready saat restore.

## Sengaja tidak diubah
Share link (sudah ada), tombol retry (state berganti ke memuat), dialog yang langsung menutup, operasi lokal cepat (simpan/pin/like), unduhan/update banner/Availability (punya progres sendiri), "Pakai foto Google" (tombol hilang saat diketuk), accept/deny Together.

## Cek di HP
Backup: titik hanya di tombol yang diketuk. Cari mode Artis/Podcast: tombol Cari memuat lalu aktif lagi. Sheet "Tautkan ke Spotify/YTM": titik di baris yang diketuk.

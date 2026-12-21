# Sync: lagu yang dilewati kini disertai ALASAN (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Sebelumnya hanya ada angka ("3 dilewati", "2 lagu tidak ketemu"). Kini setiap lagu yang dilewati dicatat bersama alasannya dan tampil
di pesan sinkron: satu baris per alasan, jumlah, dan maks. 3 judul contoh (sisanya "dan N lainnya").

## Alasan (`SkipReason`, `sync/SyncModels.kt`)
`PlaylistFull` (batas 1.000), `SearchFailed` (pencarian layanan gagal), `NoSearchResult` (tidak ada hasil), `LowMatch` (ada hasil tapi judul/artis/durasi
terlalu beda), `RemovedHere` / `RemovedThere` (pernah dihapus di sini / di layanan, tidak dihidupkan lagi), `DuplicateInList` (kembar dalam daftar, atau dua
lagu cocok ke lagu layanan yang sama), `AlreadyInPlaylist`, `NoTitle`, `Unreadable` (baris layanan tak terbaca; judul tidak diketahui).
Tiga alasan pencarian (`SearchFailed`/`NoSearchResult`/`LowMatch`) = `SyncReport.unmatched`, dicoba lagi pada sinkron berikutnya.

## Yang berubah
- `BulkAddResult` membawa `items: List<BulkSkip>` (lagu + `overLimit`), `addTracksToUserPlaylist` mengisinya. `skipped` tetap hitungan.
- `planPlaylistSync` -> `PlaylistSyncPlan.skipped` (RemovedHere/RemovedThere/DuplicateInList/NoTitle). Lagu yang sudah ada di kedua sisi BUKAN lewatan.
- `PlaylistSyncEngine.sync`: memakai `SyncLocalStore.addTracksCounted` (bawaan: semua masuk), mengisi `SyncReport.skipped`; `addedToLocal` kini jumlah yang
  benar-benar masuk. `RemoteLibraryProvider.lastDroppedRows` (bawaan 0; Apple Music mengisinya dari baris tanpa data lagu/ID).
- `PlaylistLinkController.syncNow`, `SyncCoordinator` (`ProviderSyncResult.skipped`, `SyncRunSummary.skipped`) menggabungkan daftar lewatan.
- `RemoteImportResult.Added/Synced.skippedTracks` -> `RemoteLibraryMessage`. Pada Sinkron ulang, "sudah ada di playlist" disembunyikan (keadaan normal).
- UI: `ui/library/SkipText.kt` (`skipSummary`, `withSkipDetail`) dipakai `PlaylistLinkPanel`, `RemoteLibraryScreen`, `AccountSyncScreen`;
  `RemoteNotice` kini boleh bertingkat (bilah aksen setinggi isi). String `skip_*` EN + ID.
- Tes baru: `SyncSkipReasonTest`.

## Perlu diketahui
- Lewatan `RemovedHere`/`RemovedThere` muncul tiap sinkron selama lagunya masih berbeda di dua sisi (itu memang yang dilewati).
- Pada sinkron akun (beberapa layanan sekaligus) nama layanan per lagu tidak dibawa, jadi alasan memakai kata umum "layanan".
- Worker latar belakang tidak menampilkan rincian (hanya layar); datanya sudah ada di `SyncRunSummary.skipped` bila ingin dipakai notifikasi.

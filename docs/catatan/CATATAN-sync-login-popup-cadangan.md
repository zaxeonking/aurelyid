# Sync login: popup progres + cek cadangan + perbaikan sync macet (6.1.1) - 2026-11-26
DITULIS, belum dikompilasi / belum diuji (permintaan: tanpa build & tes).

## 1. Kenapa sync cuma berisi Liked Songs (perbaikan)
Dokumen `users/{uid}/syncPlaylists/p_my-liked` hanya punya metadata (tanpa `tracksJson`/`trackHash`/`trackCount`): tahap unggah lagu tidak pernah berhasil, dan galatnya dibuang diam-diam oleh worker.
- `FirestoreAccountSyncApi`: metadata playlist ditahan lalu ditulis BERSAMA daftar lagu dalam SATU `set()` per playlist (dokumen tidak pernah setengah jadi). Satu dokumen gagal tidak menghentikan yang lain; galat pertama dilaporkan di akhir. Playlist > 700.000 karakter: hanya metadata ditulis + galat `account_sync_playlist_too_large`.
- `AccountCloudSyncEngine`: gagal unggah tidak lagi `return` di tengah; sisa (artis, pengaturan) tetap jalan, snapshot TIDAK ditulis bila ada yang gagal. `syncOnce` dikunci `Mutex` (worker latar dan alur login tidak berjalan bersamaan) dan menerima `onProgress`.
- `AccountCloudSyncWorker` kini mencatat galat (`logger.warn`); `FirestoreSyncDocStore` membawa "KelasException:KODE_FIRESTORE" (mis. `PERMISSION_DENIED`) dan menulis pesan lengkap hanya ke logcat (kontrak `MvError.Unexpected`: tanpa pesan).

## 2. Alur sesudah login (`sync/LoginSyncFlow.kt`)
1. Sync ke database dengan progres (0-80%).
2. Cek cadangan cloud (80-100%), dibandingkan PER ENTRI (`shared/.../BackupCompare.kt`): playlist, lagu di playlist, playlist tersimpan, log putar, keberadaan kunci pengaturan. Nilai pengaturan yang beda dan "terakhir diputar" tidak dihitung.
   - belum ada cadangan -> dibuat otomatis;
   - sama -> lolos;
   - HP lebih banyak -> otomatis ditambahkan ke cadangan;
   - cadangan lebih banyak (atau campuran) -> minta persetujuan "Pulihkan?". Setuju = gabung ke HP (`restoreBackup`) lalu sisa data HP ditambahkan ke cadangan. "Nanti" = cadangan tidak diubah.
   - cadangan cloud ada tapi tidak terbaca = gagal (tidak pernah menimpa).
3. Alur penuh hanya untuk akun yang BELUM selesai diperiksa di HP ini (`mv_login_sync.done_uid`); keluar akun menghapus tandanya. Start aplikasi biasa tetap pakai sync latar. Gagal = tidak ditandai selesai, diulang saat aplikasi dibuka lagi.

## 3. UI
- `ui/update/LoginSyncBanner.kt`: kartu gaya kartu pembaruan (pil kaca, tepi menyala, tarik ke atas). Berjalan: progres + "Sembunyikan" (otomatis setelah 15 dtk, `AUTO_MINIMIZE_MS`). Konfirmasi pulihkan: tombol Nanti / Pulihkan. Gagal: Nanti / Coba lagi. Selesai: centang 3 dtk.
- Disembunyikan = `LoginSyncTopBar`: bar 3 dp, 2 dp dari tepi atas layar, tidak menangkap sentuhan (di akar `AppRoot`, di atas bar status).
- Kartu tidak bertumpuk dengan kartu pembaruan (`suppressed`). Helper `UpdateBanner.kt` (`growSize`, `growHeight`, `glowBorder`, `AppBadge`, `PillAction`) dibuat `internal`.

## 4. Notifikasi Android
- Progres berjalan (kanal `mv_login_sync`, LOW, id 9201), hasil (hilang sendiri 8 dtk), gagal.
- Permintaan pulihkan (kanal `mv_login_sync_ask`, id 9202) dengan tombol Nanti / Pulihkan lewat `LoginSyncActionReceiver` (didaftarkan di manifest). Bila proses sempat mati lalu "Pulihkan" ditekan, alur diulang dan langsung memulihkan.
- Catatan: `AutoBackup` dan `UpdateNotifier` sama-sama memakai id 9101 (bertabrakan, belum diubah).

## Berkas
shared: `AccountSyncTransport`, `FirestoreAccountSyncApi`, `AccountCloudSyncEngine`, BARU `BackupCompare.kt` + `BackupCompareTest.kt`.
androidApp: BARU `sync/LoginSyncFlow.kt`, BARU `ui/update/LoginSyncBanner.kt`; ubah `MusicVerseApp.kt`, `AppRoot.kt`, `UpdateBanner.kt`, `AccountCloudSyncScheduler.kt`, `AccountCloudSyncWorker.kt`, `FirestoreSyncDocStore.kt`, `AndroidManifest.xml`, `strings.xml` (en + in, `login_sync_*`).

## Belum / catatan
- Belum dikompilasi/diuji; tes unit baru hanya `BackupCompareTest`.
- Dokumen lama yang setengah jadi (hanya metadata) akan dilengkapi pada siklus sync berikutnya (isinya berbeda dari cache, jadi ditulis ulang).
- Auto-backup periodik masih bisa menimpa cadangan bila pengguna memilih "Nanti" pada kasus campuran (guard hanya untuk "jauh lebih sedikit").

## Tambahan: cadangan otomatis tidak menimpa data cloud yang belum ada di HP
`AutoBackup.runOnce` memakai `compareBackups` (bukan lagi hanya "jauh lebih sedikit"): cadangan cloud punya data yang belum ada di HP (kurang ATAU campuran), atau cadangan cloud tidak terbaca = dilewati + satu notifikasi, tanpa menimpa. Sama / HP lebih banyak = diunggah seperti biasa. Tombol unggah manual di layar Cadangan tetap memakai peringatan lamanya.

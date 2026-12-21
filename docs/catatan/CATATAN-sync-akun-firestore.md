# Sync akun -> Firestore (langkah 1-4 dari 4) - 2026-11-26
DITULIS, belum dikompilasi / belum diuji (permintaan: tanpa build & tes).

## Alasan
Sync lama (Supabase) dipicu `accountAuth.restoreSession()` = sesi email/password Supabase, padahal login sekarang Google/Firebase, jadi sync praktis tidak pernah jalan. Memakai Supabase dari Firebase butuh custom claim lewat Cloud Function (butuh billing). Firestore: satu identitas, tanpa kartu (Spark: 1 GiB, 50.000 baca/hari, 20.000 tulis/hari, 20.000 hapus/hari), rules `users/{uid}/**` sudah ada.

## Yang berubah
- BARU `shared/.../account/sync/AccountSyncTransport.kt`: antarmuka 8 fungsi (fetch/upsert) dengan bentuk baris SAMA seperti tabel Supabase. `SupabaseAccountSyncApi` kini mengimplementasikannya (hanya tambah `override`). `AccountCloudSyncEngine` menerima `AccountSyncTransport` (logika merge TIDAK diubah).
- BARU `FirestoreAccountSyncApi` (shared) + `SyncDocStore` (antarmuka dokumen polos String/Long/Boolean, bebas SDK).
  - `users/{uid}/syncPlaylists/{p_<id>}`: SATU dokumen per playlist (metadata + `tracksJson` + `trackHash` + `trackCount`).
  - `users/{uid}/syncMeta/artists` dan `.../settings`: satu dokumen masing-masing (`json`, `hash`, `count`).
  - Hemat kuota: dokumen yang isinya sama dengan hasil baca terakhir TIDAK ditulis; `fetchPlaylistTracks` memakai hasil `fetchPlaylists` (satu siklus = satu baca).
  - Playlist dengan `tracksJson` > 700.000 karakter ditolak (`account_sync_playlist_too_large`), bukan dipotong (batas dokumen 1 MiB).
- BARU `androidApp/.../firebase/FirestoreSyncDocStore.kt`: implementasi Firestore. Baca `Source.SERVER` (offline = gagal -> WorkManager mengulang); tulis `SetOptions.merge()` dengan batas waktu 20 dtk (tanpa batas, `set().await()` menggantung saat offline).
- `MusicVerseApp.accountCloudSync`: memakai Firestore + uid Firebase (`auth.currentUser?.uid`). `accountAuth`/`SupabaseAccountSyncApi` tetap ada tetapi tidak dipakai engine.

## Langkah 3 (selesai ditulis)
- `MusicVerseApp.isFirebaseSignedIn()` = `auth.currentUser != null`. Semua penjaga `accountAuth.restoreSession()` diganti: `AccountCloudSyncWorker`, perubahan playlist (debounce 2,5 dtk), dan artis diikuti.
- Startup: `AuthStateListener` Firebase menggantikan cek sekali. Masuk (uid baru) = `start()` + `requestImmediate()`; keluar = `stop()`. Ganti akun ikut memicu sync segera.

## Langkah 4: penghapusan lintas perangkat (selesai ditulis)
- Snapshot per uid di KeyValueStore (`mv:account-sync:snapshot:v1:<uid>`): id playlist -> identitas lagu, dan kunci artis (nama bersih, atau `id:` bila kosong). Diisi PERSIS dari data yang barusan diunggah, hanya setelah satu siklus sukses penuh.
- Playlist: hapus di HP A -> siklus berikutnya melihat "ada di snapshot, tak ada di lokal, masih ada di cloud" -> dokumen jadi batu nisan (`deleted=true`, `deletedAtMs`, `tracksJson="[]"`). Dokumen TIDAK dihapus (tanpa izin delete, hemat kuota). HP lain yang menemukan batu nisan menghapus salinannya, termasuk HP baru tanpa snapshot.
- Urungkan/buat ulang sesudah batu nisan: playlist lokal yang tidak ada di snapshot dianggap baru -> diunggah sebagai hidup (`deleted=false`) dan menimpa batu nisan.
- Lagu dalam playlist (termasuk Liked Songs/Podcasts) dan artis diikuti: tiga arah lokal/cloud/snapshot. Di snapshot + hilang di lokal = dibuang di sini (tidak ditambah lagi); di snapshot + hilang di cloud = dibuang di HP lain (dibuang juga di sini). Lagu tidak dibuang bila dokumen cloud belum punya `tracksJson` (`tracks_known=false`).
- Pengaman: cloud tanpa playlist sama sekali padahal snapshot berisi = cloud direset -> snapshot diabaikan (aditif), data lokal aman. Tanpa snapshot (akun/HP baru) = aditif seperti V1.
- Playlist hidup yang dikosongkan kini menulis `tracksJson="[]"` (dulu tidak ditulis sehingga lagu lama tertinggal di cloud).
- Dokumen lama tanpa field `deleted` ditulis ulang sekali (satu tulis per playlist) pada siklus pertama.
- `AccountCloudSyncReport` + `removedPlaylists`, `removedTracks` (bawaan 0).
- Baris playlist dari engine kini berisi `deleted`/`deleted_at_ms`; `SupabaseAccountSyncApi` (tak dipakai) akan menolak kolom itu bila dipakai lagi.

## Hapus akun ikut menghapus data sync (selesai ditulis)
- `AccountAuthModel.deleteAccount`: sesudah re-auth -> `onBeforeDelete()` (= `accountCloudSyncScheduler.stop()`, supaya sync tidak menulis ulang di tengah jalan) -> hapus backup cloud -> `eraseSyncCollections(uid)` -> hapus `users/{uid}` -> hapus pengguna Auth.
- `eraseSyncCollections`: baca `syncPlaylists` dan `syncMeta` dari SERVER, hapus per batch 400 dokumen. Gagal di tengah = pesan galat biasa; diulang aman (dokumen yang sudah hilang tidak dibaca lagi). Tanpa Cloud Function.
- Snapshot sync lokal (`mv:account-sync:snapshot:v1:<uid>`) dibiarkan: uid akun yang dihapus tidak akan dipakai lagi.

## Belum (langkah berikutnya)
- Batu nisan tidak pernah dipangkas (dokumen kecil, aman untuk kuota; bisa dibersihkan nanti).
- Batas: dua HP mengedit playlist yang sama hampir bersamaan masih bisa saling timpa (yang terakhir menang).
- Risiko diketahui: dua HP menulis `tracksJson` bersamaan = yang terakhir menang (jendela sempit; merge lokal sudah gabungan sebelum tulis). Belum memakai transaksi.
- Data lama di Supabase tidak dimigrasi otomatis.
- Belum dikompilasi/diuji; tes unit baru belum ditulis.

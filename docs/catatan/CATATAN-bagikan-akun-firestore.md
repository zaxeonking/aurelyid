# Catatan: Bagikan tautan mode AKUN (Firestore, permanen) (26 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan/diuji (sandbox tanpa Gradle, kompiler Kotlin, dan emulator Firebase). Yang sudah dijalankan:
fungsi web `web/api/p.mjs` dengan Firestore tiruan di Node (200, 404, 502, kode tak sah, escape HTML). Aturan Firestore BELUM dipasang.
Melengkapi `CATATAN-bagikan-tanpa-akun.md` (mode `a`) dan `CATATAN-bagikan-tautan-ui.md`.

## Perilaku
- Sudah login Google: tombol Bagikan membuat tautan berawalan `u` di Firestore `sharedPlaylists/{kode}`. Belum login: tetap `a` (Supabase).
- Tautan `u` terikat ke akun: tidak dibersihkan otomatis, bisa diperbarui/dicabut dari perangkat mana pun yang login ke akun yang
  sama (tanpa token kelola per perangkat; token pengganti `account` hanya formalitas). Pulihkan cadangan / ganti HP tidak
  memutus pengelolaan.
- Dibuka siapa pun tanpa login (kode = kunci baca). Tidak ada daftar publik. Keluar akun tidak mematikan tautan; memperbarui/mencabut
  baru bisa lagi setelah login (catatan lokal tidak dihapus saat galat 401).
- Tombol tidak berubah; tautan `a` lama tetap terbuka dan tetap hanya bisa dikelola dari perangkat pembuatnya.

## Pemilik tidak lagi terbaca pembaca tautan (batasan 2, selesai)
- Dokumen publik `sharedPlaylists/{kode}` kini HANYA berisi `title, tracks, count, createdAt, updatedAt`. Tidak ada `ownerUid`.
- Pemilik dicatat di indeks `users/{uid}/shares/{kode}` (`playlistId, title, createdAt, updatedAt`), yang hanya terbaca akunnya sendiri.
- Kepemilikan dibuktikan aturan lewat adanya indeks (`exists(users/<uid-penulis>/shares/<kode>)`), bukan lewat kolom di dokumen publik.
- Pasangan dokumen publik + indeks selalu ditulis dalam SATU transaksi. Aturan menolak yang timpang (`existsAfter`):
  indeks tidak bisa dibuat tanpa dokumen publik, dokumen publik tidak bisa dibuat/dihapus tanpa indeksnya.
- Anti ambil-alih: indeks hanya bisa dibuat bila dokumen publik BELUM ada (`!exists`), jadi akun lain tidak bisa membuat indeks
  untuk kode orang lain lalu mengubah/menghapusnya. Aturan umum `users/{uid}/**` sekarang mengecualikan `shares`
  (kalau tidak, ia akan menimpa aturan indeks dan membuka celah itu).
- Tidak ada migrasi: aturan belum pernah dipasang, jadi belum ada dokumen lama ber-`ownerUid`. Bila ada dokumen uji dari build
  sebelumnya di Firestore, hapus manual di Console (aturan baru tidak bisa mengelolanya).

## Perangkat baru menemukan tautan lama (batasan 3, selesai)
- Indeks menyimpan `playlistId` (id playlist lokal; id yang sama dipakai sinkron akun antar-perangkat, `syncPlaylists/p_<id>`).
- `ShareService.pullOwned()` menarik daftar indeks (terbaru dulu, maks. 300, dari SERVER) lalu menggabungkannya ke catatan perangkat
  (`ShareReceiptStore.mergeOwned`). Dipanggil: saat status login berubah (`AuthStateListener` di `MusicVerseApp`), dan saat sheet
  Bagikan dibuka tetapi playlist belum punya catatan (`recordForOrPull` di `ShareLinkModel.autoUpdate`). Sekali per sesi login;
  gagal (offline) dicoba lagi lain kali.
- `ShareService.share()` di mode akun dengan id playlist: bila akun sudah punya tautan untuk playlist itu (ditarik dari akun), tautan itu
  diperbarui dan dipakai, TIDAK membuat baru. Galat jaringan saat memperbarui = berhenti (jangan buat kembar). Tautan mati/bukan milik
  akun = baru dibuatkan.
- Penarikan juga membuang catatan tautan AKUN yang sudah tidak ada di server (dicabut dari HP lain / catatan milik akun sebelumnya).
  Hanya bila daftar server tidak terpotong batas 300. Tautan tanpa akun (`a`) tidak pernah disentuh.
- Pengaman (`ShareRecord.pulled`): catatan hasil tarikan TIDAK disinkron otomatis dan TIDAK disapu sebagai yatim, karena di HP baru
  playlist bisa belum selesai disinkronkan (isi parsial menimpa tautan / dianggap kosong lalu dicabut). Tanda dilepas setelah
  pengguna membuka sheet Bagikan dan tautan berhasil diperbarui dari perangkat itu. Menghapus playlist di HP baru tetap mencabut tautannya.
- Yang BELUM ada: layar "Tautan yang kubagikan" (daftar yang bisa dilihat/dicabut pengguna). Datanya sudah tersedia (`listOwned`),
  tinggal UI bila mau.

## Keamanan (`firestore.rules`)
- `sharedPlaylists`: `get` publik, `list` ditolak. `create`: login, kode cocok `^u[2-9a-hjkmnp-z]{9}$`, indeks ikut dibuat.
  `update`/`delete`: hanya akun yang punya indeksnya (delete harus bersama penghapusan indeks).
- Kolom dikunci, judul 1-60, lagu 1-1000, `tracks` maks. 400.000 karakter, `createdAt/updatedAt` = waktu server.
  Klien juga menolak isi > 900.000 byte UTF-8 (batas dokumen Firestore 1 MiB).
- Indeks: baca hanya pemilik; kolom dikunci; `playlistId` dan `createdAt` tidak bisa diubah; delete hanya bila dokumen publik ikut hilang.
- Semua tulis lewat transaksi (gagal cepat saat offline, tidak diantre diam-diam). Bentrok kode diulang maks. 3 kali.
- Batas pemeriksaan dokumen di aturan (20 per transaksi/batch): buat = 3, perbarui = 4, hapus = 3 per pasangan.
- TIDAK ada batas laju per akun di Firestore (sengaja dibiarkan). Bila perlu nanti: App Check atau kuota lewat Cloud Function.
- Hapus akun (`AccountAuthModel.deleteAccount`) kini ikut menghapus semua pasangan tautan (5 pasangan per batch) sebelum profil dihapus;
  tanpa ini tautan akun yang dihapus tetap terbuka tanpa pemilik.

## Pasang
1. `firebase deploy --only firestore:rules` (atau tempel `firestore.rules` di Firebase Console > Firestore > Rules).
2. Web (opsional, untuk pratinjau `/p/u...`): `web/api/p.mjs` TIDAK berubah (tidak pernah membaca pemilik); env Vercel `FIREBASE_API_KEY`
   (kunci web publik dari `google-services.json`), `FIREBASE_PROJECT_ID` bila bukan `musicverse-app`.
3. Build: `./gradlew :shared:allTests :androidApp:assembleDebug`.
4. Indeks Firestore: kueri `orderBy(createdAt)` pada satu koleksi memakai indeks otomatis, tidak perlu indeks komposit.

## Berkas
Baru: `androidApp/.../firebase/FirestoreShareBackend.kt`. Diubah: `shared/.../share/ShareBackend.kt` (`create(playlist, playlistId)`,
`listOwned`, `OWNED_LIST_LIMIT`), `ShareReceiptStore.kt` (`pulled`, `mergeOwned`), `ShareService.kt` (`pullOwned`, `recordForOrPull`,
`onAccountChanged`, pakai ulang tautan, sapu/perbarui melewati `pulled`), `data/remote/SupabaseShareBackend.kt` (tanda tangan `create`),
`ShareCode.kt` (`newShareCode`), `ui/library/ShareLinkModel.kt` (`recordForOrPull`), `MusicVerseApp.kt` (`shareService`, penarikan saat login,
penyinkron melewati `pulled`), `ui/settings/AccountAuthModel.kt` (`eraseShares`), `firestore.rules`, `web/api/p.mjs` + `README.md`;
tes `ShareCodeTest`, `ShareServiceTest` (+14 tes: penarikan, pakai ulang, tanda `pulled`, pemangkasan, batas 300).

## Uji di perangkat
(1) Login, bagikan playlist, tautan berawalan `u`; (2) buka tautan dari HP lain tanpa login; (3) login akun yang sama di HP kedua,
perbarui/cabut tautan itu; (4) akun lain tidak bisa mengubah (rules menolak; app menjawab "bukan milikmu"); (5) mode pesawat saat
membuat tautan: galat jaringan, tidak ada tautan muncul belakangan; (6) keluar akun lalu bagikan: kembali ke `a`.
Baru: (7) di Console, dokumen `sharedPlaylists/<kode>` tidak punya kolom `ownerUid`, dan `users/<uid>/shares/<kode>` ada;
(8) HP kedua (data aplikasi dihapus), login, buka sheet Bagikan playlist yang sama: tautan LAMA yang tampil, bukan kode baru;
(9) di Rules Playground: akun B tidak bisa `create` indeks untuk kode yang sudah ada, tidak bisa `update`/`delete` dokumen akun A;
(10) hapus akun uji: dokumen `sharedPlaylists` dan `users/.../shares` miliknya hilang semua.

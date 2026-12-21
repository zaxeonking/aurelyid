# MusicVerse Listen Together — v29: nama room, Active rooms setelah dibuat, kode baru, Up next host

Basis: `MusicVerse-listen-together-v28-room-redesign.zip`.
STATUS: DITULIS, belum dikompilasi dan belum diuji (sesuai permintaan: tanpa build/test). Tes baru sudah ditambahkan tetapi belum dijalankan.
Tidak dikerjakan (sengaja): **Play Tebak Lagu**.

## 1. Room name (ubah nama setelah room dibuat)
- Menu titik tiga (host): baris **Room name** (menampilkan nama sekarang) -> popup ganti nama (maks. 80, kosong = nama bawaan).
- Header room kini menampilkan nama room; kosong = "<nama host>'s room" (ID: "Room <nama host>"). Kode room tetap tampil kecil di bawahnya.
- Server: `settings.title` (host saja, dibatasi jatah laju `other`). Disiarkan ke semua anggota lewat `settings.title`; `welcome.title` untuk yang baru masuk. Disimpan di snapshot (sudah ada `roomTitle`). Judul di direktori Active rooms ikut berubah.

## 2. Show in Active rooms setelah room dibuat
- Menu (host): baris **Show in Active rooms** dengan centang; bisa diubah kapan saja.
- Server: `settings.isPublic` (host saja). Dimatikan = baris direktori dihapus; dinyalakan = ditambahkan lagi (alur `#publishDirectory` yang sudah ada). `welcome.isPublic` + `settings.isPublic` memberi tahu klien.

## 3. New code
- Menu (host): **New code** -> konfirmasi (kode/tautan/QR lama tidak berlaku bagi yang belum masuk; yang sudah di dalam tetap).
- Protokol: klien `newcode` (host saja) -> server menyiarkan `{t:'code', code}` ke semua anggota yang sudah masuk. Klien memperbarui `code` (untuk sambung ulang) dan status `InRoom.code` (kartu undangan, tautan, QR ikut berganti). Toast "New room code ready" untuk host.
- Cara kerja di Durable Object: objek Room asli TETAP memegang room (nama objek = kode awal, disimpan sebagai `base`). Kode baru didaftarkan sebagai **alias** di objek `Room` lain (`claimAlias(base)`), yang hanya meneruskan koneksi/cover ke objek asli. Tanpa binding/migrasi baru.
  - Kode lama: ditolak `bad_code` untuk `ws` (objek asli membandingkan kode yang diminta dengan kode sekarang). Alias lama dilepas (`releaseAlias`) supaya kodenya bebas.
  - `init` menolak kode yang sedang menjadi alias aktif (tidak bisa dibajak room baru).
  - Alias membersihkan diri lewat alarm 25 jam dan dilepas saat room ditutup (`#wipe`).
  - Jeda 5 dtk antarpergantian (dibuang diam-diam). Baris direktori kode lama dihapus, kode baru diterbitkan.
  - URL cover tetap memakai kode awal (tetap valid; tidak dicek).
- Keterbatasan: anggota yang sedang putus tepat saat kode diganti akan gagal sambung ulang (`bad_code`) sampai dapat kode baru. Yang masih menunggu persetujuan host tidak menerima siaran `code`.

## 4. Up next untuk host
- Chip **Up next** kini tampil juga untuk host. Controller membangun `queueView` host dari antrean pemutar lokal (`updateHostQueueView`), hanya saat lagu/urutan/indeks berubah (bukan tiap detak). Dipakai `QueueCard` yang sama dengan tamu (hanya dilihat; tidak ada edit antrean).

## Berkas yang berubah
- Worker: `src/protocol.js`, `src/room-logic.js`, `src/room.js`; tes: `test/protocol.test.js`, `test/room-logic.test.js`.
- Shared: `TogetherProtocol.kt` (Settings.title/isPublic, NewCode, CodeChanged, Welcome.title/isPublic, `cleanRoomTitle`), `TogetherSession.kt` (InRoom.title/isPublic, reducer), `TogetherController.kt` (setRoomTitle/setRoomPublic/requestNewCode, onCodeChanged, queue host); tes: `TogetherProtocolTest.kt`, `TogetherSessionTest.kt`.
- Android: `TogetherModel.kt`, `ui/together/TogetherScreen.kt`, `values/strings.xml`, `values-id/strings.xml`.

## Deploy
Worker HARUS di-deploy ulang (`cd cloudflare/together && npx wrangler deploy`) sebelum APK baru dipakai: server lama mengabaikan `title`/`isPublic`/`newcode`. Klien lama tetap jalan di server baru (bidang baru diabaikan).

## Perlu dicek saat build pertama
- Kompilasi `TogetherScreen.kt` (dialog ganti nama memakai `OutlinedField` privat yang sudah ada) dan `when` pada `ServerMessage` (sudah ditambah `CodeChanged` di reducer dan controller).
- Jalankan `npm test` di `cloudflare/together` dan tes `shared` (tes baru belum pernah dijalankan).
- Uji dua ponsel: ganti nama -> tamu melihat nama baru; sembunyikan/tampilkan di Active rooms; New code -> kode lama ditolak, tamu yang sudah di dalam tetap terhubung, QR/tautan baru benar; Up next muncul di host setelah ada antrean.

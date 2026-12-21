# Listen Together v36 — judul lagu di kartu room + bagikan room ke chat publik

## Judul lagu di kartu room
- Worker: `publicSummary` (room-logic.js) menambah `nowPlaying` = "Judul · Artis" dari `state.track`. `directory.js` menyimpannya di kolom baru
  `now_playing` (ALTER TABLE otomatis) dan `/v1/together/rooms` mengembalikannya. Tidak ada panggilan tambahan: direktori memang sudah
  diperbarui tiap pesan host.
- Nilainya hanya berubah saat host mengirim pembaruan berikutnya (sesuai yang diminta); kartu di chat juga hanya segar tiap `ROOMS_REFRESH_MS`.
- Klien: `PublicTogetherRoom.nowPlaying`; `ChatRoomCard` menampilkan judul room, lalu lagu, lalu "@host · N mendengarkan".

## Tombol "Bagikan ke chat publik"
- Dialog Undang (tombol Invite), di bawah tombol Bagikan biasa. Hanya host; hanya bila room tampil di Room aktif (kalau tidak: toast petunjuk).
- `TogetherModel.shareRoomToPublicChat`: sambung chat publik bila belum, kirim tautan gabung, tunggu siaran balik (atau notice), putus lagi bila
  tadi kita yang menyambung dan layar chat tidak sedang terbuka. Hasil: `RoomShareResult` (Sent / NeedAccount / Cooldown / Failed).
- Batas per room: 1 tautan per 2 menit per kode room. Server (`public-chat-logic.js`, `roomShareMs`) menolak dengan `err room_rate` dari akun mana
  pun, jadi tempel manual pun kena; klien mengecek lebih dulu supaya cepat. `room_rate` adalah notice, bukan kegagalan sesi.

## Tes / status
- Worker: 141 lulus (+5). Kotlin: +1 tes (`roomRateIsANoticeNotAFailure`), belum dijalankan; tidak ada gradle di lingkungan ini. Android belum dikompilasi.
- Worker HARUS di-deploy ulang (`cd cloudflare/together && npx wrangler deploy`) supaya `nowPlaying` dan `room_rate` berlaku.

# Listen Together — 3 setelan di halaman Buat room
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`. Worker: `cd cloudflare/together && npm test` (77 tes lulus) lalu deploy ulang.

Tiga toggle (urutan sama dengan contoh): **Show in Active rooms** (sudah ada: `isPublic`, labelnya diganti), **Everyone can control the music** (baru, bawaan mati), **Members can request songs** (baru, bawaan hidup). Dipilih saat membuat room dan tidak bisa diubah setelahnya.

## Backend (`cloudflare/together`)
- `room-logic.js`: `guestControl` / `guestRequests` (konstruktor, `restore`, `snapshot`, `welcome`). Pesan baru `ctl` dari tamu: ditolak (`err forbidden/guest_control_off`) bila `guestControl` mati; bila hidup diteruskan ke host (`{t:'ctl', from, name, act, pos?}`), dibatasi 2/dtk burst 6. `suggest` dibalas `suggest_result accept:false` bila `guestRequests` mati (tidak sampai ke host).
- `protocol.js`: validasi `ctl` (`pause|resume|toggle|next|prev|seek`, `pos` ms 0..24 jam). `router.js` + `room.js`: terima & teruskan dua flag dari body create.
- Klien lama: tidak mengirim flag, jadi bawaan (kontrol mati, request hidup) = perilaku lama.

## Klien
- `TogetherProtocol.kt`: `ClientMessage.Control`, `ServerMessage.Control`, `Welcome.guestControl/guestRequests`. `TogetherSession.kt`: `InRoom.guestControl/guestRequests`.
- `TogetherController`: `createRoom(..., guestControl, guestRequests)`, `sendGuestControl(act, posMs)` (tamu), `guestControlHandler` (host).
- `TogetherModel`: `guestLocked` kini false bila room mengizinkan kontrol (UI tombol jeda/berikutnya/progres aktif). `PlaybackHost` tetap `transportLocked` (acak/ulang/pilih antrean tetap dikunci, ketuk lagu lain tetap minta keluar room), tapi aksi jeda/lanjut/toggle/berikutnya/sebelumnya/geser diteruskan lewat `setGuestControlSink` ke host, yang menjalankannya lewat `host.dispatch`. Tamu lalu mengikuti state host seperti biasa (tidak memutar lokal).
- `TogetherSuggestAction`: entri "Sarankan ke host" disembunyikan bila request dimatikan (`guestRequestsAllowed`).
- `TogetherScreen.kt`: dua `MvSettingSwitchRow` baru; string EN + ID.

## Uji
- Buat room dengan kontrol hidup: tamu ketuk jeda/next/geser -> host ikut berubah, lalu tamu ikut dari state host. Kontrol mati: tombol tamu tetap dikunci (speaker/bisu) seperti sebelumnya.
- Request mati: menu lagu tamu tidak punya "Sarankan ke host"; Request hidup: seperti biasa.
- Catatan: saat tamu sedang "Reconnecting" kontrol sesaat terkunci sampai `welcome` tiba (flag baru diketahui dari welcome).

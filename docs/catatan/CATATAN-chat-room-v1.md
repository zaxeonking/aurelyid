# Chat room Dengar bareng v1 (20 Des 2026)

Status: DITULIS. Tes Node Worker `cloudflare/together` dijalankan (93 lulus). Kotlin/Compose BELUM dikompilasi (sandbox tanpa Gradle).
Uji: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`. Catatan lama di `CATATAN-listen-together.md` (bagian chat lengkap
dengan balasan/reaksi/tautan/notifikasi) menggambarkan versi yang kodenya sudah tidak ada; yang berlaku sekarang adalah catatan ini.

## Perilaku
- Obrolan hidup bawaan di room baru. Host bisa mematikannya (`settings.chat`); mati = riwayat dibuang dan pesan dijawab `chat_off`.
- Hanya anggota BERAKUN (ID token terverifikasi) yang boleh menulis. Tamu membaca; mencoba menulis dijawab `need_account` (kode ini
  sudah tidak fatal di klien lama maupun baru). Dibisukan host = `muted`; kelebihan laju (lonjakan 4, lalu 1 pesan/2 dtk) = `rate`.
- Teks saja, maks. 300 karakter. Tautan, balasan, dan reaksi BELUM ada (`react` dijawab `chat_off`; tautan-saja diabaikan).
- Anggota baru menerima 20 pesan terakhir di `welcome.chatLog`. Riwayat hanya di memori server (hilang bila DO tidur/room ditutup).
- Room lama yang tersimpan `chat=false` tetap mati (host bisa menyalakan); room baru hidup.

## Berkas
- Server: `room-logic.js` (`#chat`, `chatLog`, `chatSeq`, settings, welcome, restore), tes di `test/room-logic.test.js` (6 tes chat).
- Klien: `TogetherController.sendChat` (hanya akun, tidak dibisukan), `ui/together/TogetherChat.kt` (`RoomChatPanel`),
  `TogetherScreen.kt` (tab Chat room memakai panel; tab Chat publik tetap "segera hadir"), string `together_chat_*` (EN + ID).
- Deploy: Worker (`npx wrangler deploy`) dan APK baru bersamaan.

## Tambahan (20 Des 2026, lanjutan)
- Saklar **Chat room** di Kelola > Pengaturan room (host): `HostSettingsDialog` di `TogetherSheet.kt` memanggil `model.setChatEnabled`. Mematikan = riwayat dibuang.
- Tombol **Bisukan / Lepas bisu** di popup anggota (host mengetuk avatar): `TogetherScreen.kt` memanggil `model.setMuted`; ikon ikut status (`VolumeX` / `Volume2`).
- String baru `together_chat_toggle_*`, `together_member_mute*`, `together_member_unmute*` (EN + ID). Belum dikompilasi.

## Notifikasi pesan baru (push lewat Worker)
- Alur: `room-logic.js` `#chat` -> `#queueChatPush` mengisi `res.pushes` (murni, teruji) -> `room.js` `#pushChat` -> `chatpush.js` -> Edge Function `send-push` (jenis baru `together_chat`) -> FCM -> `MvMessagingService`.
- Penerima: anggota berakun lain di room (tamu tanpa akun tidak punya token). Penjaga di `CHAT_PUSH`: cooldown 60 dtk per penerima, maks. 8 penerima per pesan, 120 push/jam/room (memori; reset bila DO tidur).
- Isi push memuat potongan teks pesan (120 karakter) dan lewat Supabase + FCM, seperti aplikasi chat pada umumnya; catat bila mau ditinjau.
- App: `PushType.TogetherChat`, kanal `mv_push_together_chat` (bisa dimatikan sendiri di Android), satu notifikasi per room (kunci = rute), ditahan bila app tampil di depan (`IMPORTANCE_FOREGROUND`; memutar musik lewat layanan latar tetap diberi tahu).
- Deploy: Worker (`npx wrangler deploy`), `npx supabase functions deploy send-push --no-verify-jwt`, APK baru. `PUSH_URL`/`PUSH_SECRET` sudah dipakai undangan; tanpa itu push chat diam (tidak error).
- Tes: Worker 101 lulus (5 tes baru di `room-logic.test.js`, 3 di `chatpush.test.js`). Kotlin belum dikompilasi; `PushPayloadTest` ada 1 tes baru.
- Batas: server tidak tahu app mana yang sedang tampil, jadi push tetap dikirim lalu dibuang klien (biaya panggilan tetap, dibatasi cooldown/anggaran).

## Belum ada
Tautan/balasan/reaksi di Chat ROOM (server room). Chat publik + tautan + balasan: lihat `CATATAN-chat-tautan-balasan-publik-v2.md`.

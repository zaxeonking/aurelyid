# Catatan rincian & lanjutan (per 22 Des 2026, versi 6.0.15, sampai V3.39)

Baca `CATATAN-KESALAHAN.md` sebelum mengubah kode.
Gaya ngobrol: santai (gua/lu), singkat.

## Berkas terbaru

| Bagian | Berkas | Catatan |
| --- | --- | --- |
| App | `Aurely-6_0_15-v3_39.zip` | Semua perubahan sejak v3.12 belum pernah di-compile |
| Rules | `firestore.rules` (versi V3.33) | Belum di-publish (sejauh catatan ini) |
| Server | `server-v3_8.zip` | Sudah jalan, tidak berubah |
| Web | `aurely-web-v3_16.zip` (dari v3_12; cek beda dengan v3_13) | Belum di-deploy (sejauh catatan ini) |

Jangan pakai zip v3.23 - v3.27: ada nama string ganda `friends_you`, build pasti gagal. Sudah dibetulkan di v3.28.

## Perubahan V3.22 - V3.39

- **3.22** Menu samping: Listen Together ikon headphone, Friends tetap ikon dua orang (`HomeHeader.kt`, `PlayerIcons.kt`).
- **3.23** Daftar chat lebih detail: foto besar, nama, lencana gelar, @username/#ID, streak, pesan terakhir, centang, "Kamu:", jam, titik belum dibaca. Tombol kanan bawah jadi ikon teman. Tanpa centang biru dan tanpa tab Global/Clan/Teman.
- **3.24** Tidak ada daftar user publik. Tombol teman membuka daftar semua teman (tombol Chat, tahan nama untuk menu). "Clear chat" jadi "Hapus chat" dan barisnya hilang dari daftar chat (hanya di HP ini). Rules `directory`: `allow read` jadi `allow get`.
- **3.25** Cari orang baru hanya lewat ID persis (atau QR/link). Kolom cari masih bisa menyaring teman sendiri pakai nama.
- **3.26** Playlist bareng dipindah dari daftar chat ke halaman Teman (di bawah Kode QR).
- **3.27** Balas dari notifikasi (digantikan 3.28).
- **3.28** Notifikasi gaya WhatsApp: satu per teman, pesan menumpuk, balas tanpa kutipan (tampil "Anda"), tombol Balas / Tandai dibaca / Senyapkan (`push/ChatNotification.kt`, baru).
- **3.29** HP bergestur: bilah navigasi tidak disembunyikan, supaya keluar app cukup sekali geser. Video penuh dan ambient tetap disembunyikan (`appearance/MvSystemBars.kt`).
- **3.30** Pindai QR di Listen Together bisa ambil gambar QR dari galeri (`TogetherQrScanner.kt`; `decodeQr` di `FriendQr.kt` dipakai bersama). Belum di-compile.
- **3.31** Kebijakan privasi app (`LegalDocs.kt`, Inggris) dan web (`content.ts`, Indonesia) disamakan: cari lewat ID, poin gelar, hapus chat, playlist bareng, sisa data setelah hapus akun. Belum di-compile.
- **3.32** Pindai QR teman (kamera/galeri): getar, ID diketik huruf demi huruf + titik memuat, baru profil muncul (`FriendQr.kt`). Belum di-compile.
- **3.33** Rules: `usernames` tidak bisa dibaca klien (`allow get: if false`), jadi profil tidak bisa dicari lewat username. Belum dites di Firebase.
- **3.34** Versi naik ke 6.0.15 (`VERSION`, `RELEASE_NOTES.md`).
- **3.35** Unfriend dan Hapus chat minta konfirmasi dulu (Batal / lanjut) di menu teman (`FriendChat.kt`). Belum di-compile.

- **3.36** Web tidak lagi menyebut nama layanan musik/lirik; footer pakai pernyataan independen. (Privasi app menyusul di 3.37.)

- **3.37** Terms dan privasi di app (`LegalDocs.kt`) tidak lagi menyebut nama layanan musik/lirik. Belum di-compile.

- **3.38** Perbaikan build: `import AppearancePrefs` di `ChatNotification.kt`.

- **3.39** Username bawaan `user<ID>` disembunyikan; ID di halaman Teman jadi kartu dengan tombol Salin. Belum di-compile.

## Langkah berikutnya (urut)

- [ ] 1. Build v3.39 di GitHub Actions. Kalau merah, kirim log; catat sebabnya di `CATATAN-KESALAHAN.md`.
- [ ] 2. Publish `firestore.rules` di Firebase Console.
- [ ] 3. Deploy `aurely-web-v3_16.zip` ke Vercel.
- [x] 4. Kebijakan privasi web hanya ada versi Indonesia (dicek di v3_12); teksnya sudah diperbarui.
- [ ] 5. Pasang di 2 HP, 2 akun, lalu tes.

Catatan: setelah rules di-publish, pencarian teman di APK lama akan gagal. Pasang APK baru di kedua HP.

- **3.40** Gelar selalu tampil (tanpa poin = gelar terendah). Gelembung sendiri ikut menampilkan nama, ID/@username, dan gelar; header chat menampilkan #ID kalau tak ada username. Belum di-compile.

- **3.41** Ketuk profil (kepala chat, foto di gelembung, menu Profile, hasil cari, halaman QR/link) membuka lembar profil yang sama dengan chat Together (`ui/friends/FriendProfile.kt`). Statistik hanya ada kalau orang itu pernah membuka chat publik Together. Belum di-compile.

- **3.42** Profil dikirim otomatis ke `profiles/{ID}` saat app dibuka (`friends/ProfileSync.kt`), tidak lagi bergantung pada chat publik. Perlu publish rules baru dan perbarui server (`friends.js`, hapus akun ikut menghapus `profiles`). Privasi web belum disamakan. Belum di-compile.

- **3.43** Foto orang di daftar chat, daftar teman, cari, menu teman, "Kirim ke", dan playlist bareng membuka lembar profil; chat publik memakai `profiles` kalau server belum punya. Anggota dan chat room Together BELUM (server belum mengirim ID akun). Belum di-compile.

- **3.44** Nama dan @username ikut membuka lembar profil. Belum di-compile.

- **3.45** Tahan pesan di chat pribadi: Hapus untuk saya, Hapus untuk semua (pesan sendiri), dengan konfirmasi. Perlu publish rules baru. Belum di-compile.

## Daftar tes

1. Berteman lewat ID, QR, dan link `/f/<id>`; ketik username orang lain tidak boleh menemukan apa-apa.
2. Daftar chat: isi baris, gelar (perlu rules baru dan kedua akun pernah membuka chat), titik belum dibaca.
3. Hapus chat: baris hilang, mulai lagi dari daftar teman, pesan baru dari teman muncul lagi.
4. Chat: centang, pemisah tanggal, auto scroll, reply (geser, tahan, ketuk kutipan).
5. Menu teman: Profile, Pin, Mark as Read, Mute, Hapus chat, Unfriend, Blokir, Copy ID.
6. Notifikasi (app ditutup): beberapa pesan menumpuk, balas masuk ke HP lawan, Tandai dibaca, Senyapkan, geser hilang.
7. Titik tiga lagu > Kirim ke teman; Together > undang > Ajak; Gabung dari notifikasi.
8. Chat Together publik dan room.
9. "Lagi dengerin", playlist bareng (buka dari halaman Teman, tombol kembali balik ke situ), streak.
10. Gestur: keluar dari Beranda sekali geser; bagian bawah (mini player, tab) tidak bertabrakan. Cek juga HP 3 tombol kalau ada.
11. Ikon menu Listen Together dan Friends sudah beda.
12. Together > Pindai QR > Galeri: screenshot QR room langsung gabung; gambar lain muncul "Itu bukan QR room Aurely"; coba juga saat izin kamera ditolak.
13. Teman > Kode QR > Pindai (kamera dan galeri): getar, animasi ID, lalu profil. Link `/f/<id>` langsung profil tanpa animasi.

## Batasan yang diketahui

- Notifikasi chat hanya mengambil sampai 8 pesan terakhir.
- Balasan dari notifikasi yang berlabel gagal bisa saja terkirim menyusul saat online; cek chat sebelum kirim ulang.
- Isi notifikasi disimpan di HP sampai dibuka/digeser; belum dihapus saat keluar akun.
- Di chat room Together, @username dan gelar orang lain kemungkinan tidak muncul (perlu perubahan server).
- Poin gelar disimpan di `directory`; bisa dibaca akun lain yang tahu ID-nya.
- Hapus chat tidak menghapus di HP teman atau server; pasang ulang app memunculkannya lagi.
- Daftar "Kirim ke" di undangan playlist hanya 5 teman.
- Hapus playlist hanya membersihkan 50 riwayat terakhir.
- Berhenti berteman tidak mengeluarkan orang itu dari playlist bareng.

## Belum dikerjakan

- Skor kecocokan musik.
- Recap bareng.

## Lain-lain

- Gambaran UI fitur Teman: https://claude.ai/artifact/R56r1p8gP5UdcSFMniDzDQ (sketsa per V3.26, bukan screenshot).

## Riwayat sampai V3.21

**V3.12 - V3.21**: Unfriend, chat pribadi didesain ulang, Clear chat, menu bawah teman, reply, chat Together disamakan, auto scroll, kirim lagu pindah ke titik tiga lagu.

## Riwayat sampai V3.11

**V2 (fitur teman)**
- Ajak Dengar Bareng dari chat; tombol Gabung di chat dan notifikasi (tidak mengeluarkanmu dari room lain).
- Kirim lagu yang sedang ada di pemutar (lagu lokal tidak bisa).
- "Lagi dengerin": hanya teman (maks. 50), bawaan nyala, dianggap basi setelah 15 menit.
- Centang: c1 terkirim, c2 redup sampai, c2 terang dibaca. Titik belum dibaca di menu Teman.

**V3**
- Playlist bareng: maks. 10 anggota, 200 lagu, undang lewat chat atau `https://aurely.my.id/c/<id>`; harus berteman dengan pemilik.
- Streak chat: tampil mulai 3 hari; dua-duanya kirim minimal 1 pesan/lagu per hari (WIB).
- Streak playlist: semua anggota memutar minimal 1 lagu playlist itu >= 30 detik per hari.
- Riwayat dengar: siapa, lagu apa, jam berapa (50 terakhir).

**V3.1** Halaman Teman ala WA: tombol + kanan bawah, halaman cari, halaman permintaan pertemanan.
**V3.2** Perbaikan error build `PushNotifier.kt` dan `HomeHeader.kt`.

**V3.5** Perbaikan cari teman: profil hanya menampilkan username asli (bukan turunan nama tampil); cari juga mencocokkan nama akun publik (300 akun pertama menurut username). V3.7: semua akun publik (tombol privat dihapus), username dibuat otomatis saat app dibuka; kebijakan privasi app dan web disesuaikan. Belum di-compile.

**V3.8** Notifikasi "ditolak" (perlu server v3.8 dan app baru). Belum di-compile.

**V3.9** Share playlist dari Library: kirim salinan atau bareng (sinkron dua arah, `friends/Mirror.kt`). Belum di-compile dan belum dites.

**V3.11** QR teman (Kode saya / Pindai kode, geser), link `aurely.my.id/f/<id>`. Perlu deploy web. Belum di-compile.


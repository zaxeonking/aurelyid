# Chat publik ala video referensi (20 Des 2026)

Status: DITULIS. Worker Node: 136 tes lulus (`cd cloudflare/together && node --test`). Kotlin/Compose BELUM dikompilasi dan BELUM
dicoba di perangkat (sandbox tanpa Gradle/jaringan). Jalankan: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

Acuan: rekaman layar halaman Dengar Bersama, tab "Public chat".

## Yang berubah di tampilan (`ui/together/TogetherChat.kt`)
- Kepala: "411 orang online" di tengah (tanpa titik aksen). Bila ada pengirim yang diblokir: "N diblokir - Buka semua blokir".
- Pesan beruntun dari pengirim yang sama (jeda < 5 menit) dikelompokkan: nama hanya di pesan pertama kelompok, foto profil hanya di pesan
  terakhir, jarak antar pesan dalam kelompok rapat. Sudut gelembung yang menghadap foto mengecil di pesan terakhir.
- Balas: GESER gelembung ke kanan (ikon balas muncul dari kiri, getar singkat saat melewati 56 dp, lepas = balas, pegas kembali).
  Ikon balas di samping gelembung dihapus. Bilah "Membalas @nama" di atas kolom tulis tetap (kini dengan awalan @).
- Menu tekan-lama: latar diburamkan (Android 12+) dan digelapkan, salinan gelembung di atas, lalu kartu: Balas, Salin, Laporkan,
  Blokir @nama (merah). Pesan sendiri hanya Balas + Salin. Di chat room (bukan publik) hanya Balas + Salin.
- Tombol panah-bawah di kanan-bawah daftar saat tidak di dasar; lencana = jumlah pesan orang lain yang masuk selagi menggulir ke atas.
  Pesan baru TIDAK lagi menyeret daftar ke bawah kalau kita sedang membaca ke atas (kecuali pesan kita sendiri).
- Pesan hanya-emoji (maks. 16 karakter) tampil besar tanpa gelembung.
- Kartu undangan room: tautan gabung MusicVerse (`parseTogetherLink`) di pesan tampil sebagai kartu (label Dengar bersama, sampul, judul,
  "@host - N mendengarkan", tombol Gabung). Data dari direktori room publik (`refreshPublicRooms`, disegarkan tiap 20 dtk selagi panel
  tampil); room yang tidak terdaftar tampil dengan kode saja. Tombol Gabung hanya di tab lobi (tidak di halaman room). Tautan tidak
  pernah memicu apa pun sendiri: gabung hanya lewat ketukan.

## Blokir dan laporan
- Blokir: murni di perangkat. `TogetherModel.blockChatUser(fromId)` menyimpan id tampilan pengirim (hash uid dari server, stabil antar
  sesi) di KeyValueStore (`mv2:together:pchatBlocked:v1`, maks. 200). Pesan pengirim itu disaring dari daftar. "Buka semua blokir" ada di kepala.
- Laporkan: klien kirim `{t:"report", mid}` (`ClientMessage.Report`, `TogetherPublicChat.report`). Pesan langsung disembunyikan di perangkat.
  Server (`public-chat-logic.js`): hanya akun, hanya pesan yang masih ada di riwayat, bukan pesan sendiri, sekali per akun per pesan, maks. 10 per jam.
  Laporan dicatat di tabel DO `pchat_reports` (200 terakhir) dan `console.log('pchat-report', ...)` untuk `npx wrangler tail`.
  Server mengirim `{t:"reported", mid}`; klien mengabaikannya (UI tidak menunggu jawaban).
- PENTING: tanpa deploy Worker baru (`npx wrangler deploy`), pesan `report` dibuang server (jenis pesan tidak dikenal). Pesan tetap
  tersembunyi di perangkat pelapor, tetapi tidak ada laporan yang sampai ke operator.

## Belum ada / perlu dicek di perangkat
- Tombol "Bagikan room ke chat publik" (sekarang undangan masuk bila pengguna menempel tautan gabung di pesan).
- Subjudul kartu room memakai host + jumlah pendengar; lagu yang sedang diputar belum ada di direktori room publik (server hanya menyimpan
  judul, deskripsi, host, pendengar, sampul).
- Geometri ikon baru (salin, laporkan, blokir, headphone, panah-bawah) dan efek blur menu belum dilihat di perangkat.
- Gestur geser vs gulir vertikal LazyColumn dan `combinedClickable` di gelembung yang sama perlu dicoba di perangkat.

# Kartu profil di chat publik (layar penuh) - 21 Des 2026

Status: DITULIS. Worker Node: 145 tes lulus (`cd cloudflare/together && node --test`). Kotlin/Compose BELUM dikompilasi dan BELUM dicoba
di perangkat (sandbox tanpa Gradle). Jalankan: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.
Acuan: rekaman layar chat publik, mengetuk foto pengirim membuka kartu profil.

## Perilaku
- Ketuk foto pengirim (pesan orang lain, di pesan terakhir kelompok) -> lembar profil naik dari bawah sampai LAYAR PENUH.
- Tarik ke bawah dari kepala lembar, atau dari isi yang sudah di puncak: lembar turun ke posisi intip (sudut atas membulat), tarik/lempar lagi = tutup.
  Menggeser isi ke atas selagi lembar turun menaikkan lembar dulu. Ketuk bayangan di belakang atau tombol Kembali = tutup.
- Bagian atas = KARTU IDENTITAS yang sama dengan kartu di atas Pengaturan (`IdentityCardContent`, dipecah dari `IdentityCard`; foto, gelar,
  lagu/playlist/disukai, artis teratas), diisi angka milik orang itu dari server. Tanpa data server: baris kepala sederhana (foto, nama).
  Di bawahnya layout sengaja BEDA dari aplikasi acuan dan TANPA streak (app ini tidak punya streak): @handle + "Bergabung <bulan tahun>"; dua kotak angka berdampingan (menit sebulan terakhir, kali diputar); Lagu andalan = kartu sampul 120 dp yang digeser
  mendatar dengan nomor di pojok; Artis andalan = daftar baris (foto bulat 40 dp + nama) dalam satu kartu.
- Titik tiga kanan atas -> "Blokir @handle" (merah). Tidak ada untuk diri sendiri. Memblokir menutup lembar dan menyembunyikan pesannya (sama dengan menu tekan-lama).
- Tanpa data dari server: kartu tetap tampil dengan foto/nama dari pesan dan petunjuk "belum ada ringkasan dengar". Memuat = tiga titik.

## Profil sendiri di Pengaturan
- Mengetuk kartu identitas di atas Pengaturan membuka lembar profil layar penuh yang SAMA (`ProfileSheet`), diisi data perangkat sendiri
  (`rememberOwnProfile` = `buildProfileSummary` dari riwayat putar + playlist; tanpa server). Ikon pensil tidak lagi di kartu Pengaturan;
  ia muncul di kartu di dalam lembar ini dan membuka halaman Akun (lembar menutup). Tanpa menu titik tiga/Blokir. "Bergabung" = waktu pasang aplikasi pertama kali (`firstInstallTime`; tanggal buat akun tidak bisa dibaca dari sini, dan pasang ulang me-reset-nya).
- `IdentityCard` (stateful, dari perangkat) dan `IdentityCardContent` (stateless) kini punya `onOpen`/`onClick` untuk ketukan badan kartu.

## Data (Worker, perlu deploy ulang)
- Klien akun mengunggah ringkasan DIRINYA SENDIRI tiap chat publik tersambung (`profile`): angka kartu identitas (lagu, playlist, disukai, total putaran, artis teratas), menit + putaran 30 hari,
  5 lagu dan 5 artis teratas. Dihitung di perangkat dari riwayat putar (`buildProfileSummary` -> `computeRecap(Month)`). Foto artis tidak ada
  di perangkat, jadi gambar artis = sampul lagu terbaru dari artis itu.
- Orang lain meminta lewat `pget {id}` (id tampilan = `fromId` pesan, hash uid) dan dijawab `pprofile` (atau `none`). Tamu boleh membaca; hanya akun yang boleh mengunggah.
- `public-chat-logic.js`: `profile` maks. 1 per 15 dtk per akun (kelebihan dibuang diam-diam), `pget` per koneksi lonjakan 8 lalu 1/dtk,
  maks. 5000 profil (yang paling lama tidak diperbarui dibuang). `since` = pertama kali profil tercatat, tidak berubah saat diperbarui.
- `public-chat.js`: tabel DO `pchat_profiles (id, ts, json)`, dimuat saat DO bangun. Foto akun = `picture` dari ID token (bukan kiriman klien), disimpan di lampiran soket.
- `protocol.js`: `cleanProfileSummary` (bilangan bulat tak negatif dengan batas, daftar pendek, hanya URL https, handle a-z 0-9 . _).

## Tambahan isi (selain kartu identitas dan kotak angka)
- Tipe pendengar Rekap (persona), tiga angka variasi (lagu berbeda, artis berbeda, hari aktif x/30), kartu batang Pola mingguan (7) dan Jam dengar (24)
  dengan batang puncak berwarna aksen, jumlah putaran di tiap lagu/artis andalan. Semua dari `computeRecap(Month)` yang sudah ada.
- Worker membuang `persona` di luar 7 nilai yang dikenal, dan `hourly`/`weekly` yang panjangnya bukan 24/7.

## Privasi
- Yang tampil ke semua orang di chat publik: nama tampil, foto akun, @handle (dari NAMA TAMPIL, bukan email), tanggal pertama profil tercatat,
  menit/putaran 30 hari, 5 lagu + 5 artis teratas. Tidak ada email, uid, atau riwayat lengkap.
- Belum ada tombol untuk menyembunyikan profil. Kalau mau: tambah pengaturan "Tampilkan ringkasan dengar di profil" dan lewati `uploadProfile`
  (server menyimpan catatan lama sampai tergeser; perlu pesan `profile` kosong/`pdel` untuk menghapusnya).

## Berkas
- BARU `ui/together/PublicProfileSheet.kt` (lembar + isi), `shared/.../together/TogetherProfile.kt` (tipe, `buildProfileSummary`).
- UBAH `TogetherChat.kt` (foto bisa diketuk, panel membuka lembar), `TogetherModel.kt` (`profileSource`, `publicProfiles`, `requestPublicProfile`),
  `MusicVerseApp.kt` (mengisi `profileSource` dari `playLogRepository`), `TogetherProtocol.kt`, `TogetherPublicChat.kt`, string `together_profile_*` (en + id).
- Tes: `ProfileSummaryTest`, `TogetherPublicChatTest.profileRoundTrip`, 4 tes di `public-chat-logic.test.js`.

## Perlu dicek di perangkat
- Gerak tarik/gulir lembar (nested scroll) dan inset status bar di dalam Dialog layar penuh; menu titik tiga (Popup di dalam Dialog).
- Deploy Worker: `cd cloudflare/together && npx wrangler deploy`. Tanpa itu `profile`/`pget` dibuang server, kartu hanya menampilkan "belum ada ringkasan".
- Profil seseorang baru ada setelah ia membuka chat publik sekali dengan versi baru dan Worker baru.

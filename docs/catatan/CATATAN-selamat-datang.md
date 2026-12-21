# Selamat datang (pemasangan baru) — 2026-11-21
DITULIS, TIDAK dikompilasi/dicoba di perangkat.

- Baru: `androidApp/.../welcome/WelcomeScreen.kt` (`WelcomeGate`, 4 halaman: Sambutan, Fitur, Izin notifikasi, Privasi).
- Diubah: `AppRoot.kt` (isi aplikasi dibungkus `WelcomeGate`), `MainActivity.kt` (izin notifikasi TIDAK lagi diminta otomatis), `strings.xml` (`welcome_*`).
- Penanda selesai: KV `musicverse:welcome:v1`. Hapus kunci itu untuk melihat layarnya lagi.
- Izin notifikasi hanya diminta saat tombol "Izinkan notifikasi" ditekan; halaman dilewati bila SDK < 33 atau sudah diizinkan.
- Izin audio (folder Lokal) tetap diminta saat fitur itu dibuka.
- Pengguna lama yang memperbarui juga melihatnya sekali (penanda belum ada).
- Tautan Privasi/Ketentuan membuka `LegalScreen` penuh; Kembali menutupnya.
- Halaman Sambutan: logo 4 batang beranimasi (tumbuh bergantian lalu bergoyang pelan) + judul/isi muncul bertahap; diam bila "Kurangi gerakan".
- CoverImage: motif sampul cadangan kini diklip ke kotak (`clipToBounds`); sebelumnya lingkaran 'Sun' meluber dan tampak sebagai 2 bulat abu-abu terpotong di bawah hero playlist.
- Sesudah "Setuju & mulai": layar "Menyiapkan" (`PreparingScreen`) menunggu font (`rememberMvFonts(onSettled)`) + urutan peluncuran (`startDownloads` -> `StartupProgress.launchSettled`), min 1,5 dtk, maks 12 dtk (offline tidak menahan). Lalu isi aplikasi dikomposisi 1,2 dtk di balik penutup (pemanasan animasi/gambar pertama) sebelum penutup memudar. Font + peluncuran sudah jalan sejak proses mulai, jadi biasanya sebagian besar selesai saat pengguna membaca Selamat Datang. Pengguna lama (penanda ada) langsung masuk.
- Berkas: `welcome/StartupProgress.kt` (baru), `WelcomeGate` (fase Loading/Welcome/Preparing/Warm/Ready), `MusicVerseApp.startup`, `RuntimeFonts.kt` (`onSettled`), `strings.xml` (`prep_*`).
- Halaman izin kini punya dua baris, masing-masing dengan tombol "Izinkan" sendiri: Notifikasi (Android 13+) dan Musik & audio (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` lewat `localAudioPermissionFor`, untuk folder Lokal). Izin yang sudah diberikan tidak ditawarkan; halaman dilewati bila keduanya sudah ada. Tombol bawah = "Nanti saja" sampai semua dijawab, lalu "Lanjut".
- Izin di halaman Selamat Datang kini WAJIB (2026-11-23): tombol bawah mati ("Izinkan semua untuk lanjut") sampai Notifikasi + Musik & audio diizinkan; tidak ada "Nanti saja". Status dibaca dari sistem dan dibaca ulang saat ON_RESUME. Sesudah ditolak sekali, tombol baris menjadi "Pengaturan" (buka info aplikasi lewat `openAppSettings`) karena dialog sistem bisa tak muncul lagi. DITULIS, belum dikompilasi/dicoba.
- Pemutar penuh (2026-11-23): jarak seek bar -> tombol kontrol dirapatkan (status 20->16 dp, jarak status 12->2 dp, jarak kontrol 12->8 dp) supaya blok judul/lirik/seek bar turun mendekati kontrol; sampul mengisi sisa ruangnya.

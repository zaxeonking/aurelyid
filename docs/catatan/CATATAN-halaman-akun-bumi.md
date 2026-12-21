# Halaman Akun bertema Bumi (26 Nov 2026)

Belum dikompilasi / diuji di HP (tidak ada Android SDK di lingkungan ini). Tolong build lalu cek di layar.

## Alur
1. Pengaturan > kotak **Account** (di atas judul "Settings"), lebih besar sedikit dari baris pengaturan.
   - Belum masuk: kiri = profil bawaan MusicVerse (logo di lingkaran aksen), kanan = "Sign-in / Sign-up" + "with Google".
   - Sudah masuk: foto + nama + email.
2. Ketuk kotak -> **Halaman Akun** (latar Bumi, warna ikut tema):
   - Sudah masuk: foto profil tengah atas -> username -> kotak ganti username (Ganti / Simpan / Batal) -> kotak **Sign out**
     -> (kartu passkey bila layanan siap) -> teks merah **Remove account** (tanpa kotak, tetap ada dialog konfirmasi).
   - Belum masuk: logo MusicVerse tengah atas -> kotak Sign-in / Sign-up.
3. Ketuk Sign-in -> **layar masuk penuh** (menutup seluruh layar, latar Bumi di dasar) -> "Lanjutkan dengan Google"
   -> Google menampilkan lembar izin nama/email/foto -> sukses -> kembali ke Halaman Akun yang sudah berisi profil untuk diedit.

## File
- BARU `ui/settings/AccountEarth.kt` : Bumi (Canvas, tanpa aset gambar): halo atmosfer, laut, daratan & awan berputar pelan, garis tepi bercahaya,
  bintang berkedip. Memakai warna tema (laut = accentDeep, daratan = accent, halo = accent, tepi = coral). "Kurangi gerakan" = diam.
- BARU `ui/settings/AccountScreen.kt` : Halaman Akun (logika foto/ganti nama/keluar/hapus akun/passkey dipindah dari kartu lama, tidak diubah).
- UBAH `ui/settings/AccountGoogleLoginScreen.kt` : tema Bumi, teks izin, tombol "Lanjutkan dengan Google". Login Credential Manager + Firebase TIDAK diubah.
- UBAH `ui/settings/SettingsHubScreen.kt` : kotak Account lebih besar, logo MusicVerse sebagai profil bawaan, membuka AccountScreen.
- UBAH `ui/settings/AccountSyncScreen.kt` : kartu akun lama dihapus (pindah ke AccountScreen); diganti pintu masuk ke halaman Akun
  (laci Beranda > profil tetap berfungsi lewat layar ini).

## Catatan
- Login tetap native (Credential Manager) supaya konfigurasi OAuth/SHA-256 yang sudah jalan tidak disentuh; layar masuknya penuh dan bertema.
  Kalau mau benar-benar halaman web Firebase (WebView), itu perubahan OAuth terpisah dan berisiko: Google menolak login di WebView.
- Warna dan ukuran Bumi (tinggi 330 dp di Akun, 380 dp di layar masuk) ada di `AccountEarthHero` / pemanggilnya.

## Revisi: Bumi dari angkasa + aurora (26 Nov 2026)
`AccountEarthHero` digambar ulang: langit berbintang, tirai aurora bergoyang (aksen -> coral), lengkung Bumi malam dengan lampu kota
berkelompok dan pendar atmosfer di tepinya. Halaman Akun dan layar masuk dibungkus `MvDarkScope` supaya selalu gelap seperti angkasa
(aksen/warna tetap ikut tema, tema terang pun tetap terbaca). Parameter: `height`, `horizon` (posisi cakrawala), `atBottom`.

## Revisi: kontras teks & posisi tombol (26 Nov 2026)
- `AccountScreen.kt`: kartu Passkey jatuh di atas pendar tepi Bumi yang terang -> teks hilang. Ditambah lapisan hitam (alpha 0.58) di bawah kaca; teks hint memakai `ink` alpha 0.85.
- `AccountGoogleLoginScreen.kt`: tombol "Explore without an account" dinaikkan (spacer tetap 22 dp di bawah teks syarat, bukan didorong ke dasar) supaya tidak bentrok dengan tombol Home melayang. Diberi lapisan hitam alpha 0.5 karena dekat pendar tepi Bumi.
- Belum dikompilasi / diuji di HP.

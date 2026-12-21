# Layar "Memuat konfigurasi" (pemasangan baru + tiap pembaruan) - 2026-11-26
DITULIS, belum dikompilasi/dicoba di perangkat.

- Tujuan: saat app pertama kali dibuka setelah dipasang atau diperbarui, semua yang dibutuhkan dimuat dulu di balik layar "Menyiapkan", baru app dibuka.
- Penanda: KV `musicverse:prepared-version:v1` = versionCode terpasang (`WelcomeScreen.kt`, `PREPARED_VERSION_KEY`). Versi beda = layar tampil sekali, lalu ditandai (SESUDAH pemanasan selesai; bila proses dimatikan di tengah, diulang).
- Alur `WelcomeGate`: pemasangan baru -> Selamat Datang -> Menyiapkan. Habis pembaruan (penanda Selamat Datang ada, versi beda) -> langsung Menyiapkan. Versi sama -> langsung masuk. Pengguna lama yang memperbarui ke versi ini melihatnya sekali.
- Langkah sekarang 4: Font -> Konfigurasi (baru) -> Data & unduhan -> Pemanasan tampilan. Persen = status nyata, tiap langkah 25%.
- "Konfigurasi" (`MusicVerseApp.startConfigurationLoad`, thread latar, maks. 8 dtk `CONFIG_LOAD_MAX_MS`): database dibuat + playlist, koleksi tersimpan, riwayat, sesi akun + foto profil dimuat. Tiap bagian `runCatching`; gagal/lambat tidak menahan.
- Berkas: `welcome/StartupProgress.kt` (+`config`, `configSettled`), `welcome/WelcomeScreen.kt`, `welcome/PreparingVisuals.kt` (`PrepChecklist` 4 baris), `MusicVerseApp.kt`, `strings.xml` (+`prep_cfg_t/d`, id & en).
- Lihat layar lagi tanpa update: hapus kunci `musicverse:prepared-version:v1`.

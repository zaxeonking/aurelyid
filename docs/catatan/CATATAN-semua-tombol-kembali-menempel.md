# Semua tombol Kembali ikut menempel saat digulir (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Aturan: tombol lama yang ikut menempel (tidak ada tombol baru/salinan), diberi jarak atas/bawah dan latar pekat (bg 92%) supaya isi yang lewat tidak tembus.
Yang SUDAH menempel sebelumnya (tidak diubah): Pengaturan (`SettingsHeader`), Hukum, placeholder, Jelajah, Playlist saya, Riwayat, Rangkuman, Semua lagu/detail/artis/album di Cari, Tema.

Yang ditambah sekarang:
- **Cari > Podcast (acara terbuka)**: tombol Kembali dulu item biasa di panel (ikut tergulir pergi). Sekarang lewat `backSpec` di `stickyHeader` kolom cari (satu tombol, sama seperti Artis); item lama di `podcastPanelItems` dihapus.
- **Pustaka > Spotify / YouTube Music / Apple Music**: `RemoteTopBar` (daftar akun dan detail playlist) jadi `stickyHeader` dengan latar pekat + jarak 4 dp.
- **Hubungkan akun / kelola layanan** (`AccountConnectFlow`, 2 layar): `BackPill` memakai `pinOnScroll(scroll)` + `pinned = true` (sama seperti Hukum).
- Tombol Kembali bulat melayang di Playlist saya sudah tetap di layar; tidak diubah.

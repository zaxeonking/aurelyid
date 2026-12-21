# Hapus animasi "muncul" di halaman yang baru dibuka (kecuali banner) - 2026-11-29
DITULIS, belum dikompilasi/dicoba di perangkat.

- `designsystem/MvModifiers.kt`: `Modifier.mvIn(...)` (memudar + naik 10 dp bertingkat per item) sekarang no-op di
  seluruh aplikasi (Beranda, Jelajah/Cari, Pustaka, Unduhan, Pengaturan, Akun, dll., ~90 pemanggil). Tanda tangan dipertahankan.
- `designsystem/MvMotionKit.kt`: `mvItem()` tidak lagi memudar-masuk (item daftar yang baru dimuat langsung tampil).
  Pergeseran urutan & memudar-keluar saat dihapus tetap ada. Parameter baru `fadeIn` untuk pengecualian.
- `ui/home/HomeScreen.kt`: banner beranda memakai `mvItem(fadeIn = true)`; animasi carousel banner (`HomeBanner.kt`) tidak disentuh.
- Tidak disentuh: popover/dialog (`mvPopIn`), animasi interaksi (tekan, dadu, laci profil), angka berjalan di Rekap, pemutar.

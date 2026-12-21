# Layar penuh: bilah navigasi sistem disembunyikan - 2026-11-29
DITULIS, belum dikompilasi/dicoba di perangkat.

Masalah: di HP dengan navigasi 3 tombol, bilah tombol sistem (+-48 dp) mendorong nav bar MusicVerse + mini player ke atas,
aplikasi terasa pendek.

- `appearance/MvSystemBars.kt` (baru): `applyAppDefault(window)` = sembunyikan bilah navigasi (tombol MAUPUN garis gestur),
  bilah status tetap tampil, perilaku `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` (geser dari bawah = bilah muncul sementara di
  atas aplikasi, tata letak tidak melompat).
- `MainActivity.kt`: dipasang di `onCreate` dan tiap `onWindowFocusChanged(true)` (sesudah dialog/keyboard/izin/kembali
  dari aplikasi lain).
- `ui/player/AmbientMode.kt`: ambient tetap menyembunyikan semua bilah; saat keluar hanya bilah status yang kembali
  (dulu `show(systemBars())` akan memunculkan lagi bilah navigasi).
- `shell/MvAppShell.kt`: jarak bawah minimum nav bar MusicVerse 8 -> 12 dp, karena kini menempel ke tepi layar.

Dicek di HP: navigasi 3 tombol, navigasi gestur, keyboard di Cari, dialog/sheet, mode ambient, rotasi, HP berponi.
Ingin bilah status ikut hilang (layar penuh total)? Ganti `show(statusBars())` jadi `hide(...)` di `MvSystemBars`.

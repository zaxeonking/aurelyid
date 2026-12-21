# Laci/rail profil Beranda ikut tema - 2026-11-29
DITULIS, belum dikompilasi/dicoba di perangkat.

`ui/home/HomeHeader.kt` (`HomeMenuDrawer`, `DrawerProfileRow`, `DrawerSection`, `DrawerRow`, `DrawerRailTooltip`):
- Dulu dipatok kaca gelap `#0D0D11` + teks putih di semua tema. Sekarang:
  - kaca = `card` tema (alpha 0,62 dengan blur / 0,95 tanpa blur),
  - teks & ikon = `ink` / `inkMuted` / `inkFaint` tema; butir aktif tetap `accent`,
  - kilau, garis pemisah, latar avatar kosong = `veil` tema (putih di tema gelap, hitam di tema terang),
  - tepi panel = gradasi `accent` -> `accentSoft` (seperti bilah nav bawah), cahaya bawah tipis beraksen,
  - tombol panah lebarkan/ciutkan = latar `accent`, panah `onAccent`,
  - tooltip rail = kartu tema + tepi aksen.
- Tidak diubah: tirai gelap di belakang laci, bayangan, titik hijau "online".

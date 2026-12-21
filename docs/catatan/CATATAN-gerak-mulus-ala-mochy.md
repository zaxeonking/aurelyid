# Catatan: gerak/transisi seluruh aplikasi dibuat ala Mochy (15 Des 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`, cek di build release/preview.
Acuan Mochy: `TouchFeedback.kt` (`pressBounce`), `PlaylistDetail`/`HeroCarousel`/`TopToast` (pegas 0,7-0,8 / 420-650), `ContainerTransform`.

Yang diubah di titik pusat (berlaku ke seluruh aplikasi):
- `mvPressScale` (`MvModifiers.kt`, dipakai tombol/kartu/baris/ikon di semua layar): mengecil dengan pegas kaku (1,0 / 1600), lepas
  memantul kembali (0,38 / 520) seperti `pressBounce`. Ketukan singkat memainkan tekanan 70 ms dulu. Kurangi gerak = langsung.
- `MvMotion.spatial()` (`MvTokens.kt`): 0,9 / 700 -> 0,8 / 550 (sedikit lebih hidup; dipakai `mvSwap`, `mvIconSwap`, dll.).
- `mvPopIn` (dialog/popup): pegas 0,78 / 400 -> 0,7 / 650, skala awal 0,92 -> 0,88.
- `MvReveal` (`mvRevealEnter`): tinggi membuka dengan pegas 0,85 / 500; `MvSlideUp`: geser masuk pegas 0,75 / 600 (keluar tetap tween singkat).
- Menu popup Beranda (`HomePopover`): skala masuk pegas 0,7 / 650 dari 0,85.

SENGAJA tidak diubah (keputusan sebelumnya, lihat `CATATAN-tanpa-animasi-ganti-halaman.md` dan `CATATAN-hapus-animasi-muncul-halaman.md`):
ganti halaman tetap tanpa animasi dan `mvIn` tetap no-op. Bila ingin transisi halaman ala Mochy (container transform pegas 0,88 / 150
buka, tween 560 ms tutup), itu pekerjaan terpisah di `shell/PageTransition.kt` (SUDAH dikerjakan: lihat `CATATAN-transisi-halaman-ala-mochy.md`).
Belum disentuh: sheet pemutar mini <-> penuh, bottom nav, toast, geser-item (SwipeActions).

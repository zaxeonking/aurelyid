# Catatan: animasi navbar lensa liquid glass (26 Nov 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

Meniru animasi rekaman referensi (hanya geraknya; desain & warna tetap MusicVerse). Satu file: `shell/MvBottomNav.kt`.

- `NavLensSim.lift` (0..1) dihitung di loop pegas yang sudah ada: 1 selama diseret, sebanding sisa jarak saat meluncur
  (jadi mengecil menjelang mendarat), 0,5 saat sekadar ditekan. Naik cepat (laju 20), turun pelan (laju 9).
- Lensa terangkat: skala +30% lebar / +42% tinggi (melewati tepi atas-bawah bar), isi aksen menipis 78% jadi bening,
  garis coral di atas lensa memudar.
- Lapisan atas lensa (di atas ikon, tidak menangkap sentuhan): kilau putih di atas, pendar aksen di bawah, garis cahaya
  dalam, dan tepi pelangi (aksen, coral, ink, accentSoft) yang urutan warnanya bergeser mengikuti posisi lensa.
- Ikon di bawah lensa membesar sampai +38% (efek kaca pembesar).
- Bar melar 2,5% lebar / 6% tinggi dan tepinya berkilau gradien aksen -> coral selama lensa terangkat.
- Kurangi gerakan: `lift` = 0 (tanpa efek).

**Perlu dicek di HP:** bila lensa yang membesar terpotong di atas/bawah, berarti wadah navbar di `MvAppShell` memotong
(clip) — kurangi skala tinggi di `lensScaleY()` atau beri ruang di wadahnya.

## Pembaruan: efek melar bar + kaca pembesar ikon dinyalakan lagi (26 Nov 2026)
`shell/MvBottomNav.kt`, belum dikompilasi/dijalankan. Bar melar +2,5% lebar / +6% tinggi (`BAR_STRETCH_X/Y`) dan ikon di bawah lensa
membesar sampai +38% (`ICON_MAGNIFY_EXTRA`), keduanya sebanding `lift` (nol saat diam / kurangi gerakan / bar menciut).
Ubah konstanta ke 0f untuk mematikan salah satunya.

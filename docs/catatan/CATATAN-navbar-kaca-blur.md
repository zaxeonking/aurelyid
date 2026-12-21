# Catatan: navbar berefek kaca seperti rekaman referensi (27 Nov 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

Berbeda dari `CATATAN-navbar-lensa-liquid-glass.md` (hanya gerak lensa), ini mengubah TAMPILAN kaca bilah navigasi.

- `designsystem/MvBackdrop.kt`: `LIVE_BACKDROP_BLUR` dinyalakan (true). Efeknya juga menyalakan blur latar kartu mini player
  (di rekaman, mini player juga kaca). Mahal: halaman direkam ulang tiap frame gulir. Bila gulir berat, set `false`;
  bilah dan mini player otomatis kembali ke tampilan lama (card ~95%).
- `shell/MvBottomNav.kt`:
  - Latar bar = blur konten di belakangnya (`mvBackdropBlur`, `NAV_BLUR_RADIUS` 20 dp) + tint `card` `NAV_GLASS_TINT_ALPHA` 0,34.
    Naikkan alpha bila ikon kurang terbaca, turunkan bila ingin lebih bening.
  - Kilau atas dan garis cahaya dalam diperkuat; tepi bar diganti `drawGlassRim` (putih terang kiri-atas & kanan-bawah,
    semburat warna tema di ujung kiri/kanan).
  - Lensa tab aktif lebih cerah dan tembus pandang (lapisan veil + aksen lebih tipis).
  - Hanya aktif bila gaya permukaan = Kaca dan Android 12+ (`supportsBlur`). Gaya Solid/Garis dan Android < 12 tidak berubah.

**Belum dikerjakan:** isi lensa belum benar-benar membiaskan/membesarkan latar (hanya ikonnya yang membesar); di rekaman
lensa terangkat juga lebih besar melewati tepi bar (gerak itu sengaja dibatasi di catatan sebelumnya).

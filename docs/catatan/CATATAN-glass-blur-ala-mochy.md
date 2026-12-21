# Catatan: tema Kaca — latar diblur seperti navbar Mochy (15 Des 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

Referensi Mochy: `FrostedGlass.kt` = tint 78% di atas blur besar (`GlassChromeBlurRadius` 48).

- `MvBackdrop.kt`: posisi blur kini pakai `positionOnScreen` (bukan `positionInRoot`) agar benar di jendela Popup/Dialog.
  Efek blur dipasang tiap gambar (bukan lewat SideEffect). Radius bawaan 28 -> `GLASS_BLUR_RADIUS` 32 dp.
  BARU `LocalMvPageBackdrop` (tidak pernah di-null-kan) untuk permukaan di jendela terpisah.
- `MvModifiers.kt` `mvSurface`: parameter baru `overlay` ; tint kaca berblur 0,58/0,64 -> `GLASS_TINT_CARD` 0,74 / `GLASS_TINT_RAISED` 0,78.
- `MvAppShell.kt`: menyediakan `LocalMvPageBackdrop`.
- `HomeHeader.kt`: menu popup (Search songs / Search artists / ... / Listen together) kini `floating + overlay` => latar diblur.
- `MvGlassPopup.kt`: popup Pengaturan memblur latar halaman (tint 0,78) bila didukung.
- `MvBottomNav.kt`: blur navbar = `GLASS_BLUR_RADIUS`, tint 0,34 -> 0,62 supaya tulisan di belakang tidak tembus.

Tuning: ubah `GLASS_BLUR_RADIUS`, `GLASS_TINT_CARD`, `GLASS_TINT_RAISED`, `NAV_GLASS_TINT_ALPHA`.
Bila gulir berat: `LIVE_BACKDROP_BLUR = false`.

## Tambahan: gaya Outline juga (15 Des 2026)
- `mvSurface` cabang Outline: bila `floating` dan blur didukung, latar diblur + tint `bg` 0,78 + garis outline tetap. Kartu di dalam halaman tidak berubah.
- `MvBottomNav.kt`: navbar gaya Outline ikut blur (tint `bg` 0,62 + garis veil 18%).
- Mini player dan menu popup Beranda otomatis ikut karena memakai `mvSurface(floating = true)`.

## Tambahan: latar mini player = warna sampul, semua tema (15 Des 2026)
- `MiniPlayer.kt`: `MvMiniPlayer` kini pembungkus. Latar kartu PEJAL (tidak bening/kaca) memakai warna dominan sampul lagu aktif
  (`CoverAccentSync`), dianimasikan 260 ms saat ganti lagu; warna terlalu terang digelapkan (`miniFill`, luminans maks 0,2) supaya teks terbaca.
  Isi dipasang di `MvDarkScope` sehingga teks/ikon selalu terang di tema apa pun. Sebelum sampul terbaca dipakai aksen tema.
  Isi lama dipindah ke `MiniPlayerBody` (param baru `fill`). Mode `bare` (morph ke pemutar penuh) tidak berubah.
- `MiniDock.kt`: meneruskan `coverUrl = player.coverUrl`.
- Blur/tint kaca untuk mini player tidak lagi dipakai; navbar dan menu popup tetap kaca berblur.

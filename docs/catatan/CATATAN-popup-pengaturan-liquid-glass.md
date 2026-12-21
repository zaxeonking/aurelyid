# Catatan: popup di semua halaman Pengaturan jadi liquid glass (26 Nov 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

- BARU `designsystem/MvGlassPopup.kt`:
  - `LocalMvGlassPopups` (default false).
  - `Modifier.mvPopupSurface(shape)`: kaca = dasar warna latar tema 94% (teks tetap terbaca di atas scrim) + kilau aksen + `mvLiquidGlass`; selain itu kartu solid lama.
  - `MvPopupButton`: kaca = kapsul liquid glass (Primary teks aksen, Danger teks merah, Secondary teks ink); selain itu `MvButton` lama.
- UBAH `MvConfirmDialog` (`MvOverlays.kt`) dan `MvNoticeDialog` (`MvNoticePopup.kt`): pakai dua helper di atas.
- UBAH `AppRoot.kt`: `LocalMvGlassPopups provides (route is AppRoute.Settings)` membungkus semua halaman, jadi hanya halaman
  Pengaturan (hub, Akun, Akun & sinkron, Cadangan, Tema, Putar, Unduhan, Equalizer, Pembaruan, Playlist, dll.) yang kaca.
  Halaman lain (Pustaka, Unduhan, dsb.) tidak berubah.
- Warna mengikuti tema aktif (aksen + latar). Di halaman Akun ikut gelap karena `MvDarkScope`.
- Layar login web (YouTube/Apple/Spotify) adalah layar penuh, bukan popup, jadi tidak diubah.

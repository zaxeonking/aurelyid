# Bagian C: pegas item list, lempar sheet, pudar sampul (26 Nov 2026)

Belum dikompilasi, belum dijalankan, belum diprofil (tidak ada Gradle/perangkat). Uji di build `preview`/release, bukan debug.

## C1. Perpindahan item list jadi pegas
- `designsystem/MvTokens.kt`: `MvMotion.placement()` (0.9 / 700, ambang `IntOffset.VisibilityThreshold`) + import `VisibilityThreshold`, `IntOffset`.
- `designsystem/MvMotionKit.kt`: `mvItem()` dan `mvPlace()` memakai `placement()` menggantikan `tween(emphasizedMs)`. Fade masuk/keluar tetap tween. Berlaku ke semua pemakai (119).

## C2. Lepas sheet membawa kecepatan jari
- `designsystem/MvOverlayHost.kt` (`settle`): tutup memakai pegas tanpa pantulan (`StiffnessMedium`, ambang 1 px), bukan `tween(180)`; kurangi-gerakan = `snap()`. Batal-tutup kini membawa `velocityY` (sebelumnya 0).
- Metrolist (`SwipeBackLayout`) memakai `StiffnessMediumLow`; di sini sengaja lebih kaku supaya tutup sheet tidak terasa lambat. Turunkan bila ingin lebih lembut.

## C3. Pudar sampul 500 ms -> 220 ms
- `ui/image/CoverImage.kt`: `CROSSFADE_MS = 220` (angka dari `CrossfadeArtwork` Metrolist). Fade yang dilewati untuk gambar dari memori (juga di Metrolist) belum dibuat; Coil `crossfade` di sini tidak membedakannya.

Belum dikerjakan (usulan D): predictive back halaman (`SeekableTransitionState`), pegas sheet/scrim, umpan balik tekan tombol.

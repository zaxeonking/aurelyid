# Sampul ala Auralys (v29) + modul legacy (v31)

Status: **BELUM dikompilasi dan BELUM dijalankan di perangkat.** Hanya modul TypeScript yang diuji dengan HTTP tiruan.

## Aplikasi Kotlin (dari overlay v29)
- Sampul offline: `OfflineCoverStore` + `OfflineCoverInterceptor` (Coil 3, okhttp3 ikut dari `coil-network-okhttp`;
  bila build menolak, tambahkan dependensi okhttp ke `androidApp`).
- Sampul cadangan iTunes lalu Deezer (`CoverFallback.kt`), ukuran baku `CoverSize`, sampul kustom playlist.
- Sampul bergerak Apple Music (HLS via media3), saklar di Pengaturan > Pemutaran, MATI secara bawaan. Jalur tidak
  resmi (token dibaca dari web music.apple.com).
- Spotify Canvas TIDAK ada di aplikasi Kotlin.

## Folder `legacy/` (untuk MusicVerse legacy Capacitor/React; bukan bagian build Gradle)
- `src/animated-cover/`: `animatedCover.ts` (repositori + sumber Apple), `AnimatedCoverLayer.tsx` (butuh `hls.js`),
  `capacitorHttp.ts`, `spotifyToken.ts`, `spotifyCanvasSource.ts` (nonaktif sampai `canvasHash` + `operationName` diisi).
- `android/spotifytoken/SpotifyTokenPlugin.kt`: plugin Capacitor penangkap token anonim web player (butuh
  `androidx.webkit:webkit`, daftarkan di MainActivity legacy).

## Perbaikan build v35
- CI gagal: `Unresolved reference 'ViewTreeLifecycleOwner'` di `AnimatedCoverView.kt` (baris 22 dan 85). Di versi lifecycle
  yang dipakai kelas itu tidak bisa diakses dari Kotlin; diganti ekstensi `View.findViewTreeLifecycleOwner()` (satu
  keluarga dengan `setViewTreeLifecycleOwner` yang sudah dipakai `FloatingPlayerService`). Belum dikompilasi ulang.

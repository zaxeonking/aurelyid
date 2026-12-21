# Perbaikan: sampul bergerak + klip Video hilang setelah update (23 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests`, lalu di perangkat.

Dugaan penyebab (dari membaca kode, belum dibuktikan di HP): sebelum Canvas Spotify ditambah, Apple per album adalah SATU-SATUNYA sumber.
Kini sumber per lagu (Spotify: pencarian ID -> jalur langsung -> titik akhir pihak ketiga 12 dtk -> iTunes klip) berjalan DULU dan Apple album
paling akhir, jadi satu sumber macet/mati menahan atau membatalkan sampul Apple (pindah lagu sebelum selesai = hasil dibuang).

Perubahan:
- `AnimatedCover.kt` (`AnimatedCoverRepository.find`): sampul album ikut dicari PARALEL setelah 2,5 dtk bila sumber per lagu belum menjawab;
  rantai per lagu dibatasi 9 dtk (dilepas, tidak di-memo). Klip per lagu tetap diutamakan bila ada.
- `SpotifyCanvasSource.kt`: batas waktu titik akhir pihak ketiga 12 dtk -> 4 dtk.
- `AppleAnimatedCoverSource.kt` (`AppleTokenProvider`): bila `/us/browse` gagal coba `/`; coba hingga 8 skrip `/assets/*.js` (bundel `index-*` dulu),
  termasuk skrip berurl absolut, bukan hanya skrip pertama. Token yang sama dipakai impor tautan Apple Music + sinkron Apple.
- `MusicVideoFinder.kt`: kata pengisi judul ditambah (official, video, clip, hq, uhd, 1080p, 60fps, explicit, remaster); selisih durasi 6 -> 8 dtk.
  Tetap ketat: perlu penanda resmi atau kanal artis, tanpa lirik/live/remix/audio.
- Tes baru (`CanvasAndVideoTest`): `slowTrackChainDoesNotBlockAlbumCover`, `fastTrackClipWinsAndAlbumIsNeverAsked`.

Bila masih tidak muncul: Logcat tag `MusicVerse`, cari `sampul bergerak [...]`, `canvas ...`, `klip [...]`. Cek juga "Kurangi gerakan"/animasi sistem
(mematikan sampul bergerak DAN pil Video).

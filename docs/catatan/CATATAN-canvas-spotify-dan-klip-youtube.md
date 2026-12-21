# Canvas Spotify + klip resmi YouTube di pemutar penuh (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests` dan `:androidApp:assembleDebug`.
Terinspirasi cara kerja fitur "Canvas" Metrolist (hanya idenya; kode ditulis sendiri, Metrolist berlisensi GPL-3.0).

## Perilaku (semua di bawah saklar Pengaturan > Pemutaran > "Sampul bergerak", MATI secara bawaan)
1. **Canvas Spotify (otomatis)**: klip tegak 9:16 berulang, bisu, mengisi sampul (dipangkas tengah). ID lagu Spotify diambil dari
   `Track.externalUrl` bila ada; kalau tidak, dicari anonim lewat `SpotifySourceApi.searchTrackByTitle` lalu DICOCOKKAN
   judul + artis + durasi (selisih <= 3 dtk). Klipnya diambil dari titik akhir publik pihak ketiga
   (`SPOTIFY_CANVAS_ENDPOINT`), hanya URL https `*.scdn.co` yang dipercaya.
2. **Apple Music (cadangan)**: tetap seperti sebelumnya (per album), dicoba bila lagu tidak punya Canvas.
3. **Video klip resmi YouTube (pil Audio | Video)**: untuk lagu biasa, `MusicVideoFinder` mencari video YouTube lalu memilih yang
   KETAT cocok: judul sama (setelah nama artis + "official video" dibuang), ada artis (judul/kanal), ada penanda
   "official video"/"music video", tanpa lirik/live/remix/audio/dst., durasi <= 6 dtk dari lagunya. Tak yakin = tanpa pil.
   Video baru diunduh setelah Video diketuk, diputar bisu dan disinkronkan ke audio (pemutar yang sama dengan mode video podcast).

## Berkas
Baru: `shared/.../animatedcover/SpotifyCanvasSource.kt`, `MusicVideoFinder.kt`, tes `CanvasAndVideoTest.kt`.
Diubah: `AnimatedCover.kt` (`TrackCoverSource`, `trackSources`, kunci memo per lagu), `AnimatedCoverView.kt` (pangkas-tengah
berdasarkan ukuran video asli, `LocalMusicVideoFinder`), `PodcastVideoCover.kt` (`SongVideoCover` + `VideoModeCover` bersama),
`AppRoot.kt`, `MusicVerseApp.kt`, string EN + ID.

## Perlu dicek di perangkat
1. Titik akhir Canvas pihak ketiga bisa mati/berubah bentuk: bila Canvas tak pernah muncul, cek `SPOTIFY_CANVAS_ENDPOINT`.
2. Pencocokan klip YouTube sengaja ketat; bila terlalu sering tanpa pil, longgarkan `MAX_DURATION_DIFF_SEC` atau penanda.
3. Saat mode Video aktif, pemutar Canvas di bawahnya tetap berjalan (tertutup video); bila boros, jeda saat Video dipilih.
4. Klip dengan intro berbeda dari audio akan bergeser beberapa detik (sinkron hanya koreksi posisi).

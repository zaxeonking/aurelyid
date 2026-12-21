# Port penanganan Canvas + Video ala Mochy (18 Des 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle/Kotlin). Uji: build `:androidApp`, lalu di perangkat.

Sumber rujukan (Mochy-Music-main): `ui/player/CanvasArtworkPlayer.kt`, `CanvasLookupStore.kt`, `video/YouTubeVideoSession.kt`, `video/YouTubeVideoSurface.kt`.
API publik tetap kompatibel: `AnimatedCoverStage`, `AnimatedCoverLayer`, `rememberAnimatedCoverUrl`, `rememberVideoCoverPlayer`, `VideoCoverSurface`.

## Canvas / sampul bergerak
- `ui/image/CanvasVideoSession.kt` (baru): SATU thread khusus (`MvCanvasVideo`) menjalankan semua pemutar canvas; penyangga kecil
  (2-6 dtk, 4 MB) alih-alih jatah video bawaan media3; trek audio dimatikan; `CanvasTexture` menjaga SurfaceTexture tetap hidup
  sampai dekoder melepasnya; cache disk TERPISAH `canvas_video` (300 MB LRU) dari cache video YouTube (768 MB); deteksi MIME
  (m3u8/mp4/webm); mutu terbaik (`clearViewportSizeConstraints` + `forceHighestSupportedBitrate`) kecuali Penghemat Data aktif.
- `ui/image/AnimatedCoverView.kt`: pemutar lama (ExoPlayer di thread utama, dibuat ulang per URL) diganti sesi di atas.
  Tambahan opsional: `fallbackUrl` (dicoba bila URL utama galat), `isPlaying` (canvas berhenti saat lagu dijeda), `fit`.
  Dekoder dilepas penuh saat aplikasi di latar (dulu hanya dijeda). `rememberAnimatedCover` baru mengembalikan objek lengkap.
- `ui/image/AnimatedCoverLookupStore.kt` (baru): hasil pencarian per lagu disimpan di HP (`cacheDir/animated_cover_lookups.json`,
  maks 2000 lagu, tulis ditunda 3 dtk, berkas samping + rename). Ada: 7 hari. Tidak ada: 2 jam (sengaja pendek, lihat di bawah).
  Tanpa internet, "tidak ada" tidak disimpan. Siap dipakai layar penyimpanan: `keptAnimatedCoverBytes`, `forgetKeptAnimatedCovers`.
- `shared/.../AnimatedCover.kt`: field baru `fallbackUrl: String? = null` (bawaan null, tes lama tetap valid).
- `FullPlayer.kt`: `FlagshipCover` menerima `isPlaying`, dan kedua `AnimatedCoverStage` memakainya.

## Video (mode Video / klip / podcast)
`ui/image/VideoCoverView.kt` ditulis ulang; `VideoModeState`, `VideoPlayerOwner`, `VideoFullscreen` tidak berubah.
- Pemutar hidup di thread khusus (`MvVideoCover`); `VideoCoverPlayer` kini memegang ExoPlayer sendiri dan dilepas lewat `RememberObserver`
  (tetap bersih walau komposisi dibatalkan sebelum sempat dipasang).
- Tampilan hanya meminjamkan SurfaceTexture (`attach`/`detach`): beberapa tampilan boleh bersamaan, yang terbaru mendapat gambar,
  saat ia pergi yang sebelumnya mengambil alih tanpa muat ulang. Bingkai dipaksa tergambar ulang di permukaan baru saat dijeda.
- Sinkron ala Mochy menggantikan 1,03x/0,97x tetap: posisi lagu dikirim bersama waktu pengambilannya (antrean telat tidak
  dihitung selisih); selisih kecil ditutup dengan kecepatan sebanding selisih (maks ±12%, tenang di bawah 40 ms); seek keras
  hanya bila selisih >1,5 dtk, diarahkan ke depan sepanjang waktu seek terakhir (dipelajari per koneksi), tidak pernah saat video
  menyangga. Batas jarak antar seek (3 dtk) dari versi lama DIPERTAHANKAN karena seek HTTP mahal.
- Dekoder perangkat keras yang tak mau mulai diserahkan ke dekoder berikutnya; `REPEAT_MODE_ONE`; trek audio mati.
- Cache disk + prefetch + `ChunkedDataSource` + jalur `plain` MusicVerse dipertahankan. Prefetch kini membaca
  `readyFraction` yang diisi thread video (dulu membaca player langsung).
- Baru, belum dipakai UI: `VideoCoverPlayer.isStalled` (menunggu jaringan) untuk pemuat.

## Lanjutan (18 Des 2026): tiga butir yang dulu ditunda
Status sama: DITULIS, belum dikompilasi/dijalankan.

### 1. Celah balapan texture saat pindah lagu cepat (`native_window_api_connect failed`)
Jeda `CANVAS_SETTLE_MS = 700` (= `CanvasSettleMs` Mochy) di `AnimatedCoverView.kt` sudah dipasang: pemutar canvas baru dibuat
hanya setelah URL stabil 700 ms (`produceState` diulang tiap URL berganti). Tidak ada kode baru; yang tersisa pengecekan Logcat di HP.

### 2. Seek bar dan tegak <-> layar penuh di mode Video (`VideoCoverView.kt`)
- Lompatan posisi lagu (>1 dtk dari perkiraan geraknya) dikenali sebagai seek bar. Selama masih bergeser: `SyncMode.Hold`
  (video dibiarkan, tidak seek tiap tik). Begitu tenang: `SyncMode.Jump` = SATU seek ke posisi baru, juga bila video masih
  menyangga dari seek lama (tujuan lama sudah basi; dulu tik menunggu dan gambar tampak beku). Batas jarak antar seek 3 dtk
  tidak menghalangi Jump.
- Tak ada tampilan sesaat (tegak -> layar penuh) tidak lagi menjeda video: `SURFACE_GRACE_MS = 1500`.
  Dulu `surfaces == 0` langsung menjeda lalu menyalakan lagi, sehingga gambar tertinggal dan harus mengejar.

### 3. Sesi video bersama + penurunan kualitas otomatis
- `VideoCoverSessions` + `VideoCoverLease`: satu pemutar per video (kunci = url|plain), dihitung pemakainya, ditahan 1,5 dtk
  setelah pemakai terakhir pergi, dan dijeda (`park`) selama menunggu. Pemilik baru mengambil pemutar yang sama tanpa muat ulang.
  Penerima `onFirstFrame`/`onError` kini bisa diganti (pemilik terbaru), dan pemilik baru langsung dikabari bila bingkai sudah tampil.
- Tak ada DASH multi-trek, tetapi `parseYoutubePlayerVideoStreams` sudah memberi beberapa resolusi. `YoutubeVideoStreamDto.lowerSteps`
  (baru, bawaan kosong) diisi `withLowerSteps` di `YoutubeStreamSession.videoStream`: resolusi lebih kecil, tidak di bawah
  `VIDEO_STEP_DOWN_MIN_HEIGHT = 360`, tertinggi dahulu, satu per tinggi. Berkas offline: kosong.
- Pemicu turun satu tingkat (muat ulang tepat di posisi gambar, prefetch ikut tautan baru):
  dekoder galat (init/query/decoding/format), >=45 bingkai terjatuh dalam 10 dtk (bawaan Mochy), atau 3x menyangga dalam 30 dtk
  tanpa seek dari kita (pengganti ABR). Dekoder -> batas perangkat `VideoDeviceCap` ikut turun, video berikutnya langsung mulai dari sana;
  jaringan -> hanya video itu. Tanpa tingkat di bawah: perilaku lama (`onError` -> coba HTTP polos / klien lain).
- Tes: `YoutubeDtoTest.withLowerStepsListsOnlySmallerSizes...`.
- Catatan: batas klip `VIDEO_COVER_MAX_HEIGHT` = 480, jadi tangganya praktis 480 -> 360. Bila ingin lebih panjang, turunkan
  `VIDEO_STEP_DOWN_MIN_HEIGHT` (mis. 240) atau naikkan batas klip.

## Sengaja TIDAK dibawa
- Pengambilan warna bingkai untuk latar ambient/flagship dan deteksi bar hitam (`VideoFrameSampler`, `ambientTones`, `VideoLetterbox`):
  bergantung pada sistem tema Mochy yang tidak ada di sini.
- Penyesuaian mutu mengikuti bandwidth di dalam satu berkas ala ABR DASH: tidak mungkin pada satu URL progresif; diganti pemicu di atas.
- Pengaturan "Simpan sampul bergerak" / "Kualitas terbaik": belum ada saklar; nilainya tetap (simpan: ya, terbaik: ya kecuali Penghemat Data).

## Yang perlu dicek di perangkat
1. Pindah lagu cepat: tidak ada patah di sheet/scroll; tidak ada "native_window_api_connect failed" di Logcat (celah balapan
   texture saat URL berganti dijaga lewat jeda 700 ms, sama seperti Mochy).
2. Jeda lagu -> canvas berhenti; lanjut -> jalan lagi. Ke latar -> dekoder lepas; kembali -> canvas muncul lagi.
3. Mode Video: tegak <-> layar penuh miring tanpa muat ulang; seek di seek bar -> gambar menyusul tanpa beku.
4. Tutup-buka aplikasi: lagu yang sudah pernah dilihat langsung dapat canvas tanpa menunggu Apple/Spotify.
5. TTL "ada" 7 hari: bila tautan CDN ternyata kedaluwarsa lebih cepat, turunkan `FOUND_FOR_MS` atau panggil
   `AnimatedCoverLookupStore.forget` saat semua tautan galat. Penyimpanan "tidak ada" 2 jam karena `AnimatedCoverRepository`
   mengembalikan null juga saat sumber hanya gagal; Mochy memakai 12 jam.
6. Mode Video, geser seek bar lalu lepas: gambar menyusul sekali tanpa beku, juga bila digeser berulang cepat atau saat lagu dijeda.
7. Mode Video, tegak <-> layar penuh berulang: tidak ada henti-lanjut dan tidak ada bingkai kosong; Logcat tidak menunjukkan pemutar dibuat ulang.
8. Perangkat lemah / jaringan dibatasi: video turun ke 360p sendiri (cek `playingHeight`), lalu video berikutnya mulai dari batas itu bila penyebabnya dekoder.

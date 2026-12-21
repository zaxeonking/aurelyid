# Video mode Video: panggung tidak lagi kosong biru + muncul lebih cepat (20 Des 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat dengan video podcast.

Gejala (rekaman layar): setelah Video diketuk, spinner berputar sebentar, lalu panggung biru kosong ~4 dtk padahal video berputar;
layar penuh langsung menampilkan gambar.

Penyebab: `frameShown` dinyalakan `onRenderedFirstFrame` milik PEMUTAR, yang bisa tergambar di permukaan lain (sampul mini) selagi texture
panggung baru dipasang. Sampul memudar menyingkap panggung yang belum punya gambar; dekoder baru menggambar ke permukaan baru di
keyframe berikutnya. Versi lama (`VideoCoverLayer`) tidak kena karena satu pemutar terikat langsung ke satu TextureView.

Perbaikan:
- `VideoCoverView.kt`: `VideoCoverSurface` memudar masuk saat texture INI menerima bingkai (`onSurfaceTextureUpdated`), bukan saat pemutar
  melapor bingkai pertama. Parameter baru `onDrawn` dipanggil sekali.
- `VideoMode.kt`: `VideoStageFrame` menyalakan `frameShown` lewat `onDrawn`; sampul/pil menunggu panggung sungguh punya gambar.
  Cadangan: `STAGE_FRAME_GRACE_MS` (1,2 dtk) setelah pemutar melapor bingkai, supaya tak menunggu selamanya bila tak ada panggung.
- `VideoMode.kt`: URL stream diambil lebih awal di latar (`STREAM_PREWARM_DELAY_MS` = 1,5 dtk setelah lagu dibuka). Hanya URL, bukan data
  video. Gagal = diam; ketukan Video mengambil ulang. Pengambilan oleh ketukan tidak menimpa stream yang sudah ada (menimpa = pemutar dibuat ulang).
- `VideoCoverView.kt`: penyangga awal video lebih kecil (mulai 1 dtk, 4 dtk setelah macet; jaringan lemah 2,5/6 dtk) karena video bisu.
Bila sering menyangga di jaringan lemah, naikkan lagi angka pertama di `setBufferDurationsMs`.

# Video podcast/klip menyangga terus: permintaan berpotongan (23 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat dengan video podcast.

Penyebab (sudah dicatat sebagai "belum ditangani" di catatan "Video lebih mulus"): `DefaultHttpDataSource` meminta `Range: bytes=N-` (terbuka),
dan server googlevideo untuk URL tanpa `ratebypass` menahan permintaan terbuka ke ~1x kecepatan putar. Penyangga tidak pernah terisi lebih
cepat dari putaran, jadi tiap kali ada riak jaringan video menyangga. Bukan soal resolusi.

Perbaikan:
- `ui/image/ChunkedDataSource.kt` (baru): membungkus sumber HTTP; satu bacaan dipecah jadi permintaan `Range` 2 MiB berurutan
  (cara yang sama dengan unduhan offline `OfflineVideoStore`, yang tidak ditahan). Total ukuran dari `Content-Range`; akhir berkas =
  potongan pendek / posisi mencapai total / 416. Server yang mengabaikan Range tetap jalan.
- `VideoCoverView.kt`: `DefaultDataSource.Factory(context, ChunkedDataSource.Factory(http))` (file:// offline tetap lewat DefaultDataSource).
  Ditambah `@file:OptIn(UnstableApi::class)` (kelas media3 yang dipakai berlabel UnstableApi).
Konstanta: `VIDEO_CHUNK_BYTES` (2 MiB). Bila masih menyangga di jaringan bagus, coba 1 MiB atau 4 MiB; bila 403 muncul, cek `markClientRejected`.
Tidak ada tes JVM baru (androidApp belum punya infrastruktur tes).

## Lanjutan: isi penyangga sampai seluruh video (23 Nov 2026)
Permintaan: setelah tiap 2 MB langsung lanjut terus sampai video penuh, tanpa menunggu. Disimpan di DISK (bukan RAM) supaya video berjam-jam aman.
- `ui/image/VideoPrefetch.kt` (baru): `VideoCache` (satu `SimpleCache` bersama di `cacheDir/video-cache`, LRU 768 MB, kunci `id`+`itag` URL googlevideo,
  jadi putar ulang video yang sama tidak mengunduh lagi) + `prefetchWholeVideo`: blok 2 MB berurutan TANPA jeda lewat `CacheWriter`.
  Mulai dari perkiraan posisi putar (episode dilanjutkan di tengah), terus ke ujung, lalu mengisi bagian awal. Berhenti: pemutar ditutup/ganti video,
  401/403/410/416, berkas habis, atau cache >95%. Gagal jaringan dicoba 3x (jeda 1/2/3 dtk). `FLAG_BLOCK_ON_CACHE` agar tidak mengunduh dobel
  bagian yang sedang dimuat pemutar.
- `VideoCoverView.kt`: pemutar membaca lewat `CacheDataSource` (hanya http/https; file:// offline tetap langsung) + `setCustomCacheKey`;
  `LaunchedEffect(player)` memulai prefetch begitu pemutar siap.
Dampak: memakai data seluler jauh lebih banyak (seluruh video diunduh walau hanya ditonton sebagian). Bila perlu, batasi hanya di Wi-Fi.
`CACHE_MAX_BYTES` / `PREFETCH_BLOCK_BYTES` ada di `VideoPrefetch.kt`. Belum dikompilasi/diuji di perangkat.

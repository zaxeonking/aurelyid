# Pilih lagu langsung jalan (tanpa jeda)

Status: Kotlin BELUM dikompilasi / dites. Uji di perangkat (crossfade menyala, lagu lain sedang main, ketuk lagu lain).

## Penyebab jeda
`PlaybackHost.dispatch` menunda aksi pilih lagu (`PlayQueue`/`PlayQueueItem`) dan Previous bila crossfade menyala dan lagu
lain sedang `Playing`: ia menunggu `runner.prepareFor(target, 4 dtk)` (resolve lagu tujuan lewat jaringan) SEBELUM
mengirim aksinya ke mesin. Selama itu tidak ada status memuat dan lagu lama masih berbunyi, jadi ketukan terasa tertunda
sampai 4 detik di semua daftar.

## Perbaikan
- `PlaybackHost.dispatch`: aksi selalu langsung dikirim. Pudar-silang (`armSkipBlend`) hanya dipakai bila lagu tujuan
  SUDAH siap (`runner.isPrepared`). `skipJob` dan `SKIP_PREPARE_TIMEOUT_MS` dihapus.
- `CoroutinePlaybackEffectRunner`: `isPrepared(track)`; `resolve` membatalkan persiapan lagu LAIN yang masih berjalan
  (tidak lagi berebut jaringan/CPU dengan lagu yang baru dipilih).

## Yang belum diubah (kandidat bila masih terasa lambat)
- Tahap lossless (`SourceMatcher`, `LOSSLESS_WAIT_MS` 6 dtk): bila penyedia lossless aktif, ia dicoba DULU dan baru
  sumber biasa dicari setelahnya; bila lossless lambat/tidak ada, tunggu bisa sampai 6 dtk sebelum sumber biasa.
- Resolve dan penilaian kandidat berjalan di thread utama (scope aplikasi `Main`); belum diprofil, jadi belum dipindah.

---
# Hasil cari: jarak tepi (gutter) Video/Album/Artis dan "Dari lirik" (16 Des 2026)
Bagian katalog (`CatalogSections.kt`: judul + baris Video/Album/Artis) dan "Dari lirik" (`LyricSearchSection.kt`) tidak
memakai gutter, jadi menempel ke tepi layar sementara kolom cari dan hasil lagu punya jarak. Kini keduanya memakai
`gutter` yang sama (`catalogSections(state, gutter, onOpen)`; `LyricHitRow(hit, gutter, onClick)`); area ketuk baris
tetap selebar layar (padding setelah `clickable`). Belum dikompilasi / dilihat di perangkat.

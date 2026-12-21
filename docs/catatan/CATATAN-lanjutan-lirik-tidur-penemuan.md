# Lanjutan fitur 7-10 + 2 ide baru, 23 Nov 2026

Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/jaringan). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## 1. Indeks lirik otomatis (latar belakang)
- `domain/lyrics/LyricIndexBackfill.kt`: `planLyricBackfill` (murni) memilih lagu unduhan yang belum terindeks dan belum dicoba
  dalam 14 hari, dibatasi 120 lagu/putaran DAN sisa tempat indeks (800 - terisi), supaya tidak menyingkirkan lirik yang dibuka pengguna.
  `LyricIndexBackfill.run` memanggil `LyricsLoader.prefetch` (salinan offline/cache dulu, baru jaringan), jeda 400 ms, mencatat
  lagu yang sudah dicoba di KV `mv2:lyric-index-tried:v1`.
- `lyrics/LyricIndexWorker` + `LyricIndexScheduler`: periodik 6 jam, syarat **sedang mengisi daya + baterai tidak lemah + ada jaringan**,
  anggaran 8 menit/putaran. Dipasang di `MusicVerseApp.onCreate`. Episode podcast dilewati.
- `LyricSearchIndex`: tambahan `indexedKeys()` dan `has(track)`.
- (Diselesaikan di CATATAN-penutup-kekurangan-lirik-tidur-penemuan.md: saklar + playlist/Disukai.) Belum: penanda
  "n lagu terindeks" di UI.

## 2. Ketuk hasil "Dari lirik" lompat ke baris
- `SearchActions.playTrackAt` / `SearchEnv.playTrackAt` -> `UserAction.PlayQueue(..., startAtSeconds)` (sudah didukung mesin).
  Mulai 2 dtk SEBELUM baris yang cocok. Lirik tanpa waktu (biasa) = putar dari awal seperti sebelumnya.
- Belum: waktu lirik tidak memperhitungkan offset lirik per lagu; lagu streaming yang butuh waktu muat bisa terasa tertunda sebelum lompat.

## 3. Baru kutemukan bulan ini
- `history/NewDiscoveries.kt`: `recentDiscoveries` (aturan "pertama kali diputar" sama dengan Rekap, jendela = awal bulan setempat sampai hari ini,
  urut paling sering diputar) dan `DiscoveryPlaylistSaver` (buat playlist "Baru kutemukan · <Bulan Tahun>"; bila sudah ada, hanya menambah lagu baru).
- UI: kartu di halaman Rekap (tidak tergantung rentang yang dipilih): 3 lagu teratas, "Putar semua", "Simpan jadi playlist".
- Belum: tidak otomatis dibuat tiap awal bulan (harus diketuk); jika riwayat dipangkas, lagu lama bisa terhitung "baru".
  `DiscoveryPlaylistSaver` belum punya tes (butuh repo palsu).

## 4. Pelacak jam tidur
- `domain/player/sleep/SleepLog.kt`: KV `mv2:sleep-log:v1` (maks. 120). `SleepTimerController` kini punya `onEvent`
  (Started/Extended/Fired/Cancelled); `PlaybackHost` mencatatnya. Saat timer habis, lagu yang sedang diputar menggantikan lagu saat mulai.
- `computeSleepStats`: hanya catatan 20.00-06.59 (tidur siang diabaikan), 60 hari terakhir, satu malam dihitung sekali (lewat tengah malam
  masih malam yang sama), median + kuartil 25/75%, rata-rata timer, 3 lagu pengantar. Minimal 3 malam baru tampil.
- UI: kartu "Pelacak jam tidur" di Rekap.
- Belum: mode "akhir lagu" tidak punya waktu habis, jadi dihitung dari saat timer dimulai; timer yang dibatalkan tidak dihitung;
  tidak masuk cadangan/ekspor; belum ada tombol hapus riwayat tidur (`SleepLog.clear()` sudah ada).

## Tes baru
`NewDiscoveriesTest`, `SleepLogTest` (log + statistik), `LyricIndexBackfillTest`.

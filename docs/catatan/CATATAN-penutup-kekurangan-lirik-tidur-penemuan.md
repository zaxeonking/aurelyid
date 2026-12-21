# Penutup kekurangan: indeks lirik, penemuan bulanan, timer "akhir lagu", offset lirik, tes penyimpan

Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/jaringan). Jalankan
`./gradlew :shared:allTests :androidApp:assembleDebug` lalu periksa tes baru di bawah.

## 1. Indeks lirik: Disukai + playlist, dan saklar
- `lyricBackfillCandidates` (LyricIndexBackfill.kt): urutan Disukai -> unduhan -> playlist disematkan -> playlist lain.
  Podcast (`ytpod:`) dan playlist "Podcast Disukai" dibuang; lagu kembar sekali. `LyricIndexWorker` memakainya.
- Saklar baru Pengaturan > Pemutaran "Indeks lirik di latar belakang" (kunci `mv2:lyric-index-auto:v1`, bawaan menyala).
  Mati = worker langsung selesai; lirik yang sudah terindeks tetap bisa dicari. Pembaca saklar: `StoredFlag` (data/storage).
- Catatan: batas 120 lagu/putaran dan 800 tempat indeks tetap. Playlist besar terisi bertahap, putaran 6 jam.

## 2. Playlist "Baru kutemukan" otomatis
- `planMonthlyDiscovery` + `MonthlyDiscoveryRunner` (history/NewDiscoveries.kt): saat aplikasi dibuka (tunda 15 dtk), bulan LALU
  yang belum diproses (KV `mv2:discovery-auto-done:v1`) disimpan lewat `DiscoveryPlaylistSaver`. Bulan berjalan tidak dibuat
  otomatis (masih berubah); kartu Rekap tetap bisa menyimpannya manual. Nama sama dengan tombol manual, jadi tidak kembar.
- Gagal menyimpan = tidak ditandai selesai (dicoba lagi). Bulan kosong ditandai selesai tanpa playlist.
- Saklar: Pengaturan > Pemutaran "Playlist penemuan bulanan" (`mv2:discovery-auto:v1`, bawaan menyala).
- Pemicu = saat aplikasi dibuka, bukan alarm tepat tanggal 1. Riwayat dibatasi 1.500 entri, jadi lagu lama yang terpangkas
  bisa terhitung "baru".

## 3. Timer "akhir lagu"
- `SleepTimerEvent.Started.trackEndsInMs`: sisa lagu saat timer dimulai -> `SleepRecord.expectedEndMs` (kunci JSON `x`).
- Saat mesin berhenti karena lagu habis (`stopAfterTrack` padam + status Ended), `PlaybackHost` memanggil
  `SleepTimerController.trackEndReached()` -> event `Fired` -> `endedAtMs` = saat lagu habis. Padam karena sebab lain
  (antrean diganti) = `trackEndAbandoned()` -> dianggap dibatalkan.
- `sleepAtMs` = endedAt ?: expectedEnd ?: mulai + menit. Durasi lagu tidak diketahui = tetap waktu mulai.

## 4. Offset lirik saat lompat ke baris
- `lyricJumpSeconds(waktuBaris, offset, leadIn=2)` (domain/lyrics/LyricJump.kt) = `waktuBaris - offset - leadIn`, min 0.
  `LyricSearchSection` kini mengirim waktu baris mentah; `AppRoot` membaca `lyricsHost.settings.offset(...)` lalu menghitung.
- Belum: mode waktu `Scaled` (rasio durasi) tidak diperhitungkan karena indeks tidak menyimpan rasio.

## 5. Tes
`DiscoveryPlaylistSaverTest` (repo palsu: buat/tambah/kembar/nama beda huruf/gagal buat/gagal tambah),
`MonthlyDiscoveryTest` (tanggal sipil, bulan lalu, Januari, zona waktu, runner), `LyricJumpTest`, tambahan di `SleepTimerTest`,
`SleepLogTest`, `LyricIndexBackfillTest`.

## Masih kurang
- Tombol hapus riwayat tidur dan masuk ke cadangan/ekspor (dari catatan sebelumnya).
- Penanda "n lagu terindeks" di UI.

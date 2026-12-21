# Fitur baru (di luar Metrolist), 23 Nov 2026

Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/jaringan). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## Sleep timer: perpanjang + goyang (sebagian sudah ada)
Pudar 30 dtk dan "akhir lagu" SUDAH ada sebelumnya. Yang baru:
- `SleepTimerController.extend(minutes)`: menambah timer menit yang berjalan (batalkan pudar, jadwal ulang, batas 12 jam dari sekarang).
- `ShakeDetector` (murni, 3 sentakan > 2,4 g dalam 0,9 dtk, jeda 1,5 dtk) + `SleepShakeListener` (akselerometer, hanya terdaftar
  selama timer menit berjalan). Goyang = +15 menit (`SLEEP_SHAKE_EXTEND_MIN`). Tombol "Tambah 15 menit" di sheet Sleep timer.
- Belum: saklar untuk mematikan goyang; ambang 2,4 g perlu dicoba di HP asli (bisa terpicu saat berjalan).

## Penanda waktu podcast
- `domain/player/PodcastBookmarks.kt`: KV `mv2:pod-bookmarks:v1:<radioTrackKey>`, maks. 50/episode, titik < 3 dtk digabung.
  `nextBookmark`/`previousBookmark` sudah ada dan teruji tetapi BELUM dipasang ke tombol.
- UI: menu lagu pemutar (episode saja) -> "Tandai menit ini" dan "Penanda (n)" (ketuk = lompat, Hapus). Lompat hanya bila episode itu yang sedang diputar.
- Belum: penanda tidak muncul di bilah seek; tidak ikut cadangan/ekspor.

## Cari lewat potongan lirik ("Dari lirik" di tab Cari)
- `domain/lyrics/LyricSearchIndex.kt`: dicatat oleh `LyricsLoader` setiap lirik tampil/diprefetch (KV `mv2:lyric-index:v1:*`, maks. 800 lagu).
  Skor 3 = frasa utuh satu baris, 2 = semua kata satu baris, 1 = kata tersebar. Kueri minimal 3 huruf.
- Hanya mencari lirik yang PERNAH dibuka di perangkat ini (lagu lama belum terindeks sampai liriknya dibuka). Mengetuk = putar lagu (belum lompat ke baris).
- Pencarian membaca semua kunci satu per satu (<= 800); belum diukur kecepatannya di HP.

## Rekap bagikan
Tidak dikerjakan: kartu gambar rekap (`RecapShareCard`) dan rentang 7 hari/30 hari/1 tahun sudah ada.

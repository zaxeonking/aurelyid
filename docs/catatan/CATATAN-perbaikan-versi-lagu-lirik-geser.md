# Perbaikan versi lagu, lirik geser, sidebar, dan tombol kembali Together

Latar: lagu "Yellow" memakai video klip (272,2 dtk) dari pilihan manual, bukan rekaman album, sehingga lirik berwaktu
bergeser. Aplikasi lain yang memutar rekaman lagu dari ID YouTube Music sendiri tidak mengalaminya.
Seluruh kode di sini ditulis sendiri; tidak ada kode dari proyek berlisensi GPL yang disalin.

## Pemutaran
- `SourceMatcher`: urutan = pin manual > id `ytm-<videoId>` sendiri > rekaman yang diingat > pencarian otomatis.
  Pin manual ke video YouTube (`ytvideo`) yang durasinya menyimpang dari lagu (toleransi ketat) memberi kesempatan
  pada rekaman asli lebih dulu; bila tidak ada, pin tetap dipakai.
- `SourceHit.videoType` (`MUSIC_VIDEO_TYPE_ATV/OMV/UGC`) dibaca dari respons YouTube Music (`YoutubeDto.kt`).
- `rankHits`: bonus ATV dan album sama; bila ada ATV yang lolos, OMV/UGC dibuang.
- `LearnedLinks` / `KvLearnedLinks` (kunci `mv:learnedLinks:v1`): rekaman yang lolos pemeriksaan ketat (selisih <= 1,5 dtk)
  diingat per lagu; divalidasi ulang tiap putar, dibuang bila durasi tak cocok.
- `WantedTrack.album` ditambahkan.

## Lirik
- `timingFor`: mode `Scaled` hanya bila selisih durasi > `SCALE_MIN_DIFF_S` (8 dtk). Selisih 2-8 dtk = `Exact`.

## UI
- Cari manual: label Song/Video/Upload dan rekaman lagu diurutkan paling atas (`ToolSheets.kt`, string `manual_version_*`).
- Beranda: ketuk avatar langsung membuka laci samping; popup lama dihapus. "Listen together" jadi butir laci
  (urutan ke-3). `HomeHeader.kt`.
- Together: tombol kembali / back sistem di halaman Buat/Gabung kembali ke pilihan awal, bukan ke Beranda.
  `TogetherScreen.kt` (`StartPage`).

## Belum diverifikasi
Belum dikompilasi dan belum diuji di perangkat (tanpa jaringan saat patch dibuat). Jalankan
`./gradlew :shared:allTests :androidApp:assembleDebug`.

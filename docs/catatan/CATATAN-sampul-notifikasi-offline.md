# Sampul notifikasi / layar kunci untuk lagu offline

**Gejala:** lagu unduhan dan lagu folder Lokal menampilkan ikon aplikasi (sampul bawaan) di notifikasi media dan layar kunci.

**Penyebab:**
- `PlaybackService.loadCover` hanya memakai `NowPlaying.coverUrl`.
- Lagu folder Lokal (`lc-<id>`) selalu `coverUrl = null` (`LocalTrack.toTrack`), jadi tidak ada yang dimuat.
- Lagu unduhan masih membawa URL sampul internet; saat offline unduhan itu gagal.
- `CoverLoader` hanya bisa membuka http(s); jalur berkas / `file://` / `content://` selalu gagal diam-diam (`MalformedURLException` -> null).

**Perbaikan:**
- `CoverLoader(context)` kini menerima `file://`, `content://`, dan jalur mutlak selain http(s). Batas 4 MB dan pengecilan ke >= 512 px tetap.
- `PlaybackService.loadCover` mencari sampul lokal dulu (`localCoverSource`):
  - kunci `lc-<id>` -> `localMusicLibrary.coverOf(id)`
  - kunci lain -> cari di `downloadRepository`, lalu `downloadCoverUri` (`file://` sampul unduhan)
  - tidak ada -> jatuh ke URL jaringan seperti sebelumnya, lalu sampul bawaan.
- Bitmap yang sama dipakai notifikasi dan `MediaSession` (layar kunci), jadi keduanya ikut benar.

**Belum diuji di perangkat** (tidak ada Android SDK di lingkungan penyusun). Uji: putar lagu unduhan dengan mode pesawat, dan satu lagu dari folder Lokal.

# Penanda "Video" di baris unduhan podcast

Video episode yang ikut diunduh disimpan terpisah di `getExternalFilesDir/offline-video/` (bukan baris sendiri di layar Unduhan);
dipakai pil **Audio | Video** di pemutar penuh. Sebelumnya tidak ada tanda di daftar Unduhan, jadi terasa "hilang".
Baris unduhan kini menambah ` · Video` di keterangan bila videonya ada (`DownloadedSection.kt`, string `dl_row_video_tag`).

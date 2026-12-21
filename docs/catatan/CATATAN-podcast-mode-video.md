# Podcast: tombol Audio | Video di pemutar penuh (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests` dan `:androidApp:assembleDebug`.

## Perilaku
- Di pemutar penuh, **episode podcast** (id lagu `ytpod:<videoId>`) punya pil **Audio | Video** di dasar sampul (rujukan: lingkaran merah di tangkapan layar).
- Bawaan selalu **Audio**. Video baru diambil setelah pil Video diketuk (hemat data seluler); selama memuat, pil Video menampilkan putaran muat.
- Video = **sampul diganti video tanpa suara**, mengisi kotak sampul (dipangkas tengah). Suara tetap dari mesin audio utama, jadi notifikasi,
  layar kunci, fokus audio, dan pemutar melayang tidak berubah.
- Tersinkron: video mengikuti status putar (putar/jeda) dan posisi mesin audio; selisih > 700 ms = seek koreksi (cek tiap 500 ms).
  Video jeda saat aplikasi ke latar.
- Gagal ambil stream / galat pemutaran = kembali ke Audio + pesan singkat "Video tidak tersedia untuk episode ini".
- Lagu biasa BELUM punya pil: tanpa id video yang pasti, pencocokan judul bisa salah video (sama alasannya dengan pin manual episode).
- Pil tidak tampil di sampul kecil (baris info lirik penuh), lebar kotak < 200 dp.

## Berkas
Baru: `ui/image/VideoCoverView.kt` (`VideoCoverLayer`: ExoPlayer terpisah, bisu, tanpa trek audio, TextureView), `ui/player/PodcastVideoCover.kt` (pil + status).
Diubah: `YoutubeDto.kt` (`YoutubeVideoStreamDto`, `parseYoutubePlayerVideoStreams`, `VIDEO_COVER_MAX_HEIGHT` = 720),
`YoutubeApi.kt` (`playerResponse` dipisah; `playerVideoStreams`), `YoutubeSourcePlugin.kt` (`YoutubeStreamSession.videoStream`),
`AppRoot.kt` (slot sampul pemutar penuh), string EN + ID, `YoutubeDtoTest` (3 uji baru).

## Perlu dicek di perangkat
1. Stream video YouTube: sebagian klien (mis. ANDROID_VR) tidak selalu memberi `url` langsung untuk video; bila `videoStream` sering null, cek klien di `YOUTUBE_PLAYER_CLIENTS`.
2. Video-saja (adaptive) diputar lewat ekstraktor progresif ExoPlayer; bila seek/penyangga tersendat, pertimbangkan stream gabungan (itag 18) lebih dulu.
3. Drift: bila video terasa tertinggal setelah seek, turunkan `DRIFT_SEEK_MS` atau `SYNC_POLL_MS`.
4. Layer video ikut terbang bersama sampul (animasi buka pemutar); pastikan tidak ada kedip pada transisi.
5. Perluasan ke lagu biasa: butuh pemetaan lagu -> video resmi (mis. dari pin manual atau hasil `SourceMatcher`).

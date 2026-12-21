# Mini -> penuh lebih halus + video podcast tidak dobel (20 Des 2026)

Belum dikompilasi dan belum dicoba di HP. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.
Berdasarkan rekaman layar `Screen_Recording_20261220_125837.mp4` (podcast Raditya Dika, buka/tutup pemutar penuh + mode Video).

## Yang terlihat di rekaman
1. Buka mini -> penuh: sampul tertahan kecil di pojok kiri-bawah kotak hampir sepanjang animasi, lalu melonjak membesar di ujung.
2. Buka pemutar penuh saat mode Video sudah aktif: sampul persegi dan video 16:9 sama-sama setengah tembus, bertumpuk (tampak dobel
   dengan tombol -10/+10 di atas sampul).
3. Mode Video: sampul hilang lalu ada layar biru kosong sekitar 4 dtk sebelum gambar. BELUM diubah: bisa jadi ini isi video itu sendiri
   (intro biru episode ini), bukan bug. Perlu dicek dengan episode lain; bila kosongnya tetap ada, curigai `frameShown` yang menyala
   sebelum TextureView benar-benar menggambar (lihat `VideoMode.kt`).

## Perubahan
- `FullPlayerGesture.kt`: `coverFlightProgress` p^2 -> p^1,5 (`COVER_FLIGHT_POWER`). Sampul tetap tertinggal dari kotak morph (c <= p),
  jadi tetap muat di dalam garis tepi (perbaikan lama "sampul menyembul") tapi mulai membesar lebih awal. Bila masih terasa lambat
  turunkan ke 1,3; bila menyembul keluar garis, naikkan lagi.
- `FullPlayer.kt` (`CoverWithGlow`): alfa sampul jalur buka-dengan-video = `flagshipAlpha(stageReveal(p) * videoReveal)`: sampul opak
  di bawah video yang memudar masuk, tidak lagi ikut setengah tembus.

## Susulan: layar biru, video tidak tampil di panggung (dikonfirmasi pengguna sebagai bug)
Gejala di rekaman: ketuk Video -> sampul hilang -> layar biru kosong ~4 dtk; video baru tampil normal sesudah masuk/keluar layar penuh.

Penyebab (dibaca dari kode, belum diuji di HP):
1. Bingkai pertama sering tergambar di sampul kecil mini player (`MovingCoverLayer`), bukan di panggung besar, karena lapisan
   panggung beralpha PERSIS 0 selama `videoReveal` = 0 (menunggu bingkai pertama) sehingga TextureView-nya tak pernah digambar
   dan tak pernah mendapat surface. Bingkai pertama dari mini memicu `frameShown`, baru sesudah itu panggung mulai digambar.
2. Panggung lalu mengambil alih surface saat video sudah berputar. `showOn` hanya meminta gambar ulang bila video DIJEDA, jadi
   dekoder yang dikonfigurasi ulang untuk surface baru tidak menggambar apa pun sampai kunci bingkai berikutnya (beberapa detik).

Perubahan:
- `ui/image/VideoCoverView.kt` (`showOn`): setiap pindah surface sesudah ada bingkai -> `seekTo(currentPosition)` (juga saat
  diputar), ditandai sebagai seek kita (`seekStartedAt`) supaya tidak dihitung menyangga jaringan.
- `ui/player/FullPlayer.kt` (`CoverWithGlow`, lapisan video): alpha minimal 0,02 selama `videoReveal` < 1.

Bila masih biru: lihat apakah `onSurfaceTextureAvailable` terpanggil untuk TextureView panggung (log di `VideoTexture`), dan
apakah seek di `showOn` menimbulkan STATE_BUFFERING lama (cache prefetch belum terisi).

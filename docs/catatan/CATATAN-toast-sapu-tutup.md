# Toast / notifikasi bisa ditutup dengan gestur sapu

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug`.

Diubah: `designsystem/MvTopNotice.kt` (`MvTopNotice` + `SwipeToDismissBox` privat). Satu tempat, jadi SEMUA toast/NoticeBar
(Beranda, Cari, Pustaka, Playlist saya, Podcast, Riwayat, Unduhan) ikut bisa disapu.

- Sapu ke ATAS, kiri, atau kanan = tutup. Pil mengikuti jari; lepas melewati 40 dp (samping 60 dp) atau dilempar cepat
  (> 700 dp/dtk) = meluncur keluar 180 ms lalu `onDismiss` dipanggil; kurang jauh = memantul balik (pegas). Ke bawah ditahan (karet, maks. 12 dp).
- API baru: `MvTopNotice(value, onDismiss = null) { ... }`. Semua pemanggil sudah mengisi `onDismiss` (mengosongkan state/`model.dismissNotice`).
  Tanpa `onDismiss`, pil tetap disembunyikan sampai `value` berganti.
- Aksesibilitas: aksi semantik `dismiss` (TalkBack bisa menutup).
- Pengatur waktu otomatis 5 dtk di `NoticeBar` tidak diubah. Menyapu "Urungkan"-nya hilang berarti Urungkan tidak bisa lagi dipakai (sama seperti kalau habis waktu).

## Halaman Podcasts: tombol Kembali (23 Nov 2026)
`ui/library/PodcastsScreen.kt` kini punya tombol Kembali ke Pustaka (`MvBackGlass`, `stickyHeader` seperti Riwayat, menempel saat digulir).
Parameter baru `up` diteruskan dari `AppRoot` (`nav::up`; induk rute Podcasts = Library). Belum dikompilasi.

## Animasi gulir daftar diringankan (23 Nov 2026)
Penyebab berat: `Modifier.mvIn` (designsystem/MvModifiers.kt) dipasang di hampir semua baris daftar; tiap baris yang tergulir masuk
membuat `Animatable` + coroutine sendiri (fade + naik 14 dp, tertunda sampai 12 baris) = kerja ekstra di setiap frame gulir.
Kini hanya 8 item pertama (layar pertama saat halaman dibuka) yang beranimasi (260 ms, naik 10 dp, jeda 30 ms/baris).
Item dengan indeks lebih besar (yang muncul karena digulir) langsung tampil: tanpa Animatable, coroutine, maupun graphicsLayer.
`animateItem` (mvItem/mvPlace: hanya bergerak bila urutan/isi daftar berubah, bukan saat gulir) tidak diubah.
Mau animasi masuk dimatikan total? Ubah `MV_IN_MAX_INDEX` jadi -1. Belum dikompilasi/dites di perangkat.

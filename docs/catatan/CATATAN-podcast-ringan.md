# Halaman podcast (Library > Podcast > pilih acara) tidak berat (26 Nov 2026)
Belum dikompilasi/diuji di HP.

Penyebab utama: `PodcastHero` memburamkan sampul dengan `Modifier.blur(36.dp)` (RenderEffect) pada gambar penuh yang diperbesar 1,5x, di dalam
lapisan Offscreen (`mvFadeEdges`), plus pudar-silang Coil 500 ms: blur dihitung ulang tiap frame saat halaman dibuka dan saat header digulir.
Penyebab kedua: `likedIds` (semua lagu di playlist Suka) dan `makeSongMatcher(semua episode)` dihitung ulang tiap isi LazyColumn dijalankan ulang
(tiap status pemutaran berubah) = O(jumlah episode + lagu suka) berulang-ulang.

Perbaikan:
- ui/search/PodcastHero.kt: latar kabut = gambar dimuat 32x32 px (Coil `size(32,32)`) lalu direntangkan (bilinear) tanpa blur & tanpa pudar-silang. Tampilan tetap kabut warna.
- ui/library/MyPlaylistScreen.kt: `likedIdsAll` dan `songMatcher` di-`remember` di luar LazyColumn.
Catatan: `ArtistHero` (halaman artis) memakai pola blur yang sama; belum diubah.

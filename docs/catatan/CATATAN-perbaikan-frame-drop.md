# Perbaikan frame drop di banyak halaman (26 Nov 2026)

Status: DITULIS dari membaca kode, BELUM dikompilasi / dijalankan / diprofil (sandbox tanpa Gradle & perangkat).
Uji dengan build `preview`/release (bukan debug): `./gradlew :androidApp:assembleRelease`, lalu bandingkan dengan `macrobenchmark` (JankBenchmark).

## Penyebab yang ditemukan dan diperbaiki
1. **Fade tepi atas halaman (`shell/MvAppShell.kt` `mvTopEdgeFade`) = semua halaman yang digulir.**
   Memakai lapisan `Offscreen` + `DstIn` untuk SELURUH area halaman: tiap frame gulir GPU membuat buffer layar penuh lalu
   menggabungkannya lagi. Kini gradasi biasa berwarna `colors.bg` di atas isi (latar halaman memang `colors.bg` polos, jadi
   tampilannya sama). Brush penuh dibuat sekali (`drawWithCache`).
2. **Hero Bumi + aurora (`ui/settings/AccountEarth.kt`) = halaman Akun dan layar masuk.**
   Dua animasi tak berujung dibaca di KOMPOSISI (rekomposisi tiap frame) dan seluruh adegan digambar ulang tiap frame:
   ~936 lampu kota (+ halo), ~130 `Brush.verticalGradient` baru untuk sinar aurora, 54 `drawPath`, `Path()` + `clipPath` baru.
   Kini: 4 lapisan terpisah (`graphicsLayer`): langit+aurora, badan Bumi (statis), permukaan berputar, pendar+tepi (statis).
   Sinar aurora memakai 4 brush ruang-satuan yang dipakai ulang lewat skala kanvas (tanpa shader baru per sinar),
   blob/lampu kota di luar layar dilewati, jam bersama diperbarui maks. ~33x/detik dan hanya dibaca di fase gambar.
3. **Gelembung mini player (`ui/player/MiniPlayer.kt` `MvMiniBubble`) = semua halaman saat musik main dan halaman digulir.**
   `discAngle` dibaca di komposisi, jadi seluruh gelembung disusun ulang tiap frame selama memutar; dua animasi tak berujung
   juga selalu hidup walau berhenti. Kini animasi hanya ada saat memutar/memuat, dibaca di `graphicsLayer`/`Canvas`,
   dan putaran melanjutkan dari sudut berhenti terakhir. `angleSink` (untuk disc terbang ke kartu) ditulis dari fase gambar.
4. **`MvSpinner` dan `MvPlayingBars`** (dipakai di banyak daftar/kartu): nilai animasi dipindah dari komposisi ke fase gambar.
5. **Blur di hero Artis dan hasil pencarian (`ArtistHero`, `TrackResultsSection`)**: `Modifier.blur(...)` diganti
   `SoftBackdrop` (gambar 32 px direntangkan), pola yang sudah dipakai `PodcastHero`. `SoftBackdrop` dipindah ke `ui/image/CoverImage.kt`.

## Perubahan tampilan yang perlu dicek mata
- Hero Artis/hasil pencarian: kabut latar kini dari gambar mini (tanpa gradien cadangan bila tidak ada foto).
- Hero Bumi: gerak aurora/bintang/lampu kota ~33x/detik (bukan tiap frame layar); bentuknya sama.
- Sinar aurora: warna dasar dikelompokkan jadi 4 tingkat (dulu kontinu); nyaris tak terlihat.

## Belum diubah (kandidat berikutnya bila masih patah-patah)
- `ui/library/MyPlaylistScreen.kt` (blur 36 dp pada mosaik hero) dan `ui/player/VideoMode.kt` (blur 36 dp latar video).
- `.shadow(8.dp/24.dp)` pada kartu Beranda/Cari (`HomeCards`, `HomeComponents`, `BrowseTile`, `HomeSections`).
- `CoverImage`: pudar-silang 500 ms + gradien + motif di bawah tiap sampul (overdraw di daftar panjang).
- Banner pembaruan/login-sync: cahaya tepi beranimasi terus di atas kartu kaca ber-blur selama banner tampil.
Sebutkan layar + tipe HP bila masih jank; ukur dengan `macrobenchmark/` supaya target berikutnya berdasarkan data.

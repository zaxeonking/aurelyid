# Beranda gaya Mochy

Tata letak mengikuti Beranda Mochy; rupa (warna, huruf, sudut daun, header) tetap MusicVerse. Kode ditulis sendiri.

## Yang berubah
- Banner dibuang (`HomeBanner.kt` dihapus, `playPlaylist` dicabut dari `HomeActions`).
- Speed dial jadi petak ringkas 2 kolom x 3 baris di puncak (`HomeGrids.kt`).
- "Terakhir diputar", rekomendasi pertama, dan "Terlupakan" jadi petak lagu 3 baris yang digeser.
- Cahaya sampul di puncak (`HomeTopGlow.kt`), hilang saat digulir.
- Judul bagian: keterangan kecil di atas judul; judul "Terakhir diputar" bisa diketuk ke Riwayat.
- Urutan blok baru di `HomeBlocks.kt` (tes ikut diperbarui). Jarak antar blok 40 -> 32 dp.

## Belum diverifikasi
- Belum pernah di-build atau dijalankan (tidak ada Android SDK). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## Pengambilan data
- Data banner sudah dicabut juga: `BannerSlides.kt`, `composeBanner`, `BannerItem`, `BannerState`, pengambilan artis/deskripsi playlist untuk banner, dan tesnya. Playlist chart tetap dipakai deretan kurasi.

# Cari Podcast: ketikan tidak hilang, "Terakhir dibuka", dan halaman podcast tersimpan ala artis (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

- **Ketikan hilang**: kolom cari (`SearchScreen`) memakai `rememberSaveable` yang ikut hilang saat layar Cari meninggalkan komposisi (mis. ke Pustaka lalu
  kembali). Isi awalnya hanya dipulihkan untuk mode Artis. Sekarang dipulihkan menurut mode: Artis = `artistState.submitted`, Podcast =
  `podcastState.submitted`, Lagu = `searchState.input`. Hasil pencarian memang sudah tersimpan di pelari (tingkat aplikasi), jadi kolom dan hasil sejalan lagi.
- **Terakhir dibuka (podcast)**: `PodcastRecentStore` (kunci `mv:podcastRecent:v1`, maks. 8, `[{id,title,author,cover}]`), `PodcastSearchState.recent`,
  `PodcastSearchRunner.loadRecent/clearRecent`; `open(show)` memasukkan acara ke depan daftar dan menyimpannya. Keadaan awal pil Podcast menampilkan baris
  gelembung acara + "Hapus semua", persis seperti mode Artis (`PodcastBubble`); kosong = petunjuk lama. `clear()` tidak menghapus daftar ini.
  `SearchModel.start()` memuatnya; `MusicVerseApp` memasang store.
- **Halaman podcast tersimpan**: `MyPlaylistScreen` memakai `PodcastHero` (hero yang sama dengan halaman acara di Cari: sampul diburamkan, sampul besar bercincin
  aksen, judul, pil jumlah episode) untuk playlist yang ditandai podcast. Tombol putar/acak/⋯ dan daftar episode tetap. Mode ganti nama memakai hero lama.
- Tes: `PodcastSearchTest.openedShowsGoToRecentAndSurviveClear`, `recentListIsCappedAndParsedLeniently`.
- Perlu dicek di perangkat: jarak hero terhadap tombol kembali/cari yang melayang (padding atas 36 dp).

# Jelajah: pil "Podcast" di sebelah "Artis" (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests` dan `:androidApp:assembleDebug`.

## Logika Metrolist (dijadikan acuan)
Metrolist TIDAK pakai API khusus: podcast dicari lewat pencarian YouTube Music biasa dengan **filter** `SearchFilter.PODCAST`
(param `EgWKAQJQAWoKEAkQChAFEAMQBA%3D%3D`, di `Models.kt`), hasilnya dibaca dari renderer (`YouTubeSearchOperations.searchFilteredOnCaller`,
dengan penelusuran bersarang khusus Podcast). Acara = browseId `MPSP...`; episode = `browse` ke browseId itu (`YouTubePodcastParser`).

## Yang ditambah di MusicVerse
- Pil **Podcast** di kolom cari Jelajah, tepat setelah "Artis" (`SearchMode.Podcast`).
- Alur: ketik nama -> daftar acara -> ketuk acara -> daftar episode -> ketuk episode = putar (tombol "Putar semua"/"Acak" ikut).
- `YoutubeApi.searchPodcasts()` (filter Podcasts, WEB_REMIX) + `YoutubeApi.podcastEpisodes()` (`browse` MPSP, tanpa login).
- Parser `parseYoutubePodcastShows/Episodes` di `YoutubeDto.kt` (defensif: renderer dicari di mana pun; hanya `MPSP...` dianggap acara;
  durasi "m:ss" atau "1 hr 5 min").
- `PodcastSearchRunner` (`search/PodcastSearch.kt`): pola sama dengan `ArtistSearchRunner` (generasi pembatalan, cache 30 mnt).
- **Pemutaran episode:** pemutar MusicVerse mencocokkan lagu lewat judul+artis, jadi episode bisa salah video. Karena itu episode yang
  diketuk (+8 berikutnya) dipasang dulu sebagai *pilihan manual* (`ManualPinStore`, plugin `ytmusic`, id = videoId) lalu diputar.
  Id lagu episode: `ytpod:<videoId>`.
- Pencarian podcast tidak dicatat ke riwayat lagu (sama seperti artis); chip riwayat hanya tampil di mode Lagu.

## Berkas
Baru: `shared/search/PodcastSearch.kt`, `ui/search/PodcastPanelSection.kt`, `commonTest/search/PodcastSearchTest.kt`.
Diubah: `YoutubeDto.kt`, `YoutubeApi.kt`, `ArtistSearchState.kt` (SearchMode), `SearchForm.kt`, `SearchBody.kt`, `SearchModel.kt`, `SearchInput.kt`,
`SearchScreen.kt`, `ArtistPanelSection.kt` (`ErrorCard` jadi internal), `MusicVerseApp.kt`, string EN + ID.

## Perlu dicek di perangkat
1. Bentuk JSON YouTube berubah-ubah: kalau daftar acara/episode kosong, cek `parseYoutubePodcastShows/Episodes`.
2. Episode panjang / tanpa durasi: durasi null = tampil tanpa durasi.
3. Pin manual tersimpan di `mv:manualPins:v1` (maks. 500, yang lama dibuang) — pemutaran episode lama bisa kembali ke tebakan judul.

---

# Tambahan: pencarian EPISODE + pengurutan acara (22 Nov 2026)

Status: DITULIS, **belum dikompilasi/dijalankan** (sandbox tanpa Gradle/kotlinc; hanya dibaca ulang). Tes baru di
`PodcastSearchTest.kt` juga belum pernah dijalankan. Uji: `./gradlew :shared:allTests` dan `:androidApp:assembleDebug`.

## 1) Bagian "Episode" di bawah daftar acara
- `YoutubeApi.searchPodcastEpisodes(query)`: pencarian YouTube Music dengan filter Episodes, param
  `EgWKAQJIAWoKEAkQChAFEAMQBA%3D%3D` (= `SearchFilter.EPISODE` di Metrolist `Models.kt`; Metrolist juga menyaring hasilnya
  ke baris episode saja).
- `parseYoutubePodcastEpisodeHits` (`YoutubeDto.kt`, `YoutubePodcastEpisodeHitDto`), pola defensif sama dengan
  `parseYoutubePodcastEpisodes`: baris dicari di mana pun (`musicMultiRowListItemRenderer` / `musicResponsiveListItemRenderer`);
  `videoId` dari `watchEndpoint` (cadangan: `videoId` pertama di baris); baris acara (`MPSP...`), tanpa video, atau tanpa
  judul dilewati; maks. 20 di parser.
  - Nama acara dari subtitle: tautan ber-`browseId` `MPSP...` didahulukan; bila tidak ada, potongan teks pertama yang
    bukan "Episode/Podcast/Show", tanggal ("3 days ago", "Nov 5, 2026"), atau durasi. Tidak terbaca = kosong.
  - Durasi memakai `episodeDuration` yang sama dengan episode acara ("45:10" atau "1 hr 5 min"); sampul dari `thumbnail`.
- `PodcastSearchSource.searchEpisodes(query)` (antarmuka baru; `FakeSource` di tes sudah ditambah). Hasil dipetakan ke
  `Track` berid `ytpod:<videoId>` (`YoutubePodcastEpisodeHitDto.toTrack()`, internal), artis/album = nama acara.
- `PodcastSearchState.episodeHits`; `PodcastSearchRunner.search` meminta acara dan episode sebagai DUA permintaan
  terpisah. Episode: maks. `PODCAST_EPISODE_HIT_LIMIT` = 10; gagal/kosong/melempar pengecualian hanya dicatat (daftar acara
  tetap tampil, fase tidak jadi `Error`); hanya hasil sukses yang di-cache (kosong pun), kegagalan tidak di-cache.
  `open(show)`/`back()` tidak menghapus `episodeHits`; pencarian baru mengosongkannya.
- UI (`PodcastPanelSection.kt`): fase `List` menampilkan acara, lalu header "Episode" + baris episode (`trackItems`, ketuk =
  putar). Bila acara kosong tetapi episode ada, kartu "Podcast tidak ditemukan" tidak ditampilkan. Pemutaran lewat jalur
  yang sama dengan episode acara (`onPlayEpisodes` -> `SearchModel.playEpisodes` -> `pinEpisodes` -> putar); lingkungan
  barisnya dipakai bersama lewat `podcastEnv()`.
- String baru: `search_podcast_episodes_section` (EN "Episodes", ID "Episode").

## 2) Pengurutan acara: judul -> pembuat -> sisanya
- `rankPodcastShows(query, shows)` (murni, di `PodcastSearch.kt`): kelompok 1 = judul mengandung kata kunci, kelompok 2 =
  `author` mengandung kata kunci, kelompok 3 = sisanya. Pencocokan `normalizeSearchText` + "mengandung"; urutan YouTube
  dipertahankan di dalam kelompok; satu acara hanya masuk satu kelompok; kata kunci kosong = tidak diubah.
- Dipanggil di `PodcastSearchRunner.search` SEBELUM disimpan ke cache, jadi hasil cache juga sudah berurutan.
- Pil Lagu dan Artis tidak disentuh.

## Tes baru (`PodcastSearchTest.kt`)
Parser episode-hasil-cari (tautan acara, durasi, sampul, baris acara/tanpa video/kembar dilewati; nama acara cadangan +
durasi "1 hr 5 min"), pemetaan `toTrack`, `rankPodcastShows` (judul vs author vs sisa, aksen, urutan stabil, tanpa
duplikat, kata kunci kosong), dan runner (acara berurutan + cache, episode dibatasi 10 + bisa di-pin, dikosongkan saat cari
baru, gagal/melempar tidak menggagalkan acara, kegagalan tidak di-cache, acara kosong + episode ada tetap fase `List`).

## Perlu dicek di perangkat
1. Bentuk JSON hasil filter Episodes belum pernah dilihat langsung (parser ditulis dari pola Metrolist + episode acara).
   Bila bagian "Episode" tak pernah muncul, cek `parseYoutubePodcastEpisodeHits` (renderer, `watchEndpoint`) lebih dulu.
2. Label subtitle diasumsikan bahasa Inggris (`hl=en` di konteks WEB_REMIX); bila nama acara salah/kosong, cek
   `episodeShowName`.
3. Acara kosong tetapi episode masih dimuat: kartu "tidak ditemukan" bisa sekilas muncul sebelum episode tiba (dua
   permintaan terpisah). Bila mengganggu, tambah penanda "episode sedang dimuat" di `PodcastSearchState`.

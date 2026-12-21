# Spotify: tab Album, Artis, Podcast di Pustaka > Spotify

Status: **DITULIS, belum dikompilasi/dijalankan** (sandbox tanpa Gradle/Kotlin). Uji di perangkat:
`./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

## Perilaku
- Halaman Pustaka > Spotify kini punya tab **Album / Artis / Podcast** di samping Playlist (UI-nya sama dengan YouTube Music;
  tab muncul karena `supportsAlbums/Artists/Podcasts = true` pada penyedia Spotify). Tidak ada perubahan layar/string.
- Album: dibuka = daftar lagunya; "Tambah ke Pustaka" membuat playlist lokal bernama album itu.
- Artis (yang kamu ikuti): dibuka = **lagu teratas** artis (bukan koleksi milikmu). Tidak ikut "Tambah otomatis saat dibuka".
- Podcast (yang disimpan): dibuka = daftar episode, tiap episode jadi satu "lagu" (judul episode, artis/album = nama acara).
  Episode belum tentu bisa diputar seperti lagu (pemutar mencari berdasarkan judul + artis).

## Cara kerja
- ID dibedakan lewat awalan di `RemotePlaylistRef.id`: `album:<id>`, `artist:<id>`, `show:<id>` (`SpotifyLibraryKinds.kt`).
  Playlist biasa tetap tanpa awalan; `liked` tetap `liked`. Jangan ubah awalan (dipakai sebagai kunci "sudah dibuka").
- `SpotifyRestLibraryProvider` (REST resmi): `/me/albums`, `/me/following?type=artist` (kursor), `/me/shows`;
  isi lewat `/albums/{id}`, `/artists/{id}/top-tracks?market=` (negara dari `/me`, cadangan "US"), `/shows/{id}?market=`.
  Scope `user-library-read` dan `user-follow-read` ditambahkan ke `SpotifyPkce.SCOPES`: pengguna jalur PKCE (Client ID sendiri) harus **masuk ulang** agar token baru memuatnya.
- `SpotifyPartnerLibraryProvider` (jalur web player): daftar memakai `libraryV3` TANPA filter lalu dipilah dari URI
  (`spotify:album:` / `artist:` / `show:`), disimpan 60 dtk supaya tiga tab tidak mengunduh ulang. Isi memakai operasi
  baru `getAlbum`, `queryArtistOverview`, `queryPodcastEpisodes`. Bila gagal, otomatis jatuh ke REST (aturan `viaPartnerOrRest`).
- `RemoteLibraryImporter`: album/artis/podcast TIDAK diberi `sourceId` (itu ID playlist Spotify, dipakai "Segarkan dari
  Spotify"); dikenali sebagai sudah-ada lewat nama, seperti YouTube Music. Jumlah lagu tidak dihitung otomatis untuk artis/podcast.

## Yang harus diperiksa [?]
- **Hash operasi baru tidak ada** (`getAlbum`, `queryArtistOverview`, `queryPodcastEpisodes` tanpa hash bawaan): dibaca dari
  bundel web player seperti `searchDesktop`. Nama variabel dan bentuk respons (`albumUnion.tracksV2`,
  `artistUnion.discography.topTracks`, `podcastUnionV2.episodesV2`, `visuals.avatarImage`) ditulis dari ingatan bentuk
  web player, BELUM diuji dengan respons asli; bila bergeser, jalur REST jadi cadangan.
- Catatan lama: REST sering menjawab 429 untuk token web player; kalau itu terjadi di akunmu, tab ini bergantung pada jalur partner.
- Sesi lama: token yang dibuat sebelum ada scope `user-follow-read` mungkin menolak `/me/following` (401/403). Login ulang.
- Spotify Feb 2026 mengubah beberapa endpoint; cocokkan `/artists/{id}/top-tracks` dengan changelog.

## Berkas
- Baru: `shared/.../sync/remote/SpotifyLibraryKinds.kt`, `shared/src/commonTest/.../sync/SpotifyLibraryKindsTest.kt` (6 tes).
- Diubah: `sync/remote/SpotifyPkce.kt` (scope), `sync/remote/SpotifyRestLibraryProvider.kt`, `sync/remote/SpotifyPartnerLibraryProvider.kt`, `sync/RemoteLibraryImporter.kt`.

## Sinkron artis ke "Ikuti artis" MusicVerse (Spotify + YouTube Music) + Cadangan
Tab **Artis** (Spotify dan YouTube Music) punya tombol **Ikuti semua di MusicVerse**: artis yang kamu ikuti di akun digabung ke
daftar "Ikuti artis" (`mv:artistFollowed:v1`). Aturan anti-tabrakan (`FollowedArtists.kt`, ada tesnya di `FollowedArtistsSyncTest`):
- **Hanya menambah.** Tidak ada yang dihapus di MusicVerse maupun di layanan.
- **Satu artis = satu entri** walau id-nya beda sumber (Deezer dari Cari, `spotify:<id>`, `ytmusic:<UC..>`): dicocokkan lewat
  nama (`artistNameKey`: huruf/angka saja, huruf kecil). Yang sudah kamu ikuti di aplikasi tidak berubah id/urutannya;
  hanya foto yang kosong dilengkapi.
- **Ikuti dari Cari sesudah sinkron** tidak membuat dobel: entri hasil sinkron diperbarui dan mengambil id Deezer
  (waktu ikut asli tetap). Berhenti mengikuti membuang entri itu walau asalnya sinkron; tombol Ikuti di Cari juga mengenali
  artis hasil sinkron (`isFollowingArtist`).
- **Tidak dihidupkan lagi:** id remote yang pernah diimpor dicatat di `mv:artistFollowSeen:v1`; artis yang kamu buang tidak
  kembali pada sinkron berikutnya.
- **Spotify dan YouTube Music saling dedup** lewat nama yang sama.

### Cadangan / Pulihkan
- Kedua kunci (`mv:artistFollowed:v1`, `mv:artistFollowSeen:v1`) berawalan `mv:` sehingga ikut berkas cadangan.
- Sebelumnya Pulihkan melewati kunci yang sudah ada (daftar ikutan di cadangan hilang bila di perangkat sudah ada ikutan) dan
  impor penuh menimpanya. Kini keduanya **digabung** (`mergeFollowKeyRaw` dipakai `LegacyImportWriter.merge`/`write`):
  yang sudah ada menang, artis cadangan yang belum ada ditambahkan, tanpa dobel (id atau nama sama); daftar "sudah diimpor" di-union.
- Setelah Pulihkan, `followedArtistsModel.reload()` memuat ulang daftar di memori supaya ketukan Ikuti berikutnya tidak menimpa
  hasil pemulihan. Berkas cadangan lama tanpa kunci ini tetap terbaca (kunci tidak ada = dilewati).

### Perlu diketahui
- Pencocokan nama bisa salah untuk dua artis berbeda bernama sama (jarang) atau beda tulisan (mis. "Rosé" vs "Rose" tidak dianggap sama
  karena aksen tidak dinormalkan; "ROSÉ" dan "rosé" dianggap sama).
- Belum dikompilasi/dijalankan. Tes baru: `FollowedArtistsSyncTest` (8 tes).

## Layar "Artis & Album" (Pustaka): tab Artis = artis yang diikuti
- Tab **Artis** kini menampilkan **artis yang diikuti** (termasuk hasil sinkron Spotify/YouTube Music) sebagai bawaan. Pengelompokan
  lagu di perangkat tidak hilang: pindah ke chip **Dari lagu** (di bawah tab Artis; pilihan diingat selama layar hidup).
- Ketuk artis diikuti: bila ada lagunya di perangkat (dicocokkan lewat nama) membuka daftar lagu itu; bila tidak, membuka artisnya di Cari.
- Artis hasil sinkron (id `spotify:…`/`ytmusic:…`) tidak punya id Deezer, jadi dibuka lewat nama (hasil pencarian artis); ini juga
  berlaku untuk gelembung "Artis yang kamu ikuti" di Cari (`isRemoteArtistId`, `SearchModel.openFollowed`).
- **Tab Album** (bawaan "Diikuti"): hanya album yang artisnya diikuti, diambil dari lagu di perangkat yang artisnya (dipecah per koma, dicocokkan lewat nama) ada di daftar ikutan. Chip "Dari lagu" menampilkan semua album seperti dulu. Album dari diskografi artis yang belum ada lagunya di perangkat belum ikut (butuh pemuatan jaringan per artis).
- Belum dikompilasi/dijalankan; tampilan baris artis diikuti belum dilihat di perangkat.

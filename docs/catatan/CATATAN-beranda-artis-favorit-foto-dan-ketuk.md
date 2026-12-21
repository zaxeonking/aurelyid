# Beranda "Artis favorit": foto kosong + ketuk malah ke pencarian

Status: ditulis dan ditinjau secara baca, BELUM dikompilasi / dijalankan (tidak ada Gradle di lingkungan penulisan).

## Gejala
Beberapa artis (mis. Hindia, NDX A.K.A., Vierra) tampil dengan gradien tanpa foto; ketuk membuka halaman Cari (daftar hasil nama), bukan profil artis.

## Penyebab
Foto dan profil bergantung pada `FavArtist.hit`. `hit` null = tidak ada foto, dan ketuk jatuh ke `ArtistOpen.ByName` (= cari nama).
1. `HomeFeedService.resolveArtistByName` memakai hasil Deezer PERTAMA apa adanya lalu menyimpannya di cache 30 hari. Bila hasil pertama
   artis lain, `sameArtist` menolaknya di runner -> null, dan hasil keliru itu tertahan di cache.
2. `resolveFavorites` hanya mencoba sekali; gagal jaringan / dibatasi Deezer sesaat (banyak permintaan paralel saat Beranda dibuka) = null sampai Beranda dibuka lagi.

## Perbaikan
- `resolveArtistByName`: pilih hasil yang namanya sama persis (ternormalisasi), lalu yang saling mengandung; tanpa kecocokan = null (tidak di-cache).
  Kunci cache naik `k1` -> `k2` supaya entri keliru lama terbuang.
- `HomeFeedRunner.resolveFavorites`: putaran ulang (maks. 2, jeda 1,5 dtk lalu 3 dtk) hanya untuk artis yang belum ketemu.
- `HomeScreen`: ketuk artis tanpa `hit` (kartu artis teratas, gelembung, dan tautan artis Speed dial) mencari dulu profil bernama sama (batas 4 dtk)
  dan membuka profilnya langsung; baru jatuh ke daftar hasil bila tidak ketemu. Artis yang sudah punya `hit` tetap langsung ke profil.
- Tes baru di `HomeFeedServiceTest`: pilih yang paling cocok, dan tanpa kecocokan = null.

## Batas
"Easy Pace Podcast" adalah podcast, bukan artis Deezer: tidak akan dapat foto artis, dan ketuk tetap berakhir di daftar hasil nama.

## Podcast di "Artis favorit" (putaran 2)
Status: ditulis, BELUM dikompilasi / dijalankan.
- Artis yang episodenya diputar (id `ytpod:` atau identitas tercatat sebagai episode: `episodeIdentities()`) ditandai `FavArtist.podcast = true`
  (`podcastArtistsOf`, `TopArtists.kt`). Tidak dicari di katalog artis Deezer dan tidak jadi benih rekomendasi artis.
- Foto: sampul episode terbaru di log putar (`FavArtist.cover`) dipakai bila `hit` tak punya foto; kartu besar dan gelembung memakainya.
- Ketuk: `ArtistOpen.Podcast(name)` -> Cari mode Podcast -> `PodcastSearchRunner.openByName` mencari acara, lalu langsung membuka daftar episodenya
  (judul sama, atau pembuat sama, atau judul memuat nama). Tanpa kecocokan = daftar hasil biasa. Menunggu daftar maks. 8 dtk.
- Tes baru: `podcastArtistsComeFromEpisodeIdsOrKnownIdentities`, `favPodcastOpensPodcastShowEvenWithoutArtistHit`.
- Batas: sampul memakai gambar episode (bisa thumbnail video), bukan sampul resmi acara; sampul resmi baru ada setelah acara dibuka.
- Judul bagian: bila ada podcast di daftar, "Your favorite artists & podcasts" / "Artis & podcast favoritmu" (string `home_artists_podcasts_title`); tanpa podcast tetap judul lama.

# Podcast Spotify yang tidak bisa diputar (audio/video) — 2026-11-23
DITULIS, TIDAK dikompilasi/dicoba di perangkat.

Penyebab: episode hasil impor Spotify berid `spotify-ep-<id>` (hanya metadata). Pemutar & mode Video hanya mengenali
episode berid `ytpod:<videoId>` / `ytpod:apple.<id>` (hasil tab Cari > Podcast).

Perbaikan:
- Baru: `shared/.../sync/PodcastEpisodeResolver.kt`. Tiap episode `spotify-ep-` dicari di katalog gabungan yang sama dengan
  tab Cari (`MergedPodcastSearchSource`: YouTube Music + Apple Podcasts), dicocokkan lewat `sameEpisode` (nama acara +
  judul + selisih durasi), lalu diganti jadi episode `ytpod:` yang bisa diputar. Tidak ketemu = tetap seperti semula.
- `RemoteLibraryImporter`: parameter `episodeResolver`; dipakai di `addToLibrary` dan `syncExisting`.
- `MusicVerseApp.remoteLibraryModel`: resolver dipasang.
- `sameEpisode` kini `internal` (dipakai resolver).
- Podcast yang SUDAH terlanjur diimpor (id `spotify-ep-`) tidak diubah; hapus lalu tambahkan ulang dari Spotify.

## "2 dilewati" dari 68 (2026-11-23)
Penyebab: dua episode Spotify bisa jatuh ke SATU video YouTube yang sama (judul mirip) -> tautan/id sama -> dibuang sebagai kembar
saat masuk playlist. Perbaikan di `PodcastEpisodeResolver`: satu hasil hanya boleh dipakai SATU episode (set `claimed`, dikunci Mutex;
episode berikutnya mencari kandidat lain), dan hasil dengan durasi beda > 120 dtk ditolak. Yang tidak dapat padanan tetap masuk
sebagai episode Spotify apa adanya, jadi tidak ada yang dilewati karena kembar buatan.
Catatan: dua episode yang benar-benar kembar (judul sama + durasi selisih <= 3 dtk) tetap dilewati oleh aturan anti-kembar.

## Menu titik tiga pemutar penuh (2026-11-23)
Episode di playlist podcast / hasil impor Spotify kehilangan awalan `ytpod:`, jadi menunya memakai teks lagu ("Simpan ke playlist saya",
"Mulai radio dari lagu ini", dst.). `rememberPlayerTrackMenu` kini menerima `isEpisode`; AppRoot mengisinya dengan penentuan yang sama
dengan mode Video (`episodeTrackId`: identitas episode yang tercatat atau playlist bertanda podcast). Hasil: "Simpan ke podcast saya",
"Mulai radio dari episode ini", dan petunjuk "episode" muncul untuk episode impor juga.

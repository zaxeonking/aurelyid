# Sync YouTube Music / Spotify: tanda "sudah tersimpan di MusicVerse" (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

- **Baris lagu** di dalam playlist/album/podcast akun (Pustaka > Spotify / YouTube Music) kini memakai label yang sama dengan layar lain:
  centang + sampul 70% + "Sudah ada di <playlist>" (`rememberTrackPlaylistLabel`). Indeks lagu (`buildTrackPlaylistIndex`) sekarang juga
  mencakup playlist di KOLEKSI (hasil tempel tautan), bukan hanya Playlist saya (album & podcast tersimpan sudah termasuk Playlist saya).
  Dikenali lewat ID/tautan Spotify, atau judul inti + artis utama (jadi lagu YouTube Music vs Spotify tetap cocok).
- **Daftar playlist/album/podcast akun**: kartu yang sudah tersimpan diberi centang + "Sudah ada di MusicVerse"
  (`RemoteLibraryImporter.savedRefIds`: `sourceId` Spotify sama, ID Koleksi sama, atau NAMA sama dengan playlist yang ada).
  Dihitung ulang tiap daftar termuat dan sesudah menambah/sinkron.
- Nama sama dianggap sudah ada: `isInLibrary` ikut mengenali playlist bernama sama, dan `syncExisting` menggabungkan ke playlist bernama sama
  (selaras dengan `addToLibrary` yang menggabung bila nama sama).
- Tidak ikut: "Lagu Disukai" (statusnya milik tombol hati), tab Artis (diikuti, bukan disimpan), Unduhan.
- Tes: `TrackPlaylistIndexTest.collectionPlaylistsAlsoLabelTracksAfterMyPlaylists`.

## Lanjutan: Lagu Disukai, Unduhan, dan tab Artis ikut (22 Nov 2026)
- Baris lagu di halaman sync kini memakai indeks "tersimpan di mana pun" (`LocalTrackSavedAnywhere`, dibangun di `AppRoot`): Playlist saya,
  Koleksi, **Lagu Disukai**, lalu **Unduhan** (urutan label: playlist dulu). Layar lain tetap memakai indeks lama (Lagu Disukai tidak jadi
  label di sana, karena sudah ada tombol hati). `buildTrackPlaylistIndex(..., likedName, extras)`.
- Tab **Artis**: kartu artis yang sudah diikuti diberi centang + "Sudah diikuti di MusicVerse" (id sumber sama, atau nama sama lewat
  `artistNameKey`, aturan yang sama dengan "Ikuti semua artis"); dihitung ulang sesudah daftar termuat dan sesudah "Ikuti semua".
  `RemoteLibraryModel(followedArtists = ...)`.
- Tes: `TrackPlaylistIndexTest.likedAndExtrasCountOnlyWhenAsked`.

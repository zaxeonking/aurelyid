# Canvas Spotify langsung dari Spotify (cara Auralys) (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests`, lalu di perangkat.

## Hasil bedah Auralys 4.3.6 (fork Metrolist: `com.metrolist.music`)
Auralys TIDAK memakai titik akhir pihak ketiga. Ia bertanya ke API partner web player Spotify:
1. `POST https://api-partner.spotify.com/pathfinder/v2/query`, header sama dengan yang sudah dipakai `SpotifyPartnerLibraryProvider`
   (Bearer token web, `Client-Token`, `App-Platform: WebPlayer`, Origin/Referer open.spotify.com, UA Chrome desktop).
2. Body persisted query: `operationName "canvas"`, `variables {trackUri: "spotify:track:<id>"}`, hash
   `575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f` (`SpotifyCanvasQuery`).
3. Jawaban: `data.trackUnion.canvas{type,url}`. `canvas` null = lagu tanpa Canvas. Hanya URL mp4 biasa (`\.mp4(?:[?#]|$)`) yang dipakai.
4. Hash basi (`PersistedQueryNotFound`) -> hash dibaca ulang dari bundel JS web player (`open.spotifycdn.com/cdn/build/web-player/*.js`,
   pola `'op','query','<sha256>'`). Persis mesin `SpotifyPartnerHashes` yang sudah ada.
5. Pencarian ID lagu Auralys: operasi `searchTracks`, hash `b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751`,
   variabel `searchTerm, offset, limit, numberOfTopResults, includeAudiobooks, includePreReleases, includeAuthors`.
   BELUM dipasang di MusicVerse (pencarian anonim `searchTrackByTitle` yang ada dipertahankan). Bentuk jawabannya belum dibedah.
6. Pencocokan judul/artis Auralys (`SpotifyCanvasMatch`) ketat: buang remix/live/instrumental/cover dst. MusicVerse sudah punya
   `titleMatches` + `artistMatches` + toleransi durasi 3 dtk.

Apple Music (`AnimatedArtworkRepository`) sama dengan `AppleAnimatedCoverSource`: JWT dari `/assets/index*.js`, `amp-api.music.apple.com`,
`editorialVideo`. Beda: Auralys juga mengenal `motionDetailTall`/`motionTallVideo3x4` (3:4), mengubah HLS jadi mp4 progresif
(varian `avc1`, pilih RESOLUTION/BANDWIDTH sesuai perangkat), menyimpan berkas di disk (`animated_artwork/videos`, indeks + trim), dan
menghormati penghemat data. Yang sudah dibawa: varian tinggi 3:4 sebagai cadangan (tanpa login, token Apple dari halaman web publik). Belum: mp4 progresif dan cache disk.

## Perubahan di MusicVerse
- `PartnerOp.CANVAS` + `SpotifyPartnerLibraryProvider.trackCanvasUrl(trackId): AppResult<String?>` (pakai token/hash/client-token yang sama).
- `sync/remote/SpotifyCanvasAnswer.kt`: `parseCanvasAnswer` (hanya https `*.scdn.co`, hanya mp4 biasa).
- `SpotifyCanvasSource` kini punya parameter `direct: DirectCanvasFetcher?`. Urutan: langsung dari Spotify -> bila `Unavailable`
  (belum masuk Spotify / hash basi / jaringan) baru titik akhir pihak ketiga lama. `Missing` dari Spotify = final (tanpa tanya pihak ketiga).
- `MusicVerseApp.animatedCovers` memasang `direct` lewat `spotifyLibrary.trackCanvasUrl`.
- Tes: `DirectCanvasTest` (parser + urutan langsung/cadangan).

## Perlu dicek di perangkat
1. Canvas langsung HANYA jalan bila pengguna masuk Spotify lewat sesi web (token web). Tanpa itu `Unavailable` -> pihak ketiga.
2. Hash `canvas` bawaan dari APK 4.3.6 [?]; bila tak muncul, lihat `lastErrorDetail` (`gql_stale_hash` / `hash_unavailable`).
3. `PartnerOp.CANVAS` ikut dicari `SpotifyPartnerHashes.refresh()`; operasi bernama `canvas` di bundel web player belum diverifikasi.

## Lisensi
Auralys/Metrolist berlisensi GPL-3.0. Yang dibawa hanya cara kerja (endpoint, nama operasi, bentuk data); kode ditulis sendiri.
Jalur ini tidak resmi dan bisa melanggar ketentuan Spotify; bisa berhenti berfungsi kapan saja.

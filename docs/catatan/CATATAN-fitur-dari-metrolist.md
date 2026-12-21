# Fitur terinspirasi Metrolist (23 Nov 2026)

Status: **DITULIS, belum dikompilasi/dites/dijalankan** (sandbox tanpa akses unduh dependensi Gradle). Tes murni
(`commonTest`) sudah ditulis, tetapi belum pernah dijalankan; satu-satunya hal yang diverifikasi di luar Gradle:
algoritma MD5 (cermin Python lawan `hashlib`, termasuk batas padding 55/56 byte).

Semua kode **ditulis sendiri** dari perilaku yang dikenal (aturan scrobble Last.fm, API ListenBrainz/SponsorBlock,
Media3). Tidak ada baris yang disalin dari Metrolist (GPL-3.0), jadi MusicVerse tidak terikat GPL karenanya.

## 1. Scrobbling (Last.fm + ListenBrainz)
- `shared/.../scrobble/`: `ScrobbleTracker` (waktu dengar, murni), `ScrobbleQueue` (antrean tahan-restart di KV,
  backoff 30 dtk..6 jam, maks 500), `ScrobbleClients` (Last.fm bertanda tangan MD5, ListenBrainz token), `Md5`,
  `ScrobbleService` (perekat; denyut 1 dtk dari snapshot pemutar, flush antrean tiap 30 dtk).
- Aturan: lagu >= 30 dtk; terhitung setelah min(50%, 4 menit) benar-benar terdengar; jeda tidak dihitung; ulang-satu
  = putaran baru; satu scrobble per putaran. Artis = artis pertama `artistText`.
- Last.fm butuh **kunci API + shared secret milik pengguna** (gratis di last.fm/api); tidak ada rahasia tertanam.
  Kata sandi hanya dipakai sekali (`auth.getMobileSession`), tidak disimpan. Token/sesi disimpan di KV
  (`mv2:scrobble:config:v1`) **sebagai teks biasa**: sama seperti pengaturan lain di app ini, belum dienkripsi.
- Kegagalan: jaringan/5xx/429 = coba lagi; 401/403 atau galat kredensial Last.fm = entri dibuang + `needsLogin`;
  400/404/422 = dibuang. `needsLogin` belum ditampilkan di UI (hanya StateFlow).
- UI: bagian "Scrobbling" di Pengaturan > Pemutaran (`ScrobbleSection`, `ScrobbleSettingsModel`).

## 2. Lewati bagian hening
- `PlaybackEngine.setSkipSilence` (bawaan no-op) -> `Media3PlaybackEngine` memasang `skipSilenceEnabled` ke semua
  pemain (aktif, berikutnya, keluar, dan pemain baru). `SkipSilenceController` + kunci `mv2:skip-silence:v1`.
- Saklar di Pengaturan > Pemutaran.

## 3. SponsorBlock
- `shared/.../sponsorblock/`: parser segmen, `nextSkipTarget`, `SponsorBlockSkipper` (ambil segmen sekali per video,
  lompat sekali per segmen sehingga mundur manual tidak ditarik lagi). Kategori: music_offtopic, sponsor, selfpromo,
  interaction. Bawaan **MATI** (id video dikirim ke sponsor.ajay.app, tanpa hash-prefix).
- Hanya jalan bila lagu punya `handoff.videoId` (sumber YouTube).

## 4. Tidak suka
- `DislikedTracks` (`mv2:dislikes:v1`, kunci `radioTrackKey`) disaring di `RadioFinder` (parameter `blocked`, bawaan
  kosong, jadi tes lama tak berubah). Menu pemutar: "Jangan rekomendasikan lagu ini" / "Boleh direkomendasikan lagi";
  menandai lagu yang sedang diputar langsung melompat ke berikutnya.
- Beda dengan Metrolist: di sana "dislike" = suara YouTube Music; di sini hanya lokal. Antrean/playlist buatan
  pengguna tidak disentuh. Belum ada layar untuk melihat/membersihkan daftar (`DislikedTracks.clear()` tersedia).

## Yang perlu dicek pertama kali dibangun
1. `./gradlew :shared:testDebugUnitTest` (tes baru: `scrobble/`, `sponsorblock/`, `SkipSilenceTest`).
2. Kompilasi `androidApp` (UI baru memakai `BasicTextField`, `MvButton`, `MvSurfaceRole.Raised`; ikon `SkipNext`,
   `VolumeX`, `ShieldCheck` dipakai ulang).
3. Di perangkat: scrobble muncul di Last.fm/ListenBrainz; skip silence terdengar; seek SponsorBlock tidak berulang.

## 5. Beranda: Quick picks + Favorit yang terlupakan (23 Nov 2026)
Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/kotlinc). Jalankan `./gradlew :shared:allTests` lalu `:androidApp:assembleDebug`.
Algoritma Beranda Metrolist, ditulis ulang dari perilakunya (bukan salinan kode; Metrolist GPL-3.0).
- `home/LocalPicks.kt` (murni): `quickPickSeeds` (5 putaran terakhir + 5 terbanyak 7 hari + 10 terbanyak sepanjang log),
  `voteQuickPicks`/`loadQuickPicks` (tiap benih memilih lagu mirip, lagu yang disebut paling banyak benih naik; maks. 100),
  `forgottenFavorites` (pernah diputar > 30 hari lalu dan `0,2 x putaran lama > putaran 30 hari terakhir`),
  `classicQuickPicks` (campuran + acak, maks. 20; dipakai sebagai cadangan lokal bila jaringan gagal).
- Disamakan dengan Metrolist: bobot = LAMA DENGAR (`home/PlayTimeLog.kt`, kunci `mv2:playtime:v1`, padanan `event.playTime`; dicatat
  `PlaybackHost` lewat `ListenTracker.onStartTimed`, lama = jam dinding dibatasi 1,5x durasi + 15 dtk, jadi jeda panjang tidak menggelembungkan);
  putaran tanpa catatan = 0 (padanan `playTimeKnown = 0`); Forgotten diurut MENAIK menurut lama dengar lama.
- Masih beda: (1) pengguna lama yang belum punya catatan lama dengar sama sekali memakai hitungan putaran sampai catatan terkumpul;
  (2) "lagu mirip" = `SimilarTrackSource` (radio artis Deezer), bukan `related_song_map` dari YouTube Music (butuh endpoint `next`/related
  YouTube Music + tabel relasi tersimpan; belum dibuat).
- Terpasang: `HomeFeedRunner(similar = ...)` -> baris "Quick picks" jadi rekomendasi PERTAMA (daftar ringkas) bila >= 5 lagu; benih
  sendiri dan lagu "Tidak suka" (`HomeInputs.blockedKeys`) tidak ikut. `HomeFeed.forgotten` -> `HomeBlock.Forgotten` setelah "Dengar lagi"
  (>= 4 lagu, maks. 20 kartu). UI: `HomeForgottenBlock`; string `home_forgotten_*` (EN + ID).
- Biaya jaringan: tiap benih = beberapa permintaan Deezer; dibatasi 12 benih, 3 serentak, galat satu benih dilewati. Hasil bersuara
  sekarang di-cache 30 menit (lihat bagian 6).
- Sinyal lama-dengar SUDAH ada (`PlayTimeLog`, bagian 5 di atas). "Lagu mirip" sekarang dari radio YouTube Music (bagian 7).

## 6. Speed dial + cache Quick picks (23 Nov 2026)
Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/kotlinc). Jalankan `./gradlew :shared:allTests` lalu `:androidApp:assembleDebug`.
Perilaku Speed dial Metrolist (sematan di depan, lalu rekomendasi; petak "Kejutan" = pilihan acak dari semua petak; maks. 27 sematan) ditulis ulang, bukan disalin.
- `home/SpeedDial.kt` (murni + penyimpan): `mergeSpeedDial` (sematan dulu, duplikat dibuang menurut `radioTrackKey`, dipotong ke 26 tetapi
  sematan tidak pernah terpotong), `pickSurprise` (acak, menghindari lagu hasil sebelumnya), `SpeedDialPins` (KV `mv2:speed-dial:v1`,
  maks. 27 sematan, `toggle` -> `PinResult.Pinned/Unpinned/Full`). `home/TrackJson.kt` = (de)serialisasi lagu bersama.
- `HomeBlock.SpeedDial` tepat setelah "Pilih suasanamu". Rekomendasinya = Quick picks + Favorit terlupakan. Tampil bila ada sematan atau
  >= 4 lagu. `homeBlocks(..., speedDialPins = null)` = fitur mati (tes lama tak berubah).
- UI: `HomeSpeedDialBlock` (petak "Kejutan" di awal, lencana bintang pada lagu tersemat). Menyematkan/melepas lewat menu tahan-lama lagu
  (entri baru di `SearchTrackMenu`, dipasang untuk semua layar yang memakai menu lagu umum). Kejutan memutar radio (`startRadio`).
- Sematan non-lagu (playlist/Koleksi/artis/album) ada di bagian 8; batasnya satu dengan lagu.
- Cache Quick picks: `home/QuickPicksCache.kt` (KV `mv2:quickpicks:v1`, TTL 30 menit). Berlaku hanya bila sidik jari (benih + daftar
  "tidak suka") sama; selera berubah = hitung ulang. Hanya hasil bersuara yang disimpan (bukan cadangan lokal).
- Ditambahkan setelahnya: ikon `MvIcons.Pin` dan `MvIcons.Dice` (digambar sendiri), dadu berputar sebelum lagu dipilih, tahan-lama
  petak Kejutan = sematkan/lepas Kejutan (`SpeedDialPins.surprisePinned`, KV `mv2:speed-dial-surprise:v1`; disematkan = Speed dial
  selalu tampil dan Kejutan memilih dari petak + "Dengar lagi" + terlupakan), entri menu "Pindahkan ke depan" (`moveToFront`).
- Belum dicek: tata letak petak di layar kecil, bentuk ikon Pin/Dice.

## 7. Lagu mirip dari YouTube Music (23 Nov 2026)
Status: **DITULIS, belum dikompilasi/dites; belum pernah diuji terhadap respons langsung YouTube Music** (hanya JSON sintetis).
- `data/source/YoutubeMusicSimilarTrackSource.kt`: cari `videoId` lagu benih (pencarian berfilter "Songs"; benih `ytm-...` dipakai
  langsung), lalu radio YouTube Music (`next` + `RDAMVM<videoId>`); lagu benih dibuang. Kosong/gagal = jatuh ke Deezer
  (`DeezerSimilarTrackSource`). `videoId` diingat selama proses berjalan. Tambahan di `YoutubeMusicLinkApi`: `findSongId`, `relatedTo`.
- Dipasang HANYA untuk Quick picks Beranda (`HomeModel.similar`); radio pemutar tetap Deezer.
- Beda dari Metrolist: tanpa tabel `related_song_map` tersimpan (hasil hanya di-cache 30 menit lewat `QuickPicksCache`).
- Risiko: nilai `params` filter Songs (`YoutubeMusicLinkApi.SONGS_FILTER`) dan bentuk respons dari ingatan; bila meleset, hasil kosong
  dan Beranda otomatis memakai Deezer. Pencarian + `next` = 2 permintaan per benih (maks. 12 benih, 3 serentak).

## 8. Sematan playlist, Koleksi, artis, album (23 Nov 2026; disamakan dengan Metrolist 23 Nov 2026)
Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/kotlinc). Jalankan `./gradlew :shared:allTests` lalu `:androidApp:assembleDebug`.
- `home/SpeedDialLinks.kt` (murni + penyimpan): `PinnedLink(kind, id, title, subtitle, coverUrl)`, `LinkKind` = Mine / Saved / Artist / Album /
  Playlist; KV `mv2:speed-dial-links:v1`. Identitas artis tak peka huruf besar/kecil. `HomeBlock.SpeedDial.links` tampil setelah petak Kejutan,
  sebelum lagu; blok tampil juga bila hanya ada tautan.
- Cara menyematkan: tombol "Sematkan ke Speed dial" di (1) menu tahan-lama kartu "Playlist saya" di Pustaka (bukan "Lagu Disukai"),
  (2) menu tahan-lama kartu playlist Koleksi di Pustaka, (3) tombol bulat pin di kepala hasil tempel tautan (muncul setelah playlist
  tersimpan ke Koleksi), (4) kepala halaman artis, (5) kepala halaman album/playlist Deezer. `ui/LinkPins.kt`: `LinkPinController` memakai scope aplikasi.
- Dibuka dari Beranda: Playlist saya -> halaman Playlist saya; Koleksi -> dibuka dari data perangkat (tanpa jaringan; bila sudah dihapus dari
  Koleksi, muncul pesan dan sematan tetap ada sampai dilepas); artis -> cari nama; album/playlist -> Cari > detail. Tahan lama kartu = lepas sematan.

### Empat hal yang dulu beda dari Metrolist, sekarang disamakan
1. **Satu batas 27.** `SPEED_DIAL_MAX_PINS = 27` untuk lagu + tautan sekaligus (batas 12 tautan dihapus). `SpeedDialGate` = kunci bersama; `SpeedDialPins`
   dan `SpeedDialLinks` harus dibuat dengan gerbang yang sama (`MusicVerseApp.speedDialGate`). Total petak tampil = 26 + Kejutan; lagu rekomendasi
   mengisi sisa setelah tautan, sematan tidak pernah terpotong. Data lama di atas batas (mis. 27 lagu + 5 tautan) TIDAK dihapus; hanya sematan baru yang ditolak.
2. **Kejutan memilih dari semua petak** (`pickSurpriseTarget`, `SurpriseTarget.Song/Link`): lagu, playlist, Koleksi, artis, album ikut undian.
   Hasil lagu -> radio. Hasil playlist (Playlist saya / Koleksi / Deezer) -> satu lagu acak dari isinya -> radio (`HomeModel.surpriseSeed`).
   Hasil artis/album (atau playlist kosong/gagal dimuat) -> tautannya dibuka, persis seperti Metrolist.
3. **Judul dan sampul disegarkan** (`home/SpeedDialLinkRefresh.kt`, `SpeedDialLinkRefresher`): Playlist saya + Koleksi dari data perangkat setiap berubah
   (ganti nama langsung terbawa, padanan `updatePlaylistTitle`); artis/album/playlist Deezer dari jaringan paling sering 24 jam sekali per tautan
   (KV `mv2:speed-dial-links-refresh:v1`; sampul kosong dicoba lagi walau belum 24 jam; gagal = dilewati dan tidak dicatat). Nilai kosong tidak pernah
   menimpa data tersimpan. Sematan LAGU: metadata diperbarui dari rekomendasi yang sama (`enrichSpeedDialPins`), id/urutan tetap.
4. **Playlist Koleksi bisa disematkan** (`LinkKind.Saved`, lihat cara menyematkan di atas).

### Masih beda / catatan
- Urutan tampil: tautan dulu, lalu lagu (Metrolist mencampur menurut urutan sematan). Dua penyimpan terpisah (KV lama dipertahankan, tanpa migrasi).
- Album tidak punya pencarian per id di sini: judul/sampul/artis disegarkan dari lagu pertama album; bila sumber memberi kosong, data lama dipakai.
- Tes baru: `SpeedDialSharedLimitTest` (belum pernah dijalankan). Tes lama `linksStopAtTheLimit...` diubah ke batas 27.


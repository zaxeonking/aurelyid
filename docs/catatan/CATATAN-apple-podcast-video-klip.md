# Apple Music/Podcasts sebagai sumber cadangan: podcast (audio penuh) + klip video musik (22 Nov 2026 -> v106)

Status: **DITULIS, belum dikompilasi/dijalankan** (sandbox tanpa Gradle/Kotlin, tanpa internet). Uji:
`./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`, lalu `spotlessCheck`.

## Batas Apple (kenapa lagu musik TIDAK dijadikan sumber audio)
- Katalog Apple Music publik hanya memberi **cuplikan 30 dtk** (`previewUrl`); audio penuh = stream FairPlay (DRM), tidak bisa diputar/diunduh.
  Cuplikan juga akan ditolak resolver sebagai klip (`ClipOnly`), jadi menambahkannya tidak membuat lagu yang tak ketemu di YTM bisa diputar.
- **Podcast Apple lain**: `episodeUrl` iTunes = berkas mp3/m4a PENUH dari RSS acara, tanpa DRM. Itu yang dipakai.

## Perilaku
1. **Cadangan audio episode podcast** (`ApplePodcastSourcePlugin`, id `applepodcast`, nama "Apple Podcasts"): dicoba SETELAH `ytmusic`
   dan `ytvideo` gagal, hanya untuk episode (`WantedTrack.podcast`: id `ytpod:` atau tautan `open.spotify.com/episode/`).
   Berlaku untuk pemutaran, cek ketersediaan, dan unduhan (semua lewat `SourceMatcher`). Lagu musik tidak pernah memakainya.
   Storefront `us` lalu `id`; pencarian `entity=podcastEpisode`; URL audio diingat dari hasil cari (maks. 80), kalau tidak ada dicari lewat `lookup`.
2. **Klip video musik Apple** (`AppleMusicVideoCoverSource`): cadangan sampul bergerak PER LAGU setelah Canvas Spotify dan sebelum sampul
   bergerak album Apple. Cocok judul + artis + durasi (selisih <= 6 dtk), hanya `previewUrl` https dari `*.apple.com` / `*.mzstatic.com`.
   Mengikuti saklar Pengaturan > Pemutaran > "Sampul bergerak" (bawaan MATI). Cuplikan resmi, bukan video penuh, dan tidak semua lagu punya.
3. Sampul statis: sudah ada (`coverFallback`: iTunes lalu Deezer); tidak diubah.

## Berkas
Baru: `shared/.../data/source/ApplePodcastSourcePlugin.kt`, `shared/.../animatedcover/AppleMusicVideoCoverSource.kt`,
tes `ApplePodcastSourcePluginTest`, `AppleMusicVideoCoverSourceTest`.
Diubah: `ItunesDto.kt` (+`kind`, `previewUrl`, `episodeUrl`, `artworkUrl600`, semua default null), `ItunesApi.kt` (`searchPodcastEpisodeRows`,
`lookupRows`, `searchMusicVideoRows`), `SourcePorts.kt` (`SourcePlugin.supports`, bawaan true), `SourceMatcher.kt` (lewati penyedia yang
tidak mendukung lagu), `TrackMatch.kt` (`WantedTrack.podcast`, diisi `toWanted`), `MusicVerseApp.kt` (pemasangan).

## Perlu dicek
- Cari manual (`ManualSearcher`) SENGAJA tetap hanya YouTube; Apple Podcasts belum tampil di daftar manual.
- `WantedTrack` punya field baru: tes lama yang membandingkan `toWanted()` episode `ytpod:` dengan `WantedTrack(...)` tanpa `podcast = true` bisa gagal.
- `episodeUrl` bisa `http://` atau lewat pengalihan pelacak; bila cleartext diblokir, probe gagal dan resolver lanjut/gagal seperti biasa (T9).
- Tes baru `PodcastGatingTest` (flag `podcast`, penyedia khusus podcast dilewati untuk lagu). Tes lama tidak ada yang membandingkan `WantedTrack` utuh (hanya `ManualSearchTest` membaca `.title`).
- Respons iTunes belum diuji terhadap server asli; hanya JSON tiruan di tes.

## Podcast Apple + YouTube jadi SATU daftar (v107)
Status: **DITULIS, belum dikompilasi/dijalankan.** Tidak ada tab/tempat terpisah untuk Apple.
`MergedPodcastSearchSource` (`search/`) membungkus `YoutubePodcastSearchSource` + iTunes; dipasang di `MusicVerseApp` (pil Podcast di Cari).
- **Tanpa data kembar:** acara dianggap sama bila judulnya sama (dinormalkan); episode bila judul sama, atau saling memuat (>= 12 huruf)
  dengan durasi selisih <= 90 dtk dan nama acara cocok ("Eps 1" tidak menelan "Eps 10"). Satu entri tersisa.
- **Saling melengkapi:** identitas YouTube menang (id acara `MPSP..`, episode `ytpod:<videoId>`: mode Video, pin, unduhan tidak berubah);
  Apple mengisi yang kosong (sampul, pembuat, durasi). Acara/episode yang HANYA ada di Apple ditambahkan di belakang:
  acara `apple:<collectionId>`, episode `ytpod:apple.<trackId>` (tetap berawalan `ytpod:` supaya semua tempat yang mengenali podcast
  tidak berubah; `PODCAST_APPLE_ID_MARK`). Audionya dicari resolver lewat judul + acara (YouTube dulu, lalu `ApplePodcastSourcePlugin`).
- **Satu katalog gagal** = hasil katalog lain tetap tampil; dua-duanya gagal = galat YouTube.
- Episode Apple-saja tidak punya video YouTube: `Track.podcastVideoId()`, `podcastVideoIdOf` (MusicVerseApp), dan `VideoMode` mengembalikan null
  (tanpa pil Video / tanpa tawaran unduh video / tanpa pin).
- Berkas: baru `search/MergedPodcastSearchSource.kt` + tes; diubah `ItunesDto` (+`collectionId`), `ItunesApi` (`searchPodcastRows`, `podcastEpisodeRows`),
  `PodcastSearch.kt` (`PODCAST_APPLE_ID_MARK`, `podcastVideoId`), `MusicVerseApp.kt`, `VideoMode.kt`.
- Perlu dicek: pencocokan judul bisa meleset bila tulisan beda jauh antara YouTube dan Apple (hasilnya muncul dobel, bukan hilang);
  episode Apple-saja yang judulnya tak ketemu di YouTube diputar lewat `ApplePodcastSourcePlugin`.

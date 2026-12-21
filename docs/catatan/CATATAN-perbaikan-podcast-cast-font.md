# Perbaikan podcast (cari/putar/unduh), cast, dan font bawaan (23 Nov 2026)

Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/perangkat). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## 1. Episode podcast ada di daftar tapi tidak bisa diputar
Penyebab: episode yang tidak di-pin (episode khusus Apple `ytpod:apple.<id>`, atau pin hilang) dicari ulang lewat judul, lalu
`isLikelyClip`/`durationFit` memakai toleransi 1,5 dtk (aturan lagu). Durasi podcast hanya perkiraan (iklan dinamis, potongan intro),
jadi episode utuh ditolak sebagai "klip" atau skornya jatuh di bawah ambang.
- `domain/audio/ClipDetect.kt`: `isLikelyPodcastClip`, `podcastDurationFit`, `podcastDurationProblem`, toleransi max(5 dtk, 5%).
- `SourceMatcher.kt` dan `TrackMatch.kt` (`durationScore`): memakai aturan podcast bila `wanted.podcast`.
- `PodcastSearch.pinEpisodes`: episode Apple kini di-pin ke plugin `applepodcast` dengan id Apple-nya, jadi audio diambil LANGSUNG
  lewat id (bukan tebakan judul).

## 2. Unduhan podcast "100% lalu mengulang"
Perbaikan 23 Nov sebelumnya hanya menutup selisih durasi. Masih ada dua jalur ulang:
- `checkDownloadedFile`: batas "terlalu kecil untuk durasi" 5 KB/dtk (40 kbps) menolak podcast mono 24-48 kbps SETELAH 100%.
  Untuk podcast kini lantainya 1,5 KB/dtk.
- `DownloadJobRunner`: penolakan non-`retrySame` memanggil `mismatch()` yang menyingkirkan sumber lalu mencoba lagi sampai 5 putaran;
  pada episode ber-pin sumbernya tetap sama, jadi berkas yang sama diunduh 6-7 kali. Untuk `ytpod:` penolakan kini dibatasi `REJECT_RETRY_MAX`.
Tes: `lowBitratePodcastIsNotRejectedAsTooSmall`, `PodcastDurationTest`.

## 3. Cast: perangkat ketemu tapi tidak tersambung
Dugaan penyebab (dari kode; belum diuji di TV/speaker):
- Soket kendali memakai batas baca 5 dtk; banyak TV baru menjawab `SetAVTransportURI` setelah memeriksa URL (lebih lama) -> dianggap gagal.
  Kini 20 dtk untuk perintah kendali (polling `Get*` tetap 5 dtk).
- DIDL-Lite ditolak sebagian perangkat: `setUri` diulang tanpa metadata sebelum menyerah.
- URL audio `https://...googlevideo` tidak bisa dibuka pemutar DLNA (hanya http, tanpa User-Agent yang diminta sumber). Kini ada relay LAN:
  `LocalStreamProxy.lanUrlFor` (server kedua, token acak, hanya URL terdaftar yang dilayani, mati di `close`) dan hook `relayUrl` di
  `RemoteRendererEngine` (dipasang di `PlaybackHost`). Bila relay gagal, jatuh ke URL langsung seperti sebelumnya.
Belum ada: Google Cast (Chromecast) -- masih DLNA/UPnP saja. Perlu dicek: apakah firewall/AP isolation memblokir TV mengakses ponsel.

## 4. Font: daftar font bawaan di menu Custom
Pengguna tidak perlu membawa berkas sendiri. `designsystem/FontPresets.kt` (9 font OFL di `assets/fonts`, lisensi di `assets/licenses`):
Montserrat, Outfit, Instrument Sans, Bitter, Gelasio, Lora, Crimson Text, JetBrains Mono, Comic Relief. Dipilih lewat chip di kartu Font
(Pengaturan > Tema), diimpor lewat `CustomFontManager.importFont` yang sama dengan berkas pilihan pengguna (jadi "Atur ulang" tetap bekerja).
Pilihan berkas sendiri tetap ada. String baru `theme_font_presets` (EN + ID). Penambahan APK sekitar 1,9 MB.

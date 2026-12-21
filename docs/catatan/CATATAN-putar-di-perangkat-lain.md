# Putar di perangkat lain: DLNA/UPnP (23 Nov 2026)

Status: **DITULIS, belum dikompilasi/dites/dijalankan** (sandbox tanpa Gradle/kotlinc dan tanpa perangkat DLNA).
Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`, lalu uji di TV/speaker sungguhan.
Tidak ada dependensi baru, jadi berkas kunci Gradle tidak perlu dibuat ulang.

## Yang dikerjakan
Hanya **DLNA/UPnP** (AVTransport). **Google Cast TIDAK dikerjakan**: butuh `play-services-cast-framework` (dependensi baru,
berkas kunci harus ditulis ulang dengan `--write-locks`), Play Services di perangkat, dan tidak bisa diuji tanpa Chromecast.
Kerjakan sebagai langkah terpisah bila memang dibutuhkan.

- `shared/.../cast/` (commonMain, murni, bertes):
  - `UpnpXml` (escape/unescape, pembaca tag), `Ssdp` (pesan M-SEARCH, urai balasan), `UpnpUrls` (urai/gabung URL, penjaga IPv4 lokal),
    `UpnpDevice` (`RendererDevice`, urai `device.xml`), `UpnpSoap` (envelope SOAP, DIDL-Lite, waktu `H:MM:SS`, urai posisi/status),
    `UpnpHttp` (port + `RawHttp`: susun permintaan, urai jawaban Content-Length/chunked), `UpnpRenderer` (klien satu perangkat).
  - `RemoteRendererEngine`: `PlaybackEngine` yang memutar di perangkat jauh. Perangkat mengambil audio SENDIRI dari URL sumber;
    ponsel mengirim SetAVTransportURI/Play/Pause/Seek/Stop dan bertanya status+posisi tiap 1 dtk (polling).
  - `SwitchablePlaybackEngine`: satu mesin untuk coordinator, membungkus mesin lokal (Media3) dan jauh. Memilih perangkat
    memindahkan lagu yang sedang jalan di posisi yang sama; memutus memindahkannya kembali.
- `androidApp/.../cast/`: `SocketUpnpHttp` (HTTP/1.1 lewat `Socket`), `UpnpScanner` (SSDP via UDP multicast + `MulticastLock`),
  `CastSettingsModel`. UI: `ui/settings/CastSection.kt` di Pengaturan > Pemutaran (cari, pilih, "Kembali ke ponsel ini").
- Terpasang di `PlaybackHost` (`engine` kini `SwitchablePlaybackEngine`; `castSettingsModel`), `AppRoot`, `PlaybackSettingsScreen`,
  izin `CHANGE_WIFI_MULTICAST_STATE` di manifest, 9 string (EN + ID).

## Pembaruan: simpan perangkat + tombol di pemutar penuh (**belum dikompilasi/dites**)
- `shared/.../cast/SavedRenderer.kt`: `SavedRendererStore` menyimpan pemutar terpilih di KV (`mv2:cast-device:v1`, JSON). Saat dibaca,
  alamatnya divalidasi ulang (http, IPv4 lokal, host deskripsi = host kendali). Tes: `cast/SavedRendererTest.kt`.
- `CastSettingsModel` kini menerima `saved`; memulihkan pilihan saat app dibuka, menyimpan di `select`, menghapus di `disconnect`.
  Jatuh-balik otomatis (perangkat mati) TIDAK menghapus pilihan.
- Pemutar penuh: tombol Cast (`PlayerIcons.Cast`) di baris alat (aksen bila sedang diputar di perangkat jauh) membuka sheet
  `PlayerSheets.castDevice()`: cari otomatis, daftar perangkat (centang = aktif), "Kembali ke ponsel ini", "Cari perangkat". String baru: `cast_sheet_status`.
- Ikon Cast digambar dari path lucide; geometrinya belum dilihat di perangkat.

## Keputusan desain
- **Soket mentah, bukan HttpURLConnection/OkHttp.** `network_security_config` hanya mengizinkan cleartext ke 127.0.0.1, dan
  DLNA hanya bicara `http://`. Daripada membuka cleartext untuk semua domain, permintaan UPnP lewat `Socket` sendiri.
- **Penjaga jaringan.** `SocketUpnpHttp` hanya mau menghubungi IPv4 lokal (10/8, 172.16/12, 192.168/16, 169.254/16). Alamat
  deskripsi dan alamat kendali harus berhost SAMA; `//host/...` ditolak; jawaban maks. 512 KB.
- **Lagu yang tak bisa dikirim tetap di ponsel.** URL dipilih seperti mesin lokal (`handoff.directUrl` lalu `streamUrl`). Bila bukan
  http(s) atau menunjuk loopback (proxy 127.0.0.1, berkas lokal/unduhan), lagu itu diputar di ponsel selama perangkat terpilih;
  UI menampilkan catatannya (`CastState.trackOnDevice`).
- **Pulih otomatis.** Bila perangkat jauh gagal (SetAVTransportURI ditolak, 5 polling berturut-turut gagal, tak mulai main dalam 25 dtk),
  pemutaran kembali ke ponsel di posisi terakhir dan UI memberi tahu (`fellBackFrom`); galatnya tidak diteruskan ke coordinator.
- **STOPPED** dibaca: dekat akhir lagu (atau durasi tak diketahui) = `Ended`; di tengah lagu = jeda dari luar (mis. tombol Stop remote TV).
  Posisi yang dilaporkan saat STOPPED diabaikan (banyak perangkat mengembalikannya ke 0).

## Batasan yang diketahui
1. **Format.** Banyak TV/speaker tak bisa memutar WebM/Opus (format umum URL YouTube); MP3/AAC/M4A/FLAC lebih aman. Bila perangkat
   tak bisa memutar, hasilnya "tak mulai main" -> kembali ke ponsel setelah 25 dtk. Tidak ada transkode.
2. **URL sumber.** Perangkat mengambil URL tanpa header/User-Agent khusus. Sumber yang butuh header tertentu, atau URL yang terikat
   ke sesi, bisa ditolak perangkat. Belum diuji dengan sumber nyata **[I]**.
3. **Lagu unduhan/lokal tidak bisa dikirim** (butuh server HTTP LAN di ponsel; belum dibuat).
4. **Volume dan kecepatan tidak diteruskan.** Ducking fokus audio, pudar sleep timer, kecepatan putar, lewati hening, EQ, dan crossfade
   hanya berlaku di ponsel. Sleep timer tetap menjeda (perintah Pause), tetapi tanpa pudar.
5. **Mulai jeda di posisi tertentu** (pindah perangkat saat jeda) memakai Play -> Seek -> Pause: perangkat bisa bersuara sekejap.
6. **Status lewat polling 1 dtk**, jadi tombol jeda/lanjut dari remote TV terlambat sampai 1 dtk terbaca.
7. ~~Pilihan perangkat tidak disimpan~~ **SUDAH** (lihat "Pembaruan"). Bila perangkat tersimpan sedang mati, lagu pertama gagal mulai (hingga 25 dtk) lalu kembali ke ponsel; pilihan tetap tersimpan.
8. **Pencarian** hanya IPv4, dan memakai jaringan bawaan; saat Wi-Fi tanpa internet dan data seluler aktif, multicast mungkin keluar
   lewat jalur yang salah **[I]**. Belum ada pemilihan jaringan Wi-Fi secara eksplisit.
9. **Android 16/17 "izin jaringan lokal"**: belum ditambahkan (targetSdk 36). Bila nanti targetSdk dinaikkan ke 37, kemungkinan perlu izin
   jaringan lokal saat runtime agar SSDP/soket ke LAN jalan **[I]**; cek dokumentasi Android saat itu.
10. ~~Entri hanya di Pengaturan~~ **SUDAH** ada tombol Cast di pemutar penuh (lihat "Pembaruan"). Menu lagu belum.

## Cek pertama kali dibangun
1. `./gradlew :shared:allTests` (tes baru: `cast/UpnpTest.kt`, `cast/CastEngineTest.kt`). Tes mesin memakai `runTest` + `backgroundScope`;
   bila API waktu virtual berbeda di versi coroutines-test yang terpasang, sesuaikan `currentTime`/`advanceTimeBy`.
2. Kompilasi `androidApp`: `PlaybackHost` kini memakai `SwitchablePlaybackEngine`; pastikan semua pemakaian `engine` masih cocok
   (`setVolume`, `setSpeed`, `setSkipSilence`, `audioSessionId`, `livePositionSeconds`).
3. Di perangkat: "Cari perangkat" menemukan TV/speaker; pilih -> lagu pindah di posisi yang sama; jeda/lanjut/geser dari app jalan;
   pilih "Kembali ke ponsel ini" -> lanjut di ponsel; matikan perangkat saat main -> kembali ke ponsel dengan catatan.

## Lisensi
Ditulis sendiri dari spesifikasi UPnP/SSDP/DLNA yang terbuka. Tidak ada baris yang disalin dari Metrolist (GPL-3.0).

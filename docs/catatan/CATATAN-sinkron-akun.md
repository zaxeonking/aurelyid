# Sinkron playlist ke akun Spotify / YouTube Music

Status: **kode ditulis, BELUM dikompilasi dan BELUM dijalankan** (sandbox tanpa Gradle/Kotlin). Jalankan
`./gradlew :shared:testAndroidHostTest` lebih dulu dan perbaiki galat kompilasi bila ada.

## Cara kerja
1. Pengguna login lewat WebView (`WebLogin.YoutubeMusic` / `WebLogin.Spotify`). Cookie disalin ke
   `AndroidAccountSessionStore` (AES-GCM, kunci Keystore), lalu cookie WebView dihapus.
2. `RemoteLibraryProvider` per layanan:
   - YouTube Music: `YoutubeMusicLibraryProvider` (`youtubei` + `SAPISIDHASH` dari cookie).
   - Spotify: `SpotifyRestLibraryProvider` (REST `api.spotify.com/v1`, token dari `SpotifyTokenSource`).
3. `PlaylistSyncEngine` memakai `planPlaylistSync` (murni, ada tesnya): hanya MENAMBAH. Lagu yang dihapus di satu
   sisi tidak dihidupkan kembali dan tidak dihapus di sisi lain.
4. Pencocokan lintas layanan: `TrackMatcher` (ISRC, lalu judul+artis pertama, lalu skor dengan durasi).

## Yang BELUM ada (sengaja)
- `SpotifyTokenSource` versi sesi web (cookie `sp_dc` -> token). Itu bergantung pada mekanisme anti-otomasi
  Spotify yang sering berubah; tidak saya tulis. (Alternatif resmi PKCE sudah ada: lihat `CATATAN-sinkron-akun-login-worker.md`.)
- ~~Layar login Compose, tombol "Sync sekarang", `WorkManager` periodik~~ -> SUDAH ada, lihat `CATATAN-sinkron-akun-login-worker.md`.
- UI untuk MENAUTKAN playlist (ekspor/impor/tautkan) belum ada.
- Penghapusan lagu / sinkron deretan urutan. Sengaja v1 hanya menambah.

## Penyambungan (contoh)
```kotlin
val sessions = AndroidAccountSessionStore(context)
val sha1 = AndroidSha1Hex()
val ytm = YoutubeMusicLibraryProvider(apiHttp, sessions, clock, sha1)
val spotify = SpotifyRestLibraryProvider(apiHttp, mySpotifyTokenSource)
val engine = PlaylistSyncEngine(RepositorySyncLocalStore(userPlaylistRepo), SqlSyncLinkStore(db, dispatchers), clock)
engine.exportLocal(localId, ytm)            // buat playlist baru di YT Music
engine.importRemote(ytm, ref)               // impor playlist YT Music jadi playlist lokal
sqlLinkStore.links().forEach { engine.sync(it, providerFor(it.provider)) }  // sinkron ulang
```

## Hal yang harus diperiksa
- **Skema DB:** `RemoteLink.sq` menambah tabel. Instalasi yang sudah ada butuh berkas migrasi `.sqm`.
- **Backup:** kecualikan `mv_sync_session` dari Auto Backup di manifest.
- **Spotify [?]:** cocokkan jalur di `SpotifyPaths` dengan changelog Februari 2026.
- **YouTube Music [?]:** parser diuji hanya dengan JSON sintetis; uji dengan respons asli dan perbarui bila bergeser.
- **Login Google di WebView** sering ditolak ("browser tidak aman"); perlu diuji di perangkat.
- **Risiko:** jalur tidak resmi, melanggar ToS kedua layanan, bisa rusak sewaktu-waktu. Jadikan opsional dan beri
  peringatan jelas di layar login. Jangan log cookie/token.

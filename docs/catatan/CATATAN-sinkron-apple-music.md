# Sinkron Apple Music (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## Cara kerja
- `SyncProvider.AppleMusic` (key `applemusic`, jangan diubah). Penyedia: `sync/remote/AppleMusicLibraryProvider.kt`, auth: `AppleMusicAuth.kt`.
- Token pengembang (Bearer) dari `AppleTokenProvider` (pemutar web) + `Music-User-Token` dari cookie `media-user-token` (login WebView music.apple.com). Hanya `media-user-token=<nilai>` yang disimpan (terenkripsi), tidak pernah dicatat ke log.
- Playlist/album/artis pustaka dibaca lewat `/v1/me/library/...`; playlist baru dan penambahan lagu lewat POST. Artis = lagu teratas katalog (maks. 200). Podcast tidak didukung.
- Aturan batas/anti-kembar/nama unik/1.000 lagu/hanya-menambah SAMA dengan layanan lain karena lewat `RemoteLibraryImporter` dan `PlaylistSyncEngine`.
- Daftar yang gagal di tengah = galat (bukan daftar sebagian), supaya sinkron tidak menambah lagu ganda.
- 401/403: token pengembang diambil ulang sekali; tetap ditolak = "Masuk lagi". 403 pada playlist yang masih bisa dibaca = `apple_read_only`.

## Berkas diubah
SyncModels, PlaylistSyncEngine (`appleSongIdOf`), AndroidSyncHelpers (`WebLogin.AppleMusic`), MusicVerseApp, AccountSyncModel (`completeAppleLogin`), WebLoginScreen (polling cookie tiap detik), AccountCards/AccountConnectFlow/AccountSyncScreen, `ProviderBrand.kt` (baru), ShellLabels, RemoteLibraryScreen, PlaylistLinkPanel/Model, strings EN+ID. Tes: `AppleMusicLibraryTest`.

## Harus diverifikasi di perangkat
- Login WebView Apple (cookie muncul? halaman mobile mengalihkan?).
- Endpoint/respons `amp-api.music.apple.com` (hanya diuji dengan JSON sintetis).
- Jalur tidak resmi: bisa rusak kapan saja, melanggar ketentuan Apple.

## Nama + foto akun (23 Nov 2026, UPAYA TERBAIK, belum diuji)
Apple Music API resmi TIDAK punya endpoint profil. `AppleMusicLibraryProvider` kini juga `SpotifyProfileSource`: `profile()` mencoba
`/v1/me/social/profile`, `/v1/me/social-profile`, `/v1/me/profile` (tebakan, tidak terdokumentasi) berurutan dengan token yang sama; respons dibaca
longgar (`parseProfile`: `data[0].attributes`/`data[0]`/akar; nama dari name/displayName/fullName/handle; foto dari `artwork` atau `avatar.url`).
Semua gagal = diam (kartu tetap "Connected" tanpa nama). `lastErrorDetail` tidak berubah oleh probe. Dipasang di `AccountSyncModel(appleProfileSource)`
dan `MusicVerseApp`. Tes: `parsesProfileFromLooseShapes`.
Jika tetap kosong di perangkat: catat path/respons nyata dari web player (DevTools music.apple.com, panggilan amp-api yang membawa nama profil)
lalu ganti `PROFILE_PATHS`/`parseProfile`. Cadangan: nama manual atau tampil storefront + status langganan.

## Login Apple langsung ke layar masuk (23 Nov 2026, belum diuji)
Beranda music.apple.com tampil dulu karena dialog masuk hanya terbuka lewat tombol "Sign In" (tidak ada URL langsung yang diketahui).
`WebLoginScreen.kt`: `APPLE_SIGNIN_JS` dijalankan di `onPageFinished` untuk Apple; mengetuk tombol "Sign In"/"Masuk" otomatis sekali (coba tiap 250 ms, maks. 10 dtk,
menelusuri shadow root). Bila tombol tak ketemu (Apple mengubah halaman), pengguna tetap bisa mengetuk sendiri. Beranda mungkin sekilas terlihat sebelum dialog.

## Login Apple langsung ke layar masuk, diperkuat (23 Nov 2026, belum diuji di perangkat)
Cek web: tidak ada URL langsung yang stabil ke dialog "Continue with Email" (hanya `authorize.music.apple.com/woa` milik MusicKit yang butuh
`window.opener` untuk mengembalikan token, jadi tidak cocok untuk jalur cookie `media-user-token` ini). Maka tetap lewat tombol "Sign In", tetapi `APPLE_SIGNIN_JS` diperkuat:
- Penyebab dugaan upaya lama gagal: ketukan hanya SEKALI dan bisa kena tombol "Sign In" tersembunyi (menu samping) atau tidak memicu pendengar pointer.
  Kini hanya tombol TERLIHAT, urutan pointerdown/mousedown/pointerup/mouseup/click, dan diulang (maks. 4x, jeda 1,8 dtk) sampai dialog (iframe besar) muncul.
- Selubung gelap + spinner menutup beranda sejak `onPageStarted` (maks. 8 dtk; hilang saat dialog muncul). Tombol tak ketemu = selubung hilang, pengguna ketuk sendiri.
- Setelah dialog terlihat sekali skrip berhenti, jadi menutup dialog tidak memicu ketukan ulang.
Jika tetap gagal: aktifkan `SHOW_DEBUG` di `WebLoginScreen.kt` dan kirim teks diagnostiknya (struktur tombol Sign In di halaman asli).

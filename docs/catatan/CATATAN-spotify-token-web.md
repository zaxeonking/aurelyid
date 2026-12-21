# Spotify tanpa Client ID: tangkap token web player (TIDAK RESMI)

Status: **kode ditulis, BELUM dikompilasi dan BELUM dijalankan.** Dibuat setelah menelaah cara aplikasi lain (Auralys)
login Spotify: WebView ke login web Spotify, lalu membaca token yang diminta web player sendiri.
Kode di sini ditulis sendiri dari gambaran itu; tidak ada kode, rahasia, atau hash yang disalin dari aplikasi lain.

## Alur
Pengaturan > Akun & sinkron > **Masuk tanpa Client ID (tidak resmi)** > login di WebView > setelah `open.spotify.com`
termuat, JavaScript yang disuntik menyalin respons `open.spotify.com/api/token` ke jembatan `MvSpotify`; bila isinya
token sah (bukan anonim, belum habis) layar menutup sendiri dan token disimpan terenkripsi (Keystore) sebagai sesi
bertanda `"m":"web"`. `SpotifyAutoTokenSource` memilih: sesi web dipakai selama hidup, selain itu jalur resmi (PKCE).

## Batasan (jangan kaget)
- Token web hidup **~1 jam** dan TIDAK bisa disegarkan lewat HTTP biasa (butuh rahasia pembuat-token Spotify, yang tidak
  dipakai). Penyegaran = membiarkan web player meminta token baru: lihat "Penyegaran diam-diam" di bawah. YouTube Music
  tidak terpengaruh.
- Cookie WebView sengaja TIDAK dihapus setelah login jalur web (dihapus saat "Keluar"). `app_webview` dikecualikan dari
  backup (`backup_rules.xml`, `data_extraction_rules.xml`).
- Jembatan JS terlihat oleh semua halaman di WebView itu (termasuk halaman login pihak ketiga). Isinya hanya dipakai bila
  lolos `SpotifyWebSession.parseTokenPayload`; tidak ada data aplikasi yang bisa dibaca halaman.
- Melanggar ketentuan Spotify; bisa rusak kapan saja; risiko akun ditanggung pengguna (peringatan tampil di layar).

## Penyegaran diam-diam (WebView tersembunyi, TIDAK RESMI)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- `SpotifyAutoTokenSource` (+ `SpotifyWebRefresher`, `WebRefreshOutcome` di `SpotifyWebToken.kt`): token web habis ->
  panggil penyegar di bawah kunci (`Mutex`, satu penyegaran sekaligus; pemanggil yang menunggu memakai hasilnya), simpan
  token baru, lanjut. Tanpa penyegar perilaku lama (minta masuk lagi) tetap.
- `app/sync/HiddenWebViewSpotifyRefresher.kt`: cek cookie `sp_dc`; bila ada, muat `open.spotify.com` di WebView yang tidak
  ditampilkan, kait JS yang SAMA dengan layar login (`TOKEN_HOOK_JS`, `SpotifyTokenBridge`; kini `internal` di
  `WebLoginScreen.kt`) menangkap respons `/api/token`. Batas waktu 25 dtk, muat ulang sekali setelah 8 dtk, WebView selalu
  dibongkar di `finally`.
- Hasil -> galat: cookie mati / dialihkan ke `accounts.spotify.com` / hanya sesi anonim sampai waktu habis =
  `PermissionDenied` (sinkron menandai "Masuk lagi"); belum berhasil / payload tak layak = `Network` (sementara, TIDAK
  menandai "Masuk lagi"; Worker mengulang sesuai aturannya, maks. 3).
- `isSyncSignedIn` (Spotify) kini selalu benar bila ada sesi; `AccountSyncModel` tidak lagi menandai "Masuk lagi" hanya
  karena token habis. "Masuk lagi" muncul hanya bila sinkron menemukan sesi mati.
- Dari Worker latar belakang kurang andal (Android bisa menunda JS/membekukan proses); paling mulus saat aplikasi terbuka.
  Efeknya "Sinkron sekarang" lancar tanpa tombol "Masuk lagi" selama cookie hidup, tetapi tambah beberapa detik.
- Uji baru: `SpotifyWebTokenTest` (penyegar sukses/cookie mati/sementara/payload buruk/dua pemanggil bersamaan).
- Belum terbukti di perangkat: WebView yang tidak terpasang ke jendela tetap menjalankan JS web player dan memicu
  `/api/token`; web player memakai cookie `sp_dc` yang sama untuk token baru; bentuk respons (lihat butir 2 di bawah).

## Yang BELUM terbukti (uji di perangkat, urut)
1. Web player Spotify mau memuat di WebView (bisa menolak "browser tidak didukung").
2. Nama bidang respons `/api/token` (`accessToken`, `accessTokenExpirationTimestampMs`, `isAnonymous`): dari ingatan [?].
   Bila beda, login "gagal" tanpa pesan jelas: periksa bentuk respons asli dan sesuaikan `parseTokenPayload`.
3. Suntikan JS mendahului permintaan token pertama (ada muat ulang otomatis sekali setelah 8 dtk sebagai cadangan).
4. **Token web diterima `api.spotify.com/v1` untuk playlist** ([?]). Auralys memakai GraphQL web player dengan hash kueri,
   yang mungkin berarti REST v1 tidak cukup. Bila `/me/playlists` atau `/playlists/{id}/tracks` gagal (401/403),
   langkah berikut = pembaca GraphQL (rapuh: hash berubah), BUKAN memaksa REST.

## Berkas
`shared/.../sync/remote/SpotifyWebToken.kt` (+ `SpotifyWebTokenTest.kt`), `ui/settings/WebLoginScreen.kt`,
`AccountSyncModel.kt`, `AccountSyncScreen.kt`, `MusicVerseApp.kt`, string EN+ID, aturan backup.

## Perbaikan v33: layar login web Spotify menutup sendiri sebelum login
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala: begitu tombol Connect ditekan, WebView langsung hilang. Dugaan penyebab (belum terbukti tanpa log): payload
  `/api/token` anonim lolos `parseTokenPayload` karena penolakan anonim hanya bila `isAnonymous` ADA dan bernilai true.
- Perbaikan: `LoginClient.onWebTokenPayload` kini juga mensyaratkan cookie `sp_dc` (`WebLogin.isLoggedIn`). Tanpa itu
  payload diabaikan dan layar tetap terbuka sampai pengguna benar-benar masuk.
- Catatan: bila cookie `sp_dc` sisa dari percobaan sebelumnya masih berlaku, halaman login langsung dialihkan ke
  `open.spotify.com` dan layar menutup seketika. Itu perilaku sah (sudah masuk), bukan galat.

## Perbaikan v36: WebView login Spotify kosong / hilang sendiri
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala (rekaman layar): tekan Connect -> kotak putih kepotong dengan "Loading..." -> area WebView kosong (hanya tombol Cancel).
- Penyebab: halaman di `MvAppShell` selalu (a) direkam ke `GraphicsLayer` sumber blur kaca (`mvBackdropSource`) dan
  (b) dibungkus lapisan `Offscreen` + `DstIn` (`mvTopEdgeFade`). WebView digambar lewat fungsi native di RenderNode-nya
  sendiri, jadi di dalam kedua lapisan itu ia tidak tergambar. Clip Compose pada `AndroidView` menambah risiko yang sama.
- Perbaikan: `MvWebHost` (penanda WebView aktif; `MvWebHostEffect()` dipanggil `WebLoginScreen`). Selama aktif, shell
  melewati `mvTopEdgeFade` dan `mvBackdropSource` merekam-lewati (gambar langsung). Sudut membulat WebView kini lewat
  `ViewOutlineProvider` + `clipToOutline`, bukan `Modifier.clip`.
- Efek samping: blur dok pemutar memakai rekaman terakhir selama layar login terbuka. Uji di perangkat.

## v37: v36 belum menyelesaikan (rekaman kedua masih kosong) -> diagnostik + dugaan lain
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Layar login kini menampilkan satu baris DIAGNOSTIK sementara di bawah "Cancel": `host+path len=<teks body> ch=<elemen body> rs=<readyState>`
  dan galat konsol JS terakhir. Baca: `len=0 ch=0`/`-1` = halaman memang kosong (masalah di Spotify/UA/JS, bukan di tampilan);
  `len>0` tapi layar kosong = masalah penggambaran WebView. Hanya di layar, tidak dicatat. HAPUS setelah masalah ketemu.
- Dugaan tambahan yang dicoba: `forceDark = FORCE_DARK_OFF` (MIUI/HyperOS memaksa gelap), `LAYER_TYPE_HARDWARE`, `databaseEnabled`.

## v38: otomatis ganti User-Agent bila halaman Spotify kosong
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- YouTube (kode WebView sama) tampil normal, Spotify kosong -> penyebabnya khusus Spotify, bukan lapisan shell.
- `LoginClient.scheduleBlankCheck`: 3,5 dtk setelah halaman selesai, bila `document.body.innerText` kosong, ganti UA lalu muat ulang
  halaman login: percobaan 1 = UA bawaan WebView (`defaultUa`), percobaan 2 = UA Chrome desktop. Maks. 2 kali.
- Baris diagnostik masih ada (menampilkan "halaman kosong -> coba UA #n").

## v39: UA Chrome Android tetap sebagai percobaan pertama
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Menelaah konfigurasi login Spotify di aplikasi pembanding (hanya KONSTANTA konfigurasi: alamat login yang sama dan UA yang dipakai;
  tidak ada kode, rahasia, atau hash yang disalin): WebView login memakai UA Chrome Android lengkap dan tetap
  ("Linux; Android 14; Pixel 8 ... Chrome/124.0.0.0 Mobile Safari/537.36"), bukan UA asli perangkat yang diedit.
- Kini `MOBILE_CHROME_UA` = UA awal jalur Spotify. Bila halaman kosong: percobaan 1 UA bawaan WebView, percobaan 2 UA Chrome desktop (v38).

## v40: halaman Spotify ADA isinya tapi tak terlihat (len=249) -> tolak mode gelap paksa
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Diagnostik v39 di perangkat: `accounts.spotify.com/en/login len=249 ch=5 rs=complete` = DOM terisi, layar tetap kosong -> masalah penggambaran/warna,
  bukan halaman kosong.
- Dugaan: mode gelap paksa tingkat sistem/ROM menggelapkan teks halaman bertema gelap (Spotify); halaman terang (Google) justru terbantu. Kini
  `isForceDarkAllowed = false` (API 29+) dan `isAlgorithmicDarkeningAllowed = false` (API 33+) pada WebView.
- Diagnostik diperluas: warna teks/latar body, opacity, visibilityState, ukuran jendela JS dan ukuran View.

## v41: diagnostik v40 -> halaman "benar" tapi tak terlihat; probe geometri DOM
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Hasil v40 di perangkat: warna teks putih, latar rgb(18,18,18), opacity 1, visibilityState visible, jendela JS 324x405 (= ukuran View), dpr 3.
  Galat konsol: `requestStorageAccess: Permission denied`. Jadi teks/latar/ukuran semuanya wajar tapi layar kosong.
- v41: `DIAG_JS` menampilkan potongan teks halaman, elemen di tengah layar (tag, kotak, position, z-index, background), dan kotak/display/visibility
  tiap anak body, plus jumlah iframe/canvas. Tujuan: tahu apakah ada lapisan penutup (overlay) atau konten di luar layar. HAPUS setelah masalah ketemu.

## v42: akar masalah terlihat — tinggi halaman Spotify 0 (konten runtuh)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Probe v41 di perangkat: `html`/`DIV#__next` berukuran 324x**0** padahal teks halaman ada ("Welcome back / Email / Continue with Google..."),
  elemen di tengah layar = HTML. Jadi tata letak runtuh (tinggi 0, kemungkinan overflow tersembunyi) -> tak ada yang tergambar.
- Dugaan: CSS Spotify memakai fitur yang tak didukung mesin WebView perangkat (mis. satuan `dvh`/`svh`, atau animasi masuk yang tersangkut),
  apalagi UA mengaku Chrome 124. v42 menampilkan versi WebView asli (`wv=`), `dvh=` (dukungan satuan), pohon elemen (tinggi/overflow/position/animasi),
  dan menyuntik CSS yang mematikan animasi/transisi (`NO_ANIM_JS`) 0,6 dtk setelah halaman selesai.

## v43: WebView 158 (modern, dvh didukung) -> bukan WebView tua; tata letak halaman Spotify runtuh
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Probe v42: `wv=158.0.8127.46`, `dvh=true` -> mesin modern, teori "WebView tua" gugur. `html`/`body` tinggi 0; `<main>` `position:absolute` tinggi 48px
  `overflow:auto` (hanya muat header); `<section>` 676px di dalamnya terpotong. Gambar logo pun tak terlihat -> posisi `<main>` perlu dicek (probe kini
  mencetak x,y, top/bottom, transform, visibility, opacity).
- v43: CSS pemulih tata letak ikut disuntik (`html,body,#__next` tinggi 100%; `main` jadi relative, tinggi auto, overflow visible) di samping mematikan animasi.

## v44: v43 BERHASIL (form login Spotify tampil) lalu "hilang" karena teks diagnostik
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Rekaman v43: form "Welcome back / Email / Continue" tampil, lalu hilang. Penyebab hilangnya: baris diagnostik jadi ~25 baris, mendorong WebView
  turun sampai `view=972x67` (67px). Perbaikan tata letak (CSS pemulih) sendiri berhasil.
- v44: diagnostik dimatikan (`SHOW_DEBUG = false`); CSS pemulih disuntik lebih awal dan berulang (segera, 300 ms, 1,2 dtk, serta `onPageCommitVisible`),
  dan hanya di `accounts.spotify.com` (web player tidak diubah).
- Akar masalah di sisi Spotify masih tak diketahui (html/body tinggi 0, `<main>` absolute 48px); CSS pemulih hanya menutupinya.

## v45: "Spotify won't work if you block protected content" setelah login -> izin media terlindung (EME)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala (tangkapan layar): login berhasil, tapi layar tetap di halaman `open.spotify.com` dengan pesan "block protected content / incompatible browser ... Get the app"; token tak tertangkap, playlist tak terbaca.
- Dugaan akar: web player memeriksa EME/Widevine. `WebChromeClient` tidak menangani `onPermissionRequest`, jadi izin `RESOURCE_PROTECTED_MEDIA_ID` ditolak (bawaan) -> player berhenti sebelum meminta `/api/token`. [?] belum terbukti di perangkat.
- Perbaikan: `grantSpotifyProtectedMedia()` (WebLoginScreen.kt) memberi HANYA `PROTECTED_MEDIA_ID` dan HANYA untuk `https://open.spotify.com`; sisanya ditolak. Dipasang di WebChromeClient layar login dan di penyegar tersembunyi (yang sebelumnya tanpa WebChromeClient).
- Penyegar tersembunyi kini juga memakai `MOBILE_CHROME_UA` (kini `internal`), sama dengan layar login, bukan UA bawaan WebView ("; wv").
- Bila pesan yang sama masih muncul: perangkat mungkin tak punya Widevine; cek `MediaDrm.isCryptoSchemeSupported(UUID widevine)`. Rencana cadangan: cek `sp_dc` lalu ambil token lewat penyegar tersembunyi tanpa menampilkan halaman player.

## v46: UI akun ala Auralys untuk Spotify DAN YouTube Music (Connect -> login -> Connected -> Disconnect)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Acuan: rekaman layar alur Spotify di Auralys. Hanya tata letak/alur yang ditiru; semua kode ditulis sendiri.
- Baru `ui/settings/AccountConnectFlow.kt` (`ProviderAccountFlow`): belum masuk = layar **Connect** (tanda 72 dp, judul, satu kalimat, 3 keterangan, tombol Connect, peringatan tidak resmi); lalu `WebLoginScreen`; sudah masuk = layar **Connected** (baris akun + centang, tombol Disconnect merah gelap, catatan privasi) dengan konfirmasi `MvConfirmDialog`. "Sesi habis" tampil di Connected dengan tombol "Sign in again".
- `WebLoginScreen`: kepala baru (X, tanda penyedia, "Sign in to ..."), WebView mengisi sisa tinggi (`weight(1f)`), catatan gembok di bawah ("This is ...'s official page. MusicVerse never sees your password."). Berlaku untuk kedua penyedia, juga di layar Akun & sinkron. Catatan YouTube Music (Google bisa menolak) pindah ke layar Connect.
- Kartu Account di hub: kedua tombol kini membuka `ProviderAccountFlow` (parameter `onOpenProvider` menggantikan `onOpenAccounts` + `onSignIn`). Sync now / sinkron otomatis tetap di Pengaturan > Akun & sinkron.
- Belum ada: foto dan nama akun di baris Connected (Auralys menampilkannya). Butuh ambil profil (Spotify: token web; YouTube Music: cookie) dan menyimpannya; saat ini baris memakai tanda penyedia + "Connected".
- String baru (EN+ID): `account_connect_*`, `account_login_title`, `account_login_footer`. Ikon baru: `SettingsIcons.Lock`.

## v47: login berhasil, web player tampil, tapi layar tidak menutup sendiri (token tidak tertangkap)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala (tangkapan layar): setelah v45 (izin DRM) web player Spotify tampil ("Good afternoon"), tetapi layar login tetap terbuka dan tidak berubah jadi Connected.
- Dugaan: kait JS disuntik lewat `evaluateJavascript` di `onPageStarted`, yang bisa jalan SEBELUM dokumen baru ada (balapan), jadi permintaan `/api/token` pertama lolos tanpa tersadap. Muat ulang sekali setelah 8 dtk memakai suntikan yang sama. [?] belum terbukti.
- Perbaikan: `interceptSpotifyToken()` (WebLoginScreen.kt) dipanggil dari `shouldInterceptRequest` di `LoginClient` dan penyegar tersembunyi. GET `open.spotify.com/api/token` dijalankan di sana dengan header dan cookie WebView yang sama, isinya diteruskan ke validasi yang sudah ada, jawabannya dikembalikan ke halaman apa adanya. Tidak bergantung waktu JS. Bila bukan 2xx atau ada galat -> null (WebView memuat sendiri; kait JS tetap jadi cadangan).
- Risiko: permintaan lewat `HttpURLConnection` (bukan Chrome) bisa ditolak Spotify (403); itu jatuh ke jalur lama.

## v48: login sudah Connected, tapi Pustaka > Spotify menampilkan "Something went wrong"
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala (tangkapan layar): token tertangkap (v47 berhasil), tetapi daftar playlist gagal dimuat. 401/403 dipetakan ke "perlu login", jadi yang muncul ini galat lain (429? 400? 404? bukan JSON? jaringan?). Penyebab pasti BELUM diketahui. [?]
- Temuan changelog Spotify Feb 2026: `GET /playlists/{id}/tracks` dihapus, diganti `/items` (untuk app Development Mode). Kode lama masih memakai `/tracks`. Tidak jelas apakah token web-player ikut terkena. [?]
- Diagnosis: `RemoteLibraryProvider.lastErrorDetail` (kode galat saja, mis. `http_429`; tanpa isi respons/token/cookie) diisi `SpotifyRestLibraryProvider`, dibawa lewat `RemoteLibraryImporter.lastError()` dan `RemoteLibraryUi.failDetail`, dan tampil kecil di bawah pesan gagal ("Error code: ...").
- Perbaikan sementara: isi playlist/tambah lagu mencoba `/items` dulu, lalu `/tracks` bila 4xx.
- Bila kodenya `http_429` atau 4xx pada `/me/playlists`: REST `api.spotify.com/v1` kemungkinan memang tidak melayani token web-player. Jalur yang dipakai Auralys (hasil bedah APK): `api-partner.spotify.com/pathfinder/v2/query` + header `Client-Token` dari `clienttoken.spotify.com/v1/clienttoken` + `App-Platform: WebPlayer`, dengan hash persisted query (`libraryV3`, `fetchPlaylist`, `fetchLibraryTracks`) yang dibaca dari bundel JS web player saat runtime. Itu pekerjaan besar; jangan ditulis tanpa kode galat nyata.

## v49: pustaka + profil Spotify lewat API partner, ditiru dari Auralys (bedah APK 4.3.6)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.** Seluruh jalur ini tidak resmi dan bisa rusak kapan saja.
Cara kerja Auralys (dibaca dari bytecode dex, bukan dokumentasi):
- Token: WebView memuat open.spotify.com dengan cookie `sp_dc`, kait JS menyadap `/api/token` (sama seperti MusicVerse). Kepala `User-Agent` semua permintaannya = Chrome DESKTOP (Windows), bukan Android.
- Client-Token: GET open.spotify.com -> blok `<script id="appServerConfig">` (base64) -> `clientVersion`; POST `clienttoken.spotify.com/v1/clienttoken` dengan `client_data{client_version, client_id(dari respons /api/token), js_sdk_data{device_brand,device_model,os,os_version,device_id(sp_t atau UUID acak),device_type}}`; hasil `granted_token.token` + `expires_after_seconds`.
- Data: `POST api-partner.spotify.com/pathfinder/v2/query` dengan `operationName`, `variables`, `extensions.persistedQuery{version:1,sha256Hash}`; header `Authorization: Bearer`, `Client-Token`, `app-platform: WebPlayer`, `Origin`/`Referer` open.spotify.com.
- Operasi: `libraryV3` (daftar playlist; variables filters=[Playlists], textFilter="", features=[PRERELEASES,EVENTS,LIKED_SONGS,YOUR_EPISODES_V2], limit, offset, flatten=true, expandedFolders=[], includeFoldersWhenFlattening=false), `fetchPlaylist` (uri, offset, limit, enableWatchFeedEntrypoint=false), `fetchLibraryTracks` (limit, offset; "Liked Songs"), `profileAttributes` (variables kosong).
- Hash: daftar bawaan (4 operasi; hash sudah dicocokkan karakter demi karakter dengan APK) + dibaca ulang dari skrip `open.spotifycdn.com/cdn/build/web-player/*.js` lewat pola `'nama','query','<64 hex>'` bila Spotify menjawab PersistedQueryNotFound / 400 / 404.
- Profil: `data.me.profile.name` (cadangan `username`), `data.me.profile.avatar.sources[]` (url+width).
- Respons: library `data.me.libraryV3.items[].item{_uri,data{__typename,name,images.items[0].sources}}`; isi playlist `data.playlistV2.content.items[].itemV2.data{uri,name,artists.items[].profile.name,albumOfTrack{name,coverArt.sources},trackDuration.totalMilliseconds}` + `content.totalCount`; liked `data.me.library.tracks.items[].track{_uri,data}` + `totalCount`.
Yang ditulis di MusicVerse:
- `shared/.../sync/remote/SpotifyPartnerLibraryProvider.kt`: klien di atas + `SpotifyPartnerHashes` + `SpotifyProfileSource`. Gagal partner (selain 401/izin) -> jatuh ke REST lama. Buat/tambah/cari tetap lewat REST.
- `SpotifyWebToken.clientId` (kunci `c`, kompatibel mundur), dibaca dari `clientId` respons /api/token; `SpotifyTokenSource.clientId()`.
- `AccountSyncModel`: `AccountRow.name/avatarUrl`, profil dibaca di latar, disimpan di KeyValueStore (`spotify.profile.name/avatar`), dihapus saat Disconnect.
- UI: foto bulat + lencana Spotify (`ProviderAvatar`) di kartu akun dan layar Connected; "Connected as <nama>".
Belum terbukti / asumsi [?]: nilai `WEB_PLAYER_CLIENT_ID` (cadangan bila payload tak membawa clientId; TIDAK ada di APK Auralys, ditulis dari ingatan); `device_model`/`os_version` Client-Token diisi tetap ("unknown"/"14"); jalur `playlistTracks` untuk playlist orang lain; bentuk respons yang kunci cadangannya (`__typename` PseudoPlaylist dll.).

## v50: perbaikan galat kompilasi (log GitHub Actions `:shared:compileAndroidMain`)
Status: **ditulis, BELUM dikompilasi ulang.**
- `SpotifyPartnerLibraryProvider.kt:87`: KDoc memuat `web-player/*.js`; `/*` dibaca Kotlin sebagai komentar bersarang -> "Unclosed comment". Kalimat diubah.
- `SpotifyPkce.kt`: fungsi private `clientId()` bentrok dengan `SpotifyTokenSource.clientId()`; diganti nama `storedClientId()` (3 tempat).

## v51: sampul Spotify tidak lagi sering kosong (ditiru dari plugin Spotify StreamBeats/bloom-factory)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Temuan: plugin `spotify-importer` StreamBeats membaca sampul dari jalur yang sama dengan MusicVerse, tetapi punya cadangan bertingkat
  (partner -> REST -> halaman embed `open.spotify.com/embed/...` `__NEXT_DATA__`), dan lagu tanpa sampul memakai sampul induknya.
- Baru `sync/remote/CoverEnrich.kt`: `SpotifyEmbedCovers` (ambil + `parseEmbedCovers`), `fillTrackCovers` (embed -> iTunes/Deezer lewat
  `CoverFallbackResolver`, maks. 60 pencarian/playlist, 4 sekaligus), `firstTrackCover`.
- `RemoteLibraryImporter`: parameter baru `embedCovers`, `coverFallback` (bawaan null). `tracks()` untuk Spotify mengisi sampul lagu yang kosong
  SEBELUM disimpan ke Pustaka (jadi sampul ikut tersimpan). `list()` mencoba sampul playlist yang kosong lewat embed (maks. 12, 4 sekaligus).
- `RemoteLibraryModel.open`: playlist tanpa sampul memakai sampul lagu pertama yang punya sampul.
- `MusicVerseApp`: memasang `SpotifyEmbedCovers(apiHttp)` dan `coverFallback`. Uji baru: `CoverEnrichTest`.
- Batas: embed hanya untuk playlist PUBLIK (pribadi = tanpa hasil, lalu jatuh ke iTunes/Deezer); bentuk `__NEXT_DATA__` bisa berubah [?];
  daftar playlist bisa tampil beberapa detik lebih lambat karena permintaan embed.

## v52: playlist YouTube Music menampilkan lagu yang tidak ada di playlist (1 lagu jadi 8)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Dugaan akar [?] (belum dilihat di respons asli): `YoutubeMusicLibraryProvider.parseTracks` menelusuri SELURUH halaman playlist mencari
  `musicResponsiveListItemRenderer`, sehingga rak "Suggestions" (lagu rekomendasi, bukan isi playlist) ikut terambil.
- Perbaikan: bila ada `musicPlaylistShelfRenderer`/`musicPlaylistShelfContinuation`, hanya isinya yang dipakai; selain itu baris ber-
  `playlistSetVideoId` didahulukan; hasil pencarian tidak berubah. Uji baru: `YoutubeMusicSuggestionsTest`.
- Playlist yang SUDAH terlanjur diimpor dengan lagu saran tidak dibereskan otomatis; hapus lagu itu atau impor ulang.

## v53: "Liked Songs" Spotify masuk ke Lagu Disukai bawaan MusicVerse
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- `RemoteLibraryImporter.addToLibrary`: bila penyedia Spotify dan `ref.id` = "liked" (`SPOTIFY_LIKED_ID`), lagu ditambahkan ke playlist bawaan
  `my-liked` (`MY_LIKED_ID`) lewat `addTracks`, TANPA membuat playlist baru; lagu kembar dilewati (hitungan `skipped`).
- `isInLibrary` untuk Liked Songs Spotify selalu false (tombol tetap "Tambah", bisa diulang untuk menambah lagu baru); `syncExisting` mengalihkan ke jalur yang sama.
- Belum ada uji importer (tidak ada fixture repositori di test). Yang YouTube Music tidak berubah (Liked music `LM` memang tidak ditampilkan).

## v54: Kelola YouTube Music ala Auralys: nama + foto akun, tab Playlists/Albums
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Acuan (bedah APK Auralys 4.3.6 = fork Metrolist + rekaman layar): profil dari `POST music.youtube.com/youtubei/v1/account/account_menu`
  -> `activeAccountHeaderRenderer` (`accountName`, `accountPhoto`, `channelHandle`), header cookie + `SAPISIDHASH` + `X-Goog-AuthUser`.
  Tab pustaka: `FEmusic_liked_playlists` (Playlists), `FEmusic_liked_albums` (Albums), `FEmusic_library_corpus_artists` (Artists), `FEmusic_non_music_audio` (Podcasts).
- Baru: `YoutubeMusicLibraryProvider.profile()` + `parseProfile`; `listAlbums()` + `parseAlbumRefs`; buka album (`MPRE...`) lewat `playlistTracks`
  dengan `parseAlbumTracks` (sampul/artis/nama album dari kepala halaman). `RemoteLibraryProvider.supportsAlbums`/`listAlbums` (bawaan kosong).
- App: `AccountSyncModel` membaca profil Spotify DAN YouTube Music (kunci `<key>.profile.name/avatar`, dihapus saat keluar/masuk ulang);
  layar Pustaka remote punya chip Playlists/Albums untuk YouTube Music (`RemoteTab`). String EN+ID. Uji: `YoutubeMusicAccountTest`.
- BELUM: tab Artists dan Podcasts, tampilan grid, Export playlist, Make poster, Pin to speed dial. Bentuk respons `account_menu`/album [?] belum diuji di perangkat.

## v71: tulis ke Spotify lewat API partner (buat playlist REST = 429; "tautkan ke yang ada" berhasil tapi lagu tak masuk)
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan.**
- Gejala di perangkat: Export/buat playlist baru = `http_429` (REST v1 tidak melayani token web-player); Link to existing "berhasil" tapi 0 lagu masuk.
- Penyebab kedua: pencarian REST gagal diam-diam -> semua lagu dianggap "tidak ketemu" (unmatched), bukan galat. `PlaylistSyncEngine.sync` kini mengembalikan galat pencarian bila SEMUA pencarian gagal (bukan sekadar tak ketemu) dan tidak menyimpan dasar tautan.
- `SpotifyPartnerLibraryProvider`: `searchCandidates` dan `addTracks` kini lewat pathfinder dulu (`searchDesktop`, mutasi `addToPlaylist`), REST hanya cadangan; galat yang dilaporkan = galat partner. Hash kedua operasi TIDAK ada di daftar bawaan: dibaca dari bundel web player (regex kini menerima `'nama','mutation','<hash>'` selain `'query'`); daftar hash kosong = otomatis baca ulang bundel.
- **[?] Belum terbukti**: nama operasi, bentuk variabel (`playlistUri`, `uris`, `newPosition{moveType:BOTTOM_OF_PLAYLIST}`; `searchTerm`, `limit`, ...), bentuk respons (`searchV2.tracksV2.items[].item.data`, `addItemsToPlaylist.__typename`) ditulis dari ingatan, bukan dari APK. Bila "Error code" = `hash_unavailable` / `gql_error` / `search_shape` / `add_rejected`, kirim kodenya.
- **Buat playlist baru di Spotify belum punya jalur partner** (web player memakai jalur lain); sementara: buat playlist kosong di Spotify, lalu "Link to an existing playlist".

# Catatan: UI "Bagikan tautan" + layar impor + tautan masuk (24 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan/diuji (sandbox tanpa Gradle dan jaringan). Yang sudah dijalankan: fungsi web
`web-share/api/p.mjs` diuji dengan Supabase tiruan di Node (escape HTML, kode tak sah, not_found, rate_limited, galat jaringan).
Melengkapi `CATATAN-bagikan-tanpa-akun.md` (langkah 2-4 di sana).

## Yang ada sekarang
- **Tombol "Bagikan tautan"** di menu kartu playlist (tahan lama) dan menu ⋯ halaman playlist. Nonaktif bila playlist kosong.
- **Sheet bagikan** (`ShareLinkSheet`): pratinjau kipas tiga sampul + judul (gradien aksen tema), catatan (lagu berkas perangkat
  tak ikut / daftar terpotong), tombol **Buat tautan**. Tautan BARU dibuat saat tombol ditekan, bukan saat sheet dibuka (tanpa baris
  sampah di database dan tanpa memakan jatah 20 simpan/jam). Sesudah jadi: kapsul tautan + **Salin**, tiga tombol bulat
  (**Kirim…**, **WhatsApp**, **Pesan**), (tombol **Matikan tautan** sudah DIHAPUS, lihat "Pembaruan" di bawah).
- **Pil "Impor dari tautan"** di Pustaka -> sheet tempel tautan (`ImportShareAsk`; papan klip dibaca hanya saat "Tempel" ditekan).
- **Layar impor** `AppRoute.ImportShare` (`/p/<kode>`, `ImportShareScreen`): kipas sampul yang sama, 8 lagu pertama, **Simpan ke Pustaka**,
  **Putar dulu**; sesudah simpan: pesan + **Buka playlist**. Membuka tautan TIDAK menyimpan apa pun sendiri.
- **Tautan masuk**: `musicverse://p/<kode>` (RouteCodec) dan `https://musicverseid.vercel.app/p/<kode>` (`MainActivity.linkFrom` lewat
  `parseShareLink`, host dibatasi) membuka layar impor. Manifest: intent-filter https `autoVerify` untuk `/p/`.
- **Web**: `web-share/` (fungsi Vercel + README + cetakan assetlinks). `vercel.json` web belum disentuh (zip web tidak ada di arsip ini).

## Keputusan
- Beda dari kartu Spotify: pratinjau TEGAK berwarna aksen tema (bukan kartu miring di kertas), tautannya terlihat dan bisa dimatikan
  dari sheet. Tidak ada deretan kontak/aplikasi bawaan: pengiriman lewat lembar bagikan Android + dua pintasan (WhatsApp, Pesan).
- Simpan impor: `saveSourcePlaylist(sourceId = "share:<kode>")`. Tautan sama diimpor lagi = hanya menambah lagu baru; playlist ber-NAMA
  sama yang sudah ada digabung (aturan anti-kembar yang sama dengan impor Spotify). `refreshSourceOf` menolak sumber `share:`
  (bukan ID Spotify), jadi tidak muncul "Segarkan dari Spotify" yang menyesatkan.
- Membuka sheet bagikan dua kali untuk playlist yang sama membuat tautan BARU (token kelola lama tetap tersimpan). Daftar "tautan yang
  pernah kubagikan" untuk mengelola yang lama BELUM ada (`ShareReceiptStore` hanya mencatat kode, token, judul; tidak menyimpan id playlist).

## Berkas
Baru (androidApp/.../ui/library): `ShareLinkModel`, `ShareLinkSheet`, `ShareLinkIcons`, `ShareLinkIntents`, `ImportShareModel`,
`ImportShareScreen`, `ImportShareAsk`. Baru: `web-share/*`.
Diubah: `shared/.../navigation/{AppRoute,RouteCodec,NavState}.kt` (+ tes `RouteCodecTest`), `PlaylistCardMenu`, `MyPlaylistScreen`,
`LibraryScreen` (`LibraryActions.shareLinks`, pil impor), `AppRoot` (rute + model), `MusicVerseApp` (`shareLinkModel`, `importShareModel`),
`MainActivity`, `AndroidManifest.xml`, `ShellLabels`, `values/strings.xml` dan `values-in/strings.xml` (awalan `sharelink_`, `shareimport_`).

## Uji
`./gradlew :shared:allTests :androidApp:assembleDebug`. Lalu di perangkat: (1) menu playlist > Bagikan tautan > Buat tautan > Salin/Kirim,
(2) buka tautan dari HP lain / `adb shell am start -a android.intent.action.VIEW -d "musicverse://p/<kode>"`, (3) Simpan ke Pustaka dua kali
(tidak boleh kembar), (4) Matikan tautan lalu buka lagi (harus "tidak berlaku"), (5) mode pesawat (galat jaringan + Coba lagi).
Periksa visual: geometri ikon baru (Link, Send, Message, Mail, Clipboard) belum dilihat; kipas sampul di tema terang dan font besar.

## Belum / berikutnya
- Jalankan SQL `anon-share-schema.sql`, deploy web, isi `assetlinks.json` (lihat `web-share/README.md`).
- "Tautan yang kubagikan" (kelola/matikan yang lama), perbarui isi tautan dari playlist (`ShareService.update` sudah ada, belum ada tombolnya).
- Kode awalan `u` (akun) di layar impor dan web.

## Pembaruan (24 Nov 2026, sore): kelola tautan + perbarui isi (belum dikompilasi/diuji, sama seperti di atas)
- **Tautan yang kubagikan**: pil baru di Pustaka (di bawah "Impor dari tautan") membuka `MySharesSheet`: semua tautan dari perangkat ini,
  terbaru di depan (judul, tanggal, kapsul tautan + Salin, **Matikan** dengan konfirmasi). Tautan yang server jawab forbidden/not_found
  dibuang dari daftar (tak ada gunanya disimpan).
- **Perbarui isi tautan**: bila playlist itu sudah pernah dibagikan, sheet bagikan menampilkan tautan lamanya + tombol **Perbarui isi tautan**
  (`ShareService.update`, alamat sama, isi = daftar lagu saat ini). Tombol bawah berubah jadi **Buat tautan baru**.
- `ShareRecord` punya `playlistId` (baru; kunci JSON `pid`, opsional). Catatan lama tanpa `pid` tetap terbaca, tetapi tidak bisa
  diperbarui dari playlist (tetap muncul di daftar "Tautan yang kubagikan" dan bisa dimatikan).
- `ShareService.share(playlist, playlistId)`, `records()`, `recordFor(playlistId)`; `update` ikut membuang catatan bila tautan sudah mati
  dan menyegarkan judul bila playlist diganti nama.
- Berkas diubah: `ShareReceiptStore`, `ShareService` (+ `ShareServiceTest`, 6 tes baru), `ShareLinkModel` (`open(..., playlistId)`,
  `updateExisting`, `mine/loadMine/revokeMine`), `ShareLinkSheet` (+ `MySharesSheet`), `LibraryScreen`, `PlaylistCardMenu`, `MyPlaylistScreen`,
  strings EN + ID (awalan `sharelink_mine_*`, `sharelink_update*`, `sharelink_existing`, `sharelink_gone`, `sharelink_create_new`).
- Halaman web `/p/<kode>` sudah dipasang di zip web (`api/p.mjs`, `vercel.json`, `public/.well-known/assetlinks.json`); `web-share/` di sini
  tinggal salinan acuan.

## Masih tersisa (butuh kamu / perangkat)
1. Kompilasi + tes: `./gradlew :shared:allTests :androidApp:assembleDebug`.
2. Jalankan `docs/supabase/anon-share-schema.sql` di Supabase; isi env `SUPABASE_SHARE_URL`, `SUPABASE_SHARE_KEY` di Vercel; redeploy web.
3. Isi SHA-256 sertifikat penanda tangan APK di `assetlinks.json` (web).
4. Kode awalan `u` (mode akun) menunggu akun MusicVerse.

## Revisi (24 Nov 2026, sore): daftar dan tombol perbarui DIHAPUS
- Dihapus: pil/sheet "Tautan yang kubagikan" dan tombol "Perbarui isi tautan" (beserta string-nya).
- Gantinya OTOMATIS: membuka sheet bagikan untuk playlist yang sudah pernah dibagikan dari perangkat ini langsung memperbarui isi tautan lama
  (alamat sama) dan menampilkannya siap salin/kirim (fase `Updating` -> `Ready`). Mau tautan baru = Matikan dulu, lalu Buat tautan.
  Jaringan gagal: tautan lama tetap tampil + pesan galat. Tautan lama sudah mati: catatan dibuang, kembali ke "Buat tautan" + pesan.
- Tetap ada: `ShareRecord.playlistId`, `ShareService.recordFor/linkOf/update` (+ tes).

## Revisi (24 Nov 2026, sore 2): masa berlaku 30 hari + tautan baru otomatis
- **Database** (`anon-share-schema.sql`, jalankan ULANG di SQL Editor; idempoten): kolom `expires_at` (bawaan now()+30 hari; tabel lama ikut ditambah kolomnya).
  Tautan hidup 30 hari sejak dibuat atau terakhir DIPERBARUI pemilik; dibaca penerima tidak memperpanjang. Lewat batas = `not_found` (web: "Tautan tidak berlaku").
  `update_shared_playlist` memperpanjang 30 hari lagi; tautan kedaluwarsa dihapus lalu dijawab `forbidden`. Pembersihan malas di `save_shared_playlist`
  (5% panggilan membuang baris kedaluwarsa > 1 hari); pg_cron opsional. Belum dijalankan di Postgres (sandbox tanpa psql).
- **App**: membuka sheet bagikan playlist yang pernah dibagikan = tautan lama diperbarui otomatis (jadi diperpanjang 30 hari). Bila tautan lama sudah mati/kedaluwarsa,
  tautan BARU dibuat otomatis dan langsung tampil siap salin (+ pesan "dibuatkan yang baru"). Gagal membuat = kembali ke tombol "Buat tautan" + galat.
- Catatan di sheet menyebut "Tautan berlaku 30 hari; membuka lagi memperpanjangnya".
- Konsekuensi: tautan yang tidak pernah dibuka ulang oleh pemiliknya mati setelah 30 hari (penerima yang sudah Simpan ke Pustaka tidak terpengaruh).

## Revisi (24 Nov 2026, malam): pesan galat jelas + bagikan LAGU lewat tautan (belum dikompilasi/diuji)
- **Pesan galat dipilah.** Dulu semua galat non-server = "Tidak bisa menghubungi server", termasuk saat SQL belum dijalankan (HTTP 404)
  atau kunci ditolak (401/403). Sekarang `shared/share/ShareBackend.kt` punya `ShareFailure` + `MvError.toShareFailure()`
  (Offline, Timeout, ServerNotReady=404, KeyRejected=401/403, ServerDown=5xx, BadReply, Unknown), dites di `ShareFailureTest`.
  `ShareLinkError` dan `ImportShareError` ikut punya kasus baru; teks EN + ID (`sharelink_err_*`, `shareimport_err_*`) menyebut
  penyebab dan apa yang harus dilakukan. Layar impor hanya menampilkan "Coba lagi" untuk galat yang memang bisa membaik (offline,
  lambat, server error, rate limit).
- **Bagikan lagu = tautan berisi satu lagu** (tanpa ubah database/web). `ShareLinkModel.openSong(track)` memakai kunci catatan
  `song:<id>` sehingga lagu yang sama memakai ulang tautannya (diperbarui otomatis, diperpanjang 30 hari). Sheet yang sama dengan
  playlist, tetapi: satu sampul tegak, artis di bawah judul, catatan khusus lagu, pesan kirim "Dengarkan “judul” oleh artis…",
  tombol bulat ke-4 **Kartu** (kartu gambar lama `shareNowPlayingCard`, tidak dibuang). Lagu berkas perangkat (`local:`) tidak bisa
  dibagikan (entri menu abu-abu + catatan di sheet).
- **Entri "Bagikan tautan lagu"** ada di: menu ⋯ pemutar penuh (menggantikan "Bagikan kartu lagu"; tombol Bagikan di pemutar penuh
  juga membuka sheet ini), menu lagu Cari, menu lagu umum (Beranda/Pustaka/Rekap), dan menu lagu detail Playlist saya
  (`ShareSongAction`, parameter `shareSong` di `rememberSearchTrackMenu` / `rememberTrackMenu` / `SearchActions` / `MyPlaylistActions`).
  BELUM: menu lagu Riwayat (`HistoryMenuContent`) dan Unduhan (`DownloadRowMenu`).
- **Layar impor** untuk tautan berisi satu lagu: tombol utama "Putar lagu", "Simpan ke Pustaka" jadi tombol kedua.
- Berkas: baru `ui/library/ShareSongAction.kt`, `ShareFailureTest.kt`; diubah `ShareBackend.kt`, `ShareLinkModel/Sheet/Icons`,
  `ImportShareModel/Screen`, `TrackMenu`, `SearchTrackMenu`, `SearchScreen`, `MyPlaylistScreen`, `AppRoot`, strings EN + ID
  (`menu_share_song*`, `sharelink_song_*`, `sharelink_card`, `shareimport_*_song`, `sharelink_err_*`).
- Uji di perangkat: (1) mode pesawat > Buat tautan (harus "Tidak ada koneksi internet"); (2) data hidup tetapi SQL belum dijalankan
  (harus "Server tautan belum disiapkan"); (3) menu ⋯ pemutar > Bagikan lagu > Buat tautan > Salin/Kirim/Kartu; (4) buka tautan lagu
  di HP lain (tombol "Putar lagu"); (5) lagu berkas perangkat (entri abu-abu).

## Pembaruan (24 Nov 2026): tanpa tombol "Matikan tautan", hapus playlist = hapus data bagikan
- Tombol **Matikan tautan** + konfirmasinya dihapus dari sheet bagikan (`ShareLinkSheet`, `ShareLinkModel.revoke`, string `sharelink_revoke*`).
- **Hapus playlist = data di database ikut terhapus.** `ShareCleanupPlaylists` (pembungkus `UserPlaylistRepository`) memanggil
  `ShareService.removeForPlaylists(ids)` untuk setiap playlist yang benar-benar terhapus (kartu, mode pilih, halaman playlist, cari).
  Itu memakai `revoke_shared_playlist` di Supabase (menghapus baris `shared_playlists`; token kelola ada di perangkat). Tautan lagu (`song:`) tidak ikut.
- Gagal (offline/server mati): catatan tetap ada; `ShareService.sweepOrphans(idPlaylistYangAda)` jalan 20 detik setelah app dibuka dan
  menghapus tautan yatim (playlist asalnya sudah tidak ada). Daftar kosong = tidak berbuat apa-apa (pengaman).
- Catatan: "Urungkan" hapus mengembalikan playlist tapi tautan lamanya sudah mati; membagikan lagi otomatis membuat tautan baru.
- Penerima yang membuka tautan mati/kedaluwarsa melihat kartu kosong (ikon musik) berisi "Playlist ini sudah tidak ada atau tautannya
  sudah kedaluwarsa." (bukan lagi teks merah "pengirim mematikannya"). Galat jaringan/server tetap teks merah + Coba lagi.
- Tidak ada perubahan SQL: `revoke_shared_playlist` sudah menghapus baris.

## Pembaruan (27 Nov 2026): tombol "Matikan tautan" dikembalikan
- `ShareLinkSheet`: saat tautan sudah jadi (fase Ready) ada tombol merah "Matikan tautan"; ketuk = konfirmasi (Batal / Matikan).
- `ShareLinkModel`: `askRevoke()`, `cancelRevoke()`, `revoke()` (memanggil `ShareService.revoke`; sukses atau tautan sudah tidak ada =
  sheet kembali ke "Buat tautan" + catatan; gagal = galat, tautan tetap). Status baru di `ShareLinkUi`: `confirmRevoke`, `revoking`, `revoked`.
- String `sharelink_revoke*` (EN + ID). Hapus playlist tetap otomatis mencabut tautannya seperti sebelumnya.
- Belum dikompilasi.

## Pembaruan (27 Nov 2026): kartu gambar untuk PLAYLIST (desain sama dengan kartu lagu)
- Tombol "Kartu" yang sudah ada di sheet bagikan sekarang tampil juga untuk playlist (bukan tombol baru; tile yang sama dengan lagu).
- `ui/player/ShareCard.kt`: penggambaran dijadikan generik (`shareCardImage`/`renderCard` menerima judul, baris kecil, seed warna,
  sampul). `shareNowPlayingCard` (lagu) dan `sharePlaylistCard` (baru) memakai desain yang sama; beda hanya isi + label ("PLAYLIST").
- Latar/sampul kartu playlist = sampul pertama dari lagunya (https); tanpa sampul = gradien cadangan seperti kartu lagu.
- `ui/library/PlaylistShareCard.kt` (baru): `rememberPlaylistCardAction(model)`; dipasang di `PlaylistCardMenu` dan `MyPlaylistScreen`.
- String: `share_card_label_playlist`, `share_card_chooser_playlist`, `share_card_songs` (EN + ID). Belum dikompilasi.

## Pembaruan (27 Nov 2026): pratinjau sheet = poster langsung (tanpa tombol Kartu)
- Kartu pratinjau di atas sheet bagikan (lagu DAN playlist) sekarang langsung berupa poster 9:16 yang sama dengan yang dikirim
  (`SharePosterPreview`, memakai `buildCardBitmap`). Tile "Kartu" dihapus; `onCard` dibuang dari `ShareLinkSheet`, AppRoot, PlaylistCardMenu, MyPlaylistScreen.
- Ketuk poster = bagikan gambar lewat menu bagikan HP (+ simpan ke Galeri); ada teks petunjuk kecil di bawahnya.
- Poster gagal dibuat = kembali ke kipas sampul lama (`CoverFan`). `PlaylistShareCard.kt` dihapus. Belum dikompilasi.

## Pembaruan (27 Nov 2026): tanpa simpan otomatis, poster ikut tautan
- Poster tidak lagi otomatis disimpan ke Galeri (`shareCardImage`). Ketuk poster = menu bagikan HP, gambar + keterangan (pesan + tautan,
  bila tautan sudah dibuat) lewat `EXTRA_TEXT`.
- Tautan yang ditempel muncul sebagai poster lewat pratinjau web: folder baru `web-share/` (Vercel: `/p/<kode>` dengan tag og:* dan
  `/api/og` yang menggambar poster 1200x630 dari data tautan). Harus dipasang di proyek Vercel; lihat `web-share/README.md`.
  Aplikasi tidak bisa membuat tautan tampil sebagai gambar sendiri: pratinjau dibuat aplikasi penerima dari halaman webnya.

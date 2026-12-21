# Rencana lengkap: akun MusicVerse (Supabase), sinkron pustaka, tautan bagikan, web, dan fitur yang ditunda (23 Nov 2026)

Status: **HANYA RENCANA. Belum ada kode untuk bagian akun/Supabase/bagikan.** Semua hasil diskusi, keputusan akhir belum dikunci.
Satu-satunya kode yang sudah ditulis di sesi ini: Cast (lihat bagian 1), itu pun belum dikompilasi/dites.

---------------------------------------------------------------------------------------------------

## 1. Sudah dikerjakan di sesi ini: Cast/DLNA (kode ada, BELUM dikompilasi/dites)
- Pilihan perangkat **disimpan** (`mv2:cast-device:v1`) dan dipulihkan saat app dibuka; "Kembali ke ponsel ini" menghapusnya.
  Jatuh-balik otomatis (perangkat mati) tidak menghapus pilihan.
- **Tombol Cast di pemutar penuh** (baris alat, aksen bila aktif) membuka sheet: cari otomatis, daftar perangkat (centang = aktif),
  "Kembali ke ponsel ini", "Cari perangkat".
- Berkas: `shared/.../cast/SavedRenderer.kt` (+ `SavedRendererTest.kt`), `CastSettingsModel.kt`, `PlaybackHost.kt`,
  `PlayerSheets.kt` (`castDevice()`), `FullPlayer.kt`, `PlayerIcons.kt` (ikon Cast, geometri belum dilihat), string `cast_sheet_status`.
- Detail: `CATATAN-putar-di-perangkat-lain.md` ("Pembaruan"). Uji: `./gradlew :shared:allTests :androidApp:assembleDebug`, lalu TV/speaker DLNA sungguhan.

---------------------------------------------------------------------------------------------------

## 2. Rencana: akun MusicVerse + sinkron pustaka (Supabase)

### Tujuan
Akun **opsional** (email, username, password) supaya pustaka tersinkron antar-perangkat dan playlist bisa dibagikan lewat tautan.
Aplikasi tetap **dipakai penuh tanpa login**; login hanya membuka sinkron dan bagikan.

### Keputusan sementara
- **Supabase Auth** untuk email + password. Jangan buat sistem password sendiri. Username = kolom unik di tabel profil
  (login pakai email; pencarian username lewat fungsi bila perlu).
- Semua tabel punya `user_id` dan **RLS** (`user_id = auth.uid()`). Kunci publik (anon) boleh ada di app/web; kunci **service JANGAN**.
- **Login pertama pada pengguna lama** (sudah punya data lokal): unggah di latar belakang + layar progres ("Menyinkronkan..."),
  app tetap bisa dipakai. Data **digabung (union)** dengan cloud, tidak menimpa. Kirim bertahap (batch) agar tidak membebani jaringan.
- Mulai **hanya menambah** (sejalan dengan `PlaylistSyncEngine` yang hanya menambah lagu). Penghapusan lintas perangkat butuh penanda
  "dihapus" (tombstone) + `updated_at`; ditunda ke tahap berikutnya.
- Data yang disinkron (usul): **playlist, Lagu Disukai, artis diikuti**. Riwayat dengar, rekap, pengaturan: ditunda (pribadi dan besar).
- Data lagu yang disimpan seminimal mungkin: ID sumber + judul + artis (+ durasi/sampul bila perlu), bukan berkas audio.

### Sketsa skema (BELUM ditulis/diuji; hanya gambaran)
- `profiles(user_id pk -> auth.users, username unique, created_at)`
- `playlists(id, user_id, name, updated_at, deleted_at null)` + `playlist_tracks(playlist_id, position, track_key, title, artist, ...)`
- `liked_tracks(user_id, track_key, title, artist, added_at)`, `followed_artists(user_id, artist_key, name, added_at)`
- `shared_playlists(code pk, owner_id null, title, tracks jsonb, created_at)`; akses HANYA lewat fungsi (simpan / ambil per kode),
  tabel dikunci RLS; batas ukuran dan jumlah lagu di database; kode acak 8-10 karakter.
- Aturan emas: semua RLS diuji dengan akun berbeda sebelum dipakai (A tidak boleh melihat/ubah data B).

### Urutan kerja (usul)
1. **Login**: daftar, masuk, keluar, reset password, profil (username). Layar di app + halaman email di web.
2. **Sinkron playlist + Lagu Disukai** (hanya menambah), termasuk gabung data lokal saat login pertama.
3. **Tautan bagikan playlist** (bagian 3) memakai Supabase yang sama.
4. Data lain bila perlu (artis diikuti dulu, riwayat belakangan); penghapusan lintas perangkat (tombstone).

### Perlu disiapkan / diputuskan
- Buat proyek Supabase; saya tulis SQL skema + RLS; app butuh **URL proyek + kunci publik** (bukan kunci service).
- **SMTP sendiri** (Resend/Brevo dll.) untuk email verifikasi dan reset password: pengirim bawaan Supabase sangat dibatasi jumlahnya. **[cek batas terbaru]**
- **Hapus akun di dalam app** + kebijakan privasi yang menyebut data akun (wajib bila dirilis di Play Store). **[cek aturan terbaru]**
- Proyek gratis Supabase bisa **dijeda bila lama tidak dipakai**; tautan bagikan ikut mati. Pertimbangkan paket berbayar. **[cek aturan terbaru]**
- Tanpa pembatasan, penyimpanan terbuka bisa disalahgunakan: batas ukuran, jumlah, dan frekuensi (rate limit) dari awal.
- Privasi: jangan simpan lebih dari yang perlu; riwayat dengar itu data pribadi.
- Sinkron akun ini BERBEDA dari sinkron Spotify/YouTube/Apple (`CATATAN-sinkron-akun*.md`); jangan dicampur istilahnya di UI.

---------------------------------------------------------------------------------------------------

## 3. Rencana: tautan bagikan playlist

Saat ini: app bisa MEMBUKA tautan playlist Spotify dari kolom cari; "Bagikan" hanya membuat gambar kartu. Belum ada tautan untuk playlist buatan sendiri.

### Pilihan yang dipertimbangkan
1. **Tautan berisi data (tanpa server)**: playlist dipadatkan ke dalam tautan (ID lagu + judul + artis). Tanpa server, tapi tautan panjang,
   `musicverse://` sering tidak bisa diklik di chat, dan isinya salinan statis.
2. **Tautan pendek lewat server/database** (`https://<domain>/p/<kode>`): rapi, bisa diperbarui, butuh penyimpanan. **Dipilih: Supabase.**
3. Playlist yang sudah tertaut ke Spotify lewat sinkron: cukup bagikan tautan Spotify-nya.

### Alur yang direncanakan
- Menu kartu playlist > **Bagikan tautan**: app menyimpan playlist ke `shared_playlists`, mendapat kode, membuka lembar bagikan Android.
- Penerima membuka `https://<domain>/p/<kode>`: halaman web menampilkan judul + jumlah lagu + tombol **Buka di MusicVerse**
  (`musicverse://p/<kode>`); bila app belum terpasang, cadangan unduh APK.
- Di app: **Impor dari tautan** (Pustaka, atau otomatis saat tautan dibuka) > "Simpan sebagai playlist" (memakai pencegah playlist kembar yang sudah ada).
- Tanpa login pun bisa membagikan (kode acak, tanpa daftar publik); login hanya untuk mengelola/menghapus yang sudah dibagikan.
- Android App Links (tautan https membuka app langsung): butuh `assetlinks.json` di web + SHA-256 sertifikat app + intent-filter `autoVerify`
  di manifest native (saat ini manifest hanya punya skema `musicverse://`).

---------------------------------------------------------------------------------------------------

## 4. Web (diputuskan: DIPISAH dari app native)
- Zip web: `musicverse-web-0.5.54.7` (React + Vite + Capacitor lama, dideploy ke **Vercel**, wilayah sin1, ada `api/proxy.js`).
  Sejak 0.5.14 web hanya landing unduh APK + `/privacy` + `/terms`; alamat lain dialihkan ke `/`.
- Dideploy terpisah dari app Kotlin. Yang dibagi hanya **kesepakatan**: skema `musicverse://`, tautan `/p/<kode>`, alamat Supabase.
  Bila satu repo: folder `web/`, Root Directory Vercel = `web/`.
- Rencana isi web: `/p/:kode` (halaman bagikan), halaman email akun ("Email terverifikasi", "Atur password baru", "Hapus akun"),
  `/privacy` dan `/terms` (isi disesuaikan dengan fitur akun/sinkron di `src/legal/content.ts`).
- Catatan teknis: `/my/:id` sudah dialihkan di `vercel.json` (jangan dipakai); rewrite catch-all sudah ada; `VITE_DISTRIBUTION_PAUSED`
  masih bawaan `true` (jangan sampai halaman bagikan ikut terkena pengumuman jeda); `SiteApp.tsx` baru punya rute `/`, `/privacy`, `/terms`.
- Domain tetap belum diketahui/ditentukan (`*.vercel.app` bisa, domain sendiri lebih awet; wajib tetap untuk App Links dan tautan email).
- Nanti (belum): pangkas sisa kode APK lama di `src/` menjadi situs kecil.

---------------------------------------------------------------------------------------------------

## 5. Ditunda / ditolak (dengan alasan)

### Listen Together (ditunda)
- Metrolist memakai WebSocket (`wss://.../ws`); protokol ~400 baris (`Protocol.kt`: buat/gabung room, persetujuan gabung, putar/jeda/geser,
  ping jam, antrean saran, kick, pindah host), manager klien ~2.600 baris. Server TIDAK ada di repo Metrolist (alamat bawaan di tesnya:
  server pihak ketiga); URL server bisa diganti di pengaturan.
- **Lisensi: Metrolist GPL-3.0.** Catatan proyek bilang kode ditulis sendiri tanpa menyalin dari Metrolist. Menyalin/mengadaptasi kodenya
  = MusicVerse ikut wajib GPL-3.0. Bila dikerjakan: tulis protokol sendiri dari nol.
- Pilihan server bila nanti jadi: **Cloudflare Workers + Durable Objects** (satu room = satu objek; tanpa rawat server; `wss` otomatis),
  atau VPS kecil (Node + `ws` + Caddy), atau **Supabase Realtime (Broadcast)** (pondasi sudah ada bila Supabase dipakai). Hindari hosting
  gratis yang "tidur" (koneksi pertama lambat, WebSocket putus).
- Versi minimal bila jadi: buat room, gabung pakai kode, host kirim lagu+posisi+putar/jeda; persetujuan gabung/antrean saran/pindah host menyusul.

### Pemilih akun Google bawaan HP untuk sinkron (ditunda)
- Tiga layanan sinkron: Spotify, YouTube Music, Apple Music (Apple tanpa login Google).
- **Tidak bisa** untuk jalur sekarang: Credential Manager / "Sign in with Google" hanya memberi token untuk app sendiri, bukan cookie YouTube
  Music atau sesi Spotify; tombol Google di Spotify bagian dari halaman Spotify; pemilih akun Google di WebView hanya menampilkan akun yang
  pernah login di WebView itu; Google sering menolak login lewat WebView ("browser tidak aman"); trik `AccountManager` "weblogin" sudah dibatasi.
- Satu-satunya jalur resmi: Google Sign-In + **YouTube Data API** (playlist/disukai saja), butuh proyek Google Cloud + OAuth client + SHA-1,
  kuota terbatas (menambah lagu mahal), izin sensitif perlu verifikasi (sebelumnya maks. 100 akun uji), dependensi baru (berkas kunci Gradle
  ditulis ulang). Bisa jadi jalur kedua YouTube Music di samping cookie. Ditunda.

### Cast Google (tetap tidak dikerjakan)
Butuh `play-services-cast-framework` + Chromecast untuk uji. Hanya DLNA/UPnP yang ada.

---------------------------------------------------------------------------------------------------

## 6. Daftar cek sebelum mulai kerja akun
- [ ] Putuskan domain web (dan App Links bila mau).
- [ ] Buat proyek Supabase; catat URL + kunci publik; cek batas email, jeda proyek gratis, harga terbaru.
- [ ] Siapkan SMTP (Resend/Brevo) untuk email verifikasi/reset.
- [ ] Putuskan data yang disinkron tahap 2 (usul: playlist, Lagu Disukai, artis diikuti).
- [ ] Rencanakan hapus akun + perbarui kebijakan privasi/ketentuan.
- [ ] Kompilasi dan uji dulu perubahan Cast (dan tiga fitur lain yang masih "belum dites") agar fondasi stabil.

## 7. Urutan keseluruhan yang disarankan
Font kustom (sudah ditulis, uji) > Cast/DLNA (ditulis, uji di perangkat) > akun + sinkron + bagikan (Supabase) > Listen Together (terakhir, kalau
benar-benar mau) > jalur resmi YouTube lewat Google (opsional).

---------------------------------------------------------------------------------------------------

## 8. CI tanda tangan APK native (23 Nov 2026, BELUM dijalankan)
- Secret repo yang sudah ada (cukup): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `RELEASES_TOKEN`.
  Opsional: `ANDROID_KEY_PASSWORD` (hanya bila password kunci beda dari password keystore), variabel `RELEASE_REPO` (bawaan `zaxeonking/musicverse`).
- Baru: `.github/workflows/apk.yml` (app Kotlin; build `:androidApp:assembleRelease`, zipalign + apksigner, rilis ke repo rilis) dan berkas `VERSION`
  (6.0.0). `androidApp/build.gradle.kts` membaca `-PMV_VERSION_NAME` / `-PMV_VERSION_CODE` (lokal tetap 0.0.1 / 1).
- **versionCode**: native tadinya 1; legacy 0.5.54.7 = 505407. Android menolak "turun versi", jadi VERSION native harus > 0.5.54.7 dan kuncinya SAMA dengan legacy
  (applicationId sama `com.musicverse.app`) agar bisa menimpa APK legacy. Versi ditetapkan 6.0.0 (versionCode 6000000) sesuai permintaan.
- Arsip tidak membawa `gradlew`; workflow memakai `gradle/actions/setup-gradle` dengan versi dari `gradle-wrapper.properties` (9.3.1; kecocokan AGP 9.1.0 belum diverifikasi).
- Bila repo GitHub-mu sudah punya workflow native sendiri, bandingkan dulu: berkas ini hanya dasar.

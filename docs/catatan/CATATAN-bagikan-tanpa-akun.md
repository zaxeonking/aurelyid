# Catatan: Bagikan playlist lewat tautan, mode TANPA AKUN (24 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan/diuji (sandbox tanpa Gradle dan jaringan). SQL belum dijalankan di Supabase.
Tahap ini = fondasi (database + logika + klien). BELUM ada: tombol "Bagikan tautan" di menu playlist, layar "Impor dari tautan",
penanganan tautan `musicverse://p/<kode>` (rute + intent-filter), halaman web `/p/<kode>` di Vercel, dan mode akun.

## Rancangan
- SATU tombol bagikan; logikanya dua mode (`ShareService`): login = database login, belum login = database tanpa akun.
  Akun MusicVerse belum ada, jadi `isLoggedIn = { false }` dan database login `null` (tombol tidak perlu berubah nanti).
- Awalan kode = mode: `a` tanpa akun, `u` login. Penerima memilih database dari awalan, tanpa login. Tautan lama tetap
  terbuka walau pembuat login/keluar. Kode 10 karakter (awalan + 9 dari 31 huruf/angka tanpa i, l, o, 0, 1).
- Tautan: `https://musicverseid.vercel.app/p/<kode>` dan `musicverse://p/<kode>` (`ShareCode.kt`, `parseShareLink`).
- Token kelola: dibuat server saat simpan, dikirim SEKALI, di database hanya hash SHA-256. Disimpan di perangkat pembuat
  (`ShareReceiptStore`, kunci `mv2:shareReceipts:v1`, TIDAK ikut Cadangan supaya token tidak bocor lewat berkas cadangan).
  Dipakai untuk memperbarui/mencabut tautan sendiri (`ShareService.update/revoke`). Pulihkan cadangan = tautan lama tak bisa
  dikelola lagi (tetap bisa dibuka).

## Keamanan database (docs/supabase/anon-share-schema.sql)
- Tabel dikunci: RLS aktif, TANPA policy, hak tabel dicabut dari anon/authenticated. Jalan masuk hanya 4 fungsi RPC:
  `save_shared_playlist`, `get_shared_playlist`, `update_shared_playlist`, `revoke_shared_playlist`.
- Batas di server (penentu akhir): judul 1-60, lagu 1-1000, isi maks. 400.000 karakter. Laju per IP per jam: simpan 20,
  baca 600, kelola 60 (IP dari header `x-forwarded-for`; hanya dasar, bukan perlindungan sempurna dari penyalahgunaan).
- Semua fungsi menjawab HTTP 200 dengan `{"ok":...}` agar aplikasi bisa membedakan rate_limited/not_found/forbidden/dst.
- Aplikasi hanya memakai kunci PUBLIK (`sb_publishable_...`) lewat header `apikey` saja (bukan `Authorization`: kunci publik
  bukan JWT). Build menolak kunci rahasia/service_role (`androidApp/build.gradle.kts`).
- Opsional di akhir SQL: pembersihan tautan yang tak dibaca 1 tahun (pg_cron). Proyek gratis Supabase bisa dijeda bila lama
  tidak dipakai; tautan ikut mati selama dijeda.

## Cara memasang database
Supabase (proyek tanpa akun) > SQL Editor > tempel isi `docs/supabase/anon-share-schema.sql` > Run (aman diulang).
URL + kunci publik sudah di `gradle.properties` (`SUPABASE_SHARE_URL`, `SUPABASE_SHARE_KEY`); bisa ditimpa lewat -P/lingkungan.

## Berkas
Baru: `docs/supabase/anon-share-schema.sql`; `shared/.../share/` (`ShareCode`, `SharedPlaylist`, `ShareBackend`,
`ShareReceiptStore`, `ShareService`); `shared/.../data/remote/SupabaseShareBackend.kt`; tes `ShareCodeTest`,
`SharedPlaylistTest`, `ShareServiceTest`.
Diubah: `gradle.properties`, `androidApp/build.gradle.kts` (BuildConfig), `MusicVerseApp.kt` (`shareService`).
Lagu berkas perangkat (`local:`) tidak ikut dibagikan (dihitung di `skippedLocal`).

## Uji
`./gradlew :shared:allTests :androidApp:assembleDebug`. Lalu uji SQL dari sisi klien: simpan, ambil, perbarui/cabut dengan token
benar dan salah, serta lewat batas laju.

## Langkah berikutnya (usul)
1. Jalankan SQL, build, dan tes. 2. Tombol "Bagikan tautan" di menu kartu playlist + lembar bagikan Android.
3. Rute `p/<kode>` di `RouteCodec` + intent-filter `musicverse://p` + layar impor (pakai pencegah playlist kembar).
4. Halaman web `/p/<kode>` di Vercel (judul, jumlah lagu, tombol Buka di MusicVerse, cadangan unduh APK).

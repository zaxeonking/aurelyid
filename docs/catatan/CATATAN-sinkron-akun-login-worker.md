# Layar login Compose + sinkron periodik (lanjutan `CATATAN-sinkron-akun.md`)

Status: **kode ditulis, BELUM dikompilasi dan BELUM dijalankan** (sandbox tanpa Gradle/Kotlin/Android SDK).
Urutan yang disarankan: `./gradlew :shared:testAndroidHostTest :shared:allTests`, lalu build `preview`, lalu uji di perangkat.

## Yang baru
| Bagian | Berkas |
|---|---|
| Layar **Pengaturan > Akun & sinkron** (rute `/settings/accounts`, tautan dalam `musicverse://settings/accounts`) | `ui/settings/AccountSyncScreen.kt`, `AccountSyncModel.kt` |
| Layar login WebView (Compose `AndroidView`) | `ui/settings/WebLoginScreen.kt` |
| Spotify **resmi**: PKCE dengan Client ID milik pengguna | `shared/.../sync/remote/SpotifyPkce.kt` (+ `AndroidPkceCrypto` di `AndroidSyncHelpers.kt`) |
| Mesin "sinkron semua tautan" (dipakai tombol dan Worker) | `shared/.../sync/SyncCoordinator.kt` |
| Pengaturan periodik + jejak status | `shared/.../sync/SyncPrefs.kt` |
| Worker + penjadwal | `app/sync/SyncWorker.kt`, `SyncWorkScheduler.kt` |
| `ApiHttp.postForm` (penukaran token OAuth) | `ApiHttp.kt` |
| Migrasi DB `remote_link` untuk instalasi lama | `db/1.sqm` |
| Backup: kecualikan sesi login | `res/xml/backup_rules.xml`, `data_extraction_rules.xml`, manifest |
| Rute/label/hub/AppRoot/MusicVerseApp, string EN+ID | diedit |
| Tes | `SpotifyPkceTest`, `SyncCoordinatorTest` (+`SyncPrefsTest`), `SchemaVersionTest` |

## Cara kerja
- **Spotify:** pengguna mengisi Client ID sendiri (Redirect URI `musicverse://spotify-callback` didaftarkan di dashboard
  Spotify). Layar memuat alamat otorisasi PKCE di WebView; pengalihan ke redirect DICEGAT di `shouldOverrideUrlLoading`
  (tidak pernah keluar ke sistem), `state` dicek, kode ditukar token lewat `SpotifyPkceTokenSource.exchange`. Token disimpan
  sebagai satu string JSON di `AccountSessionStore` (AES-GCM Keystore), disegarkan otomatis; refresh dicabut (HTTP 400) =
  sesi dihapus + "Masuk lagi". Izin yang diminta hanya baca/ubah playlist. Cookie `sp_dc` TIDAK dipakai.
- **YouTube Music:** login Google di WebView; setelah `music.youtube.com` selesai dimuat dan cookie memuat `SAPISID`,
  cookie disimpan terenkripsi lalu cookie WebView dihapus. Jalur tidak resmi (peringatan tampil di layar).
- **Periodik:** `SyncWorkScheduler.apply(prefs)` (idempoten; dipanggil saat pengaturan berubah dan tiap aplikasi mulai).
  `PeriodicWork` unik, 6/12/24 jam, bawaan MATI, bawaan hanya Wi-Fi (`UNMETERED`), baterai tidak lemah.
  Worker membaca ulang pengaturan; hanya galat jaringan memicu `retry` (maks. 3); sesi ditolak ditandai di
  `SyncStatusStore` dan layar menampilkan "Masuk lagi" (tidak diulang otomatis).
- Sinkron tetap **hanya menambah** lagu (tidak ada penghapusan di sisi mana pun), jadi mengulang selalu aman.

## PENTING: yang belum ada
1. ~~**Belum ada UI untuk menautkan playlist.**~~ SUDAH ADA, lihat `CATATAN-tautan-playlist.md`. (Teks lama:) `SyncLinkStore` masih kosong untuk pengguna sampai ada layar yang memanggil
   `engine.exportLocal / importRemote / linkExisting` (lihat contoh di `CATATAN-sinkron-akun.md`). Tanpa itu, "Sinkron
   sekarang" dan Worker menjawab "tidak ada playlist tertaut". Layar Akun menampilkan jumlah tautan supaya ini terlihat.
   Usul langkah berikut: menu playlist di Pustaka > "Tautkan ke Spotify/YouTube Music".
2. Kode ini belum pernah dikompilasi. Titik yang paling mungkin perlu dibetulkan: impor Compose/Ktor (`FormDataContent`,
   `onRelease` pada `AndroidView`), versi `work` untuk `ExistingPeriodicWorkPolicy.UPDATE` (butuh WorkManager >= 2.8).

## Harus diverifikasi
- **`1.sqm` harus berada di folder yang sama dengan `.sq`** (`.../db/1.sqm`). `SchemaVersionTest` menegaskan versi skema = 2;
  bila gagal, berkasnya salah tempat dan instalasi lama akan crash saat membuka tautan sinkron. Isi `1.sqm` memakai
  `CREATE TABLE IF NOT EXISTS`, aman untuk build uji yang sudah membawa tabelnya.
- **Spotify [?]**: jalur di `SpotifyPaths` vs changelog Feb 2026 (tidak berubah dari sebelumnya); mode "Development" Spotify
  hanya mengizinkan pengguna yang didaftarkan di dashboard, jadi akun lain butuh ditambahkan di sana.
- **Login Google di WebView sering ditolak** ("browser tidak aman"). Sengaja TIDAK diakali (mis. mengubah User-Agent);
  bila ditolak di perangkat uji, fitur YouTube Music tidak bisa dipakai di perangkat itu. Alternatif sah: Custom Tabs tidak
  memberi akses cookie, jadi bukan pengganti langsung.
- **Backup**: `mv_sync_session.xml` dikecualikan lewat `fullBackupContent` (Android <= 11) dan `dataExtractionRules`
  (Android 12+). Bila manifest Anda sudah punya salah satu atribut ini di cabang lain, gabungkan aturannya.
- **Risiko kebijakan**: YouTube Music jalur cookie melanggar ketentuan layanan dan bisa rusak sewaktu-waktu; jadikan
  opsional (sudah: tidak aktif sampai pengguna masuk). Jangan pernah mencatat cookie/token/URL login ke log.

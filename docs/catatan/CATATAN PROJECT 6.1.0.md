MUSICVERSE NATIVE — CATATAN PROGRES PROYEK

1. Informasi Proyek

- Nama aplikasi: MusicVerse Native
- Platform: Android Native
- Bahasa pemrograman: Kotlin
- UI Framework: Jetpack Compose
- Package: "com.musicverse.app"
- Versi terakhir: 6.1.0
- Status pengembangan: Aktif

2. Arsitektur Sistem

MusicVerse menggunakan beberapa layanan backend dengan fungsi berbeda.

Layanan| Fungsi
Firebase Authentication| Login Google dan autentikasi pengguna
Firebase Cloud Firestore| Profil akun dan data pengguna
Supabase| Backend sistem Sync serta fitur Guest/Share
Cloudflare R2| Penyimpanan file, objek, dan backup

Pembagian fungsi

- Firebase menangani autentikasi dan identitas pengguna.
- Firestore menyimpan informasi profil akun dan data terkait pengguna.
- Supabase tetap menjadi bagian penting dari sistem sinkronisasi MusicVerse serta fitur Guest/Share.
- Cloudflare R2 digunakan sebagai penyimpanan objek dan file.

Penting: Jangan menghapus Supabase atau mengubah arsitektur backend yang sudah berjalan tanpa alasan teknis dan pemeriksaan kode terlebih dahulu.

3. Progres Google Authentication

Implementasi Google Sign-In menggunakan:

- AndroidX Credential Manager.
- Google ID.
- Firebase Authentication.

Yang sudah selesai

- Konfigurasi OAuth sudah diperbaiki.
- SHA-256 sudah dikonfigurasi.
- Google Sign-In berhasil.
- Firebase berhasil menerima autentikasi pengguna.
- Login sudah diuji dan berhasil.

Jangan mengubah konfigurasi OAuth yang sudah berfungsi tanpa bukti adanya masalah baru.

4. Progres Profil Pengguna

File yang sudah diperbaiki:

- "androidApp/src/main/kotlin/com/musicverse/app/ui/settings/AccountSyncScreen.kt"
- "androidApp/src/main/kotlin/com/musicverse/app/ui/settings/AccountAuthModel.kt"

Perbaikan yang sudah dilakukan

1. Nama profil menggunakan "displayName" Google.
2. Tidak lagi hanya mengambil potongan alamat email.
3. Pengguna dapat mengubah display name.
4. Nama baru disimpan ke Firebase Authentication.
5. Nama baru juga disimpan ke Firestore.
6. Profil Firestore dibaca kembali ketika aplikasi dibuka.
7. Nama yang sudah diedit dipertahankan ketika pengguna login kembali.

<badge color="success">Sudah diuji dan berhasil</badge>

5. Masalah Berikutnya: Optimasi Foto Profil

Masalah saat ini

- Foto profil membutuhkan waktu cukup lama untuk dimuat.
- Ketika aplikasi mengalami lag, pemuatan gambar terasa semakin lambat.
- Tampilan foto belum terasa instan saat halaman akun dibuka.

Target optimasi

A. Image caching

- Menyimpan gambar dalam cache.
- Menghindari pengunduhan berulang.
- Menggunakan cache yang sesuai untuk gambar profil.

B. Thumbnail

- Menggunakan ukuran gambar yang sesuai untuk avatar.
- Menghindari pemuatan gambar resolusi besar jika tidak diperlukan.

C. Placeholder

- Menampilkan inisial nama pengguna secara langsung.
- Mengganti placeholder ketika gambar selesai dimuat.

D. Background loading

- Pemuatan gambar tidak menghambat UI.
- Animasi dan interaksi aplikasi tetap responsif.

E. Fallback

- Jika gambar gagal dimuat, tampilkan avatar inisial.
- Jangan membuat area profil kosong karena kegagalan gambar.

F. Cache invalidation

- Cache diperbarui ketika URL foto profil berubah.
- Foto lama tidak terus ditampilkan setelah pengguna mengganti foto.

Kemungkinan aplikasi menggunakan Coil melalui "AsyncImage". Periksa implementasi aktual dan dependency sebelum menentukan perubahan.

6. Fitur dan Arsitektur yang Harus Dipertahankan

Jangan sampai optimasi foto profil merusak:

- Google Sign-In.
- Firebase Authentication.
- Firebase Firestore.
- Sistem Sync melalui Supabase.
- Guest/Share melalui Supabase.
- Cloudflare R2.
- UI dan fitur MusicVerse lainnya.

Jangan melakukan refactor besar yang tidak diperlukan.

7. Status Pengerjaan

Komponen| Status
Google Sign-In| Selesai
Firebase Authentication| Selesai
OAuth dan SHA-256| Selesai
Profil Google| Selesai
Edit Display Name| Selesai
Penyimpanan nama ke Firestore| Selesai
Pemulihan profil| Selesai
Integrasi Supabase Sync| Dipertahankan
Integrasi Cloudflare R2| Dipertahankan
Optimasi foto profil| Belum dikerjakan
Image caching| Perlu diperiksa
Thumbnail avatar| Belum dikerjakan
Placeholder dan fallback| Perlu dioptimalkan

8. Catatan Pengembangan Selanjutnya

- Project terbaru akan diberikan dalam bentuk ZIP full project.
- Gunakan ZIP tersebut sebagai sumber kode utama.
- Periksa struktur dan implementasi aktual sebelum mengubah kode.
- Jangan mengasumsikan dependency atau fungsi yang belum diperiksa.
- Pertahankan semua fitur yang sudah berjalan.
- Setelah perubahan, lakukan pemeriksaan dan build jika memungkinkan.
- Kirim kembali ZIP full project sebagai backup.
- Sertakan daftar file yang berubah dan penjelasan perbaikannya.

9. Target Berikutnya

Fokus pengerjaan selanjutnya adalah mempercepat pemuatan foto profil MusicVerse, mengurangi beban ketika aplikasi mengalami lag, dan memastikan UI tetap responsif tanpa mengganggu sistem autentikasi maupun sinkronisasi.
10. Update: Optimasi Foto Profil (dikerjakan)

Temuan
- Coil singleton sudah punya memory cache (25%) dan disk cache (256 MB).
- Foto profil (String URL) ikut lewat OfflineCoverInterceptor: mengunduh versi 544px, menyimpannya ke penyimpanan sampul offline (mengisi kuota 200 MB) dan antre satu-satu. Ini penyebab utama lambat.
- Foto Google (=s96-c) dimuat tanpa batas ukuran dan tanpa placeholder.

Perubahan
- BARU ui/image/ProfileAvatar.kt: avatar dengan inisial langsung tampil, foto memudar masuk di atasnya, fallback inisial bila gagal, thumbnail =sN-c (96/192/288/384), cache key = URL (ganti foto = cache baru), request memakai coil3.Uri sehingga melewati interceptor sampul. Juga prefetchProfileAvatar().
- ui/settings/AccountSyncScreen.kt: avatar lama diganti ProfileAvatar.
- MusicVerseApp.kt: accountAuthModel memanaskan cache foto saat URL diketahui/berubah.

Tidak diubah: Google Sign-In, Firebase Auth/Firestore, Supabase, Cloudflare R2, interceptor sampul.
Belum diverifikasi: build Gradle (tidak ada Gradle/jaringan di lingkungan ini). Jalankan build + uji di perangkat.

11. Update: Foto Profil Bergerak (GIF / WebP animasi)

Perubahan
- gradle/libs.versions.toml + androidApp/build.gradle.kts: dependency baru `io.coil-kt.coil3:coil-gif` (versi mengikuti Coil 3.3.0).
- MusicVerseApp.kt: ImageLoader menambah dekoder animasi (AnimatedImageDecoder di API 28+, GifDecoder di bawahnya); properti baru `profileAvatarStore`.
- BARU ui/image/ProfileAvatarStore.kt: menyimpan foto kustom per userId di filesDir/avatars (penunjuk di keyValueStore, kunci `profile_avatar:<uid>`). GIF/WebP animasi disalin apa adanya (maks. 6 MB) agar tetap bergerak; JPG/PNG/GIF-diam dipotong persegi 512px (JPEG).
- ui/image/ProfileAvatar.kt: parameter `localUri`; foto kustom menggantikan foto Google. Bila "kurangi gerakan" aktif, animasi diputar sekali lalu berhenti. Gagal dimuat = kembali ke foto Google/inisial.
- ui/settings/AccountSyncScreen.kt: ketuk avatar atau "Ganti foto" membuka pemilih gambar sistem; "Pakai foto Google" menghapus foto kustom.

Batasan
- Foto kustom tersimpan di PERANGKAT saja (belum ke Firestore/R2). Foto akun Google sendiri selalu diam; animasi hanya dari foto yang dipilih pengguna.
- Sinkron ke perangkat lain butuh endpoint upload di Worker R2 (belum ada) + field URL di Firestore.
- Belum diverifikasi build; nama API `coil3.gif.repeatCount` / `AnimatedImageDecoder` perlu dikonfirmasi saat compile.

12. Update: Foto/Nama/Email di Settings + Beranda (sapaan bergantian)

- BARU ui/image/AccountProfile.kt: `rememberAccountProfile()` (userId, nama, email, foto Google, foto kustom). Nama = displayName, lalu bagian depan email, lalu "MusicVerse User". Null = belum masuk.
- ui/settings/SettingsHubScreen.kt: kartu "Account" setelah login menampilkan foto (inisial langsung, foto menyusul), nama, dan email di bawahnya. Belum login: tetap "Sign-in / Sign-up with Google".
- BARU ui/home/AlternatingTypeText.kt: teks bergantian dengan animasi ketik (ketik -> tahan 3,2 dtk -> hapus -> ketik berikutnya, kursor tipis saat bergerak). "Kurangi gerakan" = ganti teks langsung. TalkBack membaca semua teks.
- ui/home/HomeHeader.kt + HomeScreen.kt: setelah login, ikon avatar diganti foto profil dan baris "Good evening" bergantian dengan nama. Belum login: tampilan lama.
- ProfileAvatar: parameter `shape` baru (Beranda memakai bentuk tombol aslinya).

Catatan: mengakses `accountAuthModel` dari Beranda membuat Firebase restore sesi lebih awal (sekaligus memanaskan cache foto). Belum diverifikasi build.

13. Update: Foto Google yang bergerak

- Koreksi: catatan bagian 11 menyebut foto Google "selalu diam" - itu asumsi yang belum diverifikasi. Dokumentasi resmi Google hanya menjelaskan parameter s/w/h/c/p; parameter `rwa` (WebP animasi bila sumber bergerak) hanya terdokumentasi komunitas, bukan resmi.
- ProfileAvatar: untuk URL googleusercontent, aplikasi meminta `=sN-c-rwa` lebih dulu (API 28+). Bila gagal dimuat/didekode, otomatis mengulang dengan `=sN-c` (foto diam), lalu inisial. Prefetch memakai varian yang sama. Foto kustom (bagian 11) tetap menang atas foto Google.
- "Kurangi gerakan" juga berlaku untuk foto Google bergerak (diputar sekali).
- Belum diverifikasi: apakah CDN Google benar mengirim animasi untuk akun yang memasang GIF. Uji dengan akun yang foto profilnya GIF; bila tetap diam, cek lewat logcat/URL `...=s288-c-rwa` di browser.

14. Update: Hapus teks peringatan di layar Accounts & sync

- AccountSyncScreen.kt: dua teks peringatan di bawah kartu YouTube Music dan Apple Music dihapus (permintaan pengguna).
- String `account_sync_ytm_warning` / `account_sync_apple_warning` tetap ada di strings.xml karena `providerWarningRes()` (ProviderBrand.kt) masih memakainya di alur sambung akun.

15. Update: Popup pemberitahuan di Settings + rapikan kartu Account

- Dihapus: teks "Account deletion will be available after Firebase account migration is connected." Baris merah "Remove account" masih ada tetapi BELUM berfungsi (tidak ada aksi hapus akun).
- Kartu Account: baris "Display name" dirapikan (label kecil; nama di kiri dengan ellipsis, tombol Change ringkas di kanan; teks "EDIT" yang dobel dihapus; Save/Cancel berbagi lebar sama).
- BARU designsystem/MvNoticePopup.kt: `MvNoticeDialog` (judul Berhasil/Terjadi masalah + pesan + tombol OK) dan `MvNoticePopup(value, ok, text, onDismiss)`. Pesan disalin ke state lokal agar popup tidak hilang sendiri; saat ditutup model membuang pesannya.
- Pesan sebaris/toast di Settings diganti popup: Accounts & sync (login/logout Google, ubah nama, foto profil, login/logout Spotify-YouTube Music-Apple Music, sinkron), layar Continue with Google, Backup, Theme (kode tema + font), Scrobble.
- Hook buang pesan baru: AccountAuthModel.consumeMessage, BackupModel.dismissMessage, ScrobbleSettingsModel.dismissMessage, ThemeModel.dismissNotice, CustomFontModel.dismissNotice. String baru: notice_title_success, notice_title_error, notice_ok (en + in).
- Toast di luar Settings (Beranda, Cari, Pustaka, Unduhan) tidak diubah. Belum diverifikasi build.

16. Update: Hapus akun

- AccountAuthModel.deleteAccount(context, webClientId): pilih akun Google lagi (reauthenticate; Firebase mewajibkannya) -> hapus Firestore `users/{uid}` -> `user.delete()`. Bila langkah terakhir gagal, bisa diulang (hapus dokumen yang sudah hilang tidak error). Menutup pemilih akun = batal tanpa pesan. Akun Google yang dipilih berbeda/koneksi gagal = popup galat.
- Callback `onAccountDeleted(uid)` (MusicVerseApp) menghapus foto profil kustom lokal akun itu.
- AccountSyncScreen: baris merah "Remove account" kini bisa diketuk -> MvConfirmDialog (danger) -> proses -> popup "Akun berhasil dihapus." String baru: account_delete_action/title/message/confirm (en + in).
- TIDAK ikut terhapus: playlist/unduhan/pengaturan lokal; data sinkron lama di Supabase (jalur akun lama); snapshot backup R2 (Worker punya DELETE /v1/backup tetapi belum dipasang di klien/deploy). Subkoleksi sync (`syncPlaylists`, `syncMeta`) kini dihapus klien per dokumen sebelum `users/{uid}` (lihat CATATAN-sync-akun-firestore.md).
- firestore.rules sudah mengizinkan delete pada `users/{uid}` milik sendiri. Belum diverifikasi build/perangkat.

17. Update: Backup tema/pengaturan, restore menimpa + menyegarkan, foto profil rekonsiliasi

Rincian di CATATAN-backup-tema-pengaturan-foto-sync.md. Ringkas: tema (SharedPreferences) dan kunci mv2 yang aman kini ikut backup; restore menimpa pengaturan dan tema langsung berlaku; foto profil punya penanda di Firestore dan rekonsiliasi dua arah antar-HP. Catatan: backend penyimpanan sekarang Backblaze B2 (bukan Cloudflare R2 seperti tertulis di bagian 2). Belum dikompilasi/diuji.

18. Update: Sync akun dipindah ke Firestore (langkah 1-2)

Rincian di CATATAN-sync-akun-firestore.md. Alasan: sync lama terkunci ke sesi Supabase yang tidak dipakai login Google. Transport baru lewat Firestore (satu dokumen per playlist, meta artis/pengaturan satu dokumen), engine merge tidak berubah. Pemicu sync (langkah 3) sudah pindah ke login Firebase; tombstone (langkah 4) sudah ditulis. Supabase tetap untuk Guest/Share. Belum dikompilasi/diuji.



## Cadangan otomatis + dua slot cloud (6.1.1)
Rincian di CATATAN-backup-otomatis-dua-slot.md. Worker B2 menyimpan terbaru + sebelumnya (putar hanya bila terbaru >= 12 jam); cadangan otomatis harian/mingguan lewat WorkManager, hanya unggah bila berubah, tidak menimpa cloud yang jauh lebih besar. Worker perlu deploy ulang. Belum dikompilasi/diuji.

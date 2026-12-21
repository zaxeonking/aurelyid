# Catatan: Notifikasi pembaruan otomatis (24 Nov 2026)

Sebelumnya pembaruan hanya terlihat sebagai banner DI DALAM aplikasi (cek tiap 5 menit selama aplikasi terbuka).
Sekarang ada notifikasi sistem yang dikirim otomatis dari latar belakang, walau aplikasi sedang tertutup.

- **Cek latar belakang**: `update/UpdateCheckScheduler.kt` memasang pekerjaan periodik unik (WorkManager, tiap 6 jam,
  fleksibel 60 menit, butuh jaringan + baterai tidak lemah, tunda awal 15 menit). Dipanggil tiap aplikasi dimulai
  (`MusicVerseApp`, di bawah jadwal podcast); idempoten.
- **Pekerja**: `update/UpdateCheckWorker.kt` memakai `ApkUpdater.fetchLatestReleaseJson` + `parseLatestRelease` yang sudah
  ada (repo `UPDATE_REPO`), lalu bertanya ke `UpdateNotifyPolicy` (shared, teruji). Gagal jaringan: coba lagi maks. 3x.
- **Aturan** (`shared/.../update/UpdateNotifyPolicy.kt`): notif hanya bila rilis lebih baru dari yang terpasang DAN versi itu
  belum pernah diberitahukan. Rilis lebih baru lagi = diberitahukan ulang. Versi bukan angka = diam.
- **Notifikasi**: `update/UpdateNotifier.kt`. Kanal `mv_app_update` ("Pembaruan aplikasi", IMPORTANCE_DEFAULT: bunyi
  biasa, tanpa muncul paksa di atas layar; pengguna bisa mengubahnya di pengaturan kanal Android). Judul, versi baru vs
  terpasang, dan baris pertama catatan rilis. Ketuk = buka Pengaturan > Pembaruan (`musicverse://settings/update`);
  unduh/pasang tetap lewat layar itu, tidak otomatis.
- **Izin**: memakai `POST_NOTIFICATIONS` yang sudah diminta saat peluncuran. Izin ditolak = diam dan versinya TIDAK
  dicatat, jadi diberitahukan nanti bila izin sudah diberikan.
- **Dibersihkan** otomatis saat aplikasi dibuka bila versi terpasang sudah sama/lebih baru dari yang diberitahukan.
- String: `update_channel_*`, `update_notif_*` (values + values-in).
- Tes baru: `UpdateNotifyPolicyTest`.

Belum dikompilasi/dijalankan (tanpa Gradle/jaringan di lingkungan penyusunan). Notifikasi baru muncul bila di GitHub
Releases ada versi LEBIH BARU dari versi terpasang: APK yang berisi fitur ini sendiri harus sudah terpasang, lalu rilis berikutnya
(mis. 6.0.2) yang memicu notifikasinya. `VERSION` tidak diubah.

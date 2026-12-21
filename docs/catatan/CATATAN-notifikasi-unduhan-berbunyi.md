# Notifikasi unduhan selesai tidak lagi senyap (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

Penyebab: semua notifikasi unduhan memakai satu kanal `musicverse_downloads` dengan `IMPORTANCE_LOW` (+ `setSound(null)`), jadi izin notifikasi sudah diberikan
tetapi tidak pernah berbunyi atau muncul di atas layar.

Perbaikan (`AndroidDownloadNotifier`):
- Kanal baru `musicverse_downloads_done` ("Downloads finished", `IMPORTANCE_HIGH`: bunyi + heads-up) untuk "Downloads finished". Kanal lama tetap LOW untuk progres
  yang terus berubah (tidak berisik) dan untuk "dijeda"/"menunggu syarat".
- Kenapa kanal baru: pentingnya kanal Android tidak bisa dinaikkan lewat kode setelah dibuat, dan perangkat yang sudah memasang app sudah punya kanal lama versi LOW.
- Hasil akhir: `setOnlyAlertOnce(false)` supaya tiap selesai berbunyi. Android < 8: `PRIORITY_HIGH` + `DEFAULT_ALL`.
- Perlu dicek: kalau bunyi masih tidak ada, cek pengaturan kanal "Downloads finished" di Info app > Notifikasi, mode Jangan Ganggu, dan volume notifikasi.

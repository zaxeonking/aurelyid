# Catatan: unduhan podcast kini patuh "Hanya Wi-Fi" / "Hanya saat dicas"

Belum dikompilasi dan belum diuji di perangkat (tidak ada Gradle/SDK). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Gejala:** "Hanya Wi-Fi" menyala, tetapi unduhan podcast tetap jalan di data seluler.

**Penyebab (dari kode):** mesin antrean hanya memeriksa syarat saat lagu BERIKUTNYA akan dimulai. Jalur berikut tidak pernah memeriksanya:
1. Unduhan yang sedang berjalan: episode podcast itu satu berkas besar (puluhan MB), jadi pindah ke data di tengah jalan tidak menghentikannya, dan sambungan ulang setelah putus (`.part` disambung) juga di data.
2. Video podcast (pendamping audio): diambil per potongan 4 MB oleh `OfflineVideoStore` tanpa cek syarat.
3. "Video saja" untuk episode yang audionya sudah terunduh (`downloadAlone`): jalan langsung di luar antrean, tanpa cek apa pun.

**Perubahan**
- `MusicVerseApp.kt`: `awaitDownloadConditions()`, menahan (suspend, cek ulang tiap 3 dtk) selama Wi-Fi saja / cas saja tidak terpenuhi. Unduhan "Unduh sekarang" (dipaksa) melewatinya, sama seperti aturan antrean. Syarat tak terbaca = tidak memblokir (fail-open, seperti sebelumnya).
- `RangeDownloader.kt`: parameter `gate` dipanggil sebelum tiap potongan; `.part` dibiarkan sehingga menyambung dari byte terakhir saat Wi-Fi kembali. `AndroidFileTransfer.kt` meneruskannya.
- `OfflineVideoStore.kt`: parameter `awaitAllowed`, dipanggil sebelum mengambil stream dan sebelum tiap potongan video (mencakup `downloadAlone`).

**Perlu dicek di HP**
- Mulai unduh podcast di Wi-Fi lalu matikan Wi-Fi (pakai data): progres harus berhenti, lanjut saat Wi-Fi kembali.
- Episode yang audionya sudah ada + unduh video saja di data: tidak boleh mulai.
- Selama menunggu, baris unduhan tetap tampil "mengunduh" (belum ada status "Menunggu Wi-Fi" khusus untuk kasus di tengah jalan).

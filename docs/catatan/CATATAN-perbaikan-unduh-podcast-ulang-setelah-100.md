# Catatan: unduhan podcast mengulang dari 0% setelah 100%

Belum dikompilasi/diuji (tanpa SDK/jaringan). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Gejala:** unduhan podcast 1% -> 100%, lalu mulai lagi dari awal berulang-ulang sampai gagal.

**Penyebab:** setelah 100%, `DownloadFinisher` memeriksa berkas (`checkDownloadedFile`) dan MENOLAK-nya, lalu `DownloadJobRunner`
mengunduh ulang seluruh berkas. Untuk podcast pemeriksaan masih terlalu ketat:
1. Durasi sumber vs durasi berkas (toleransi 5%): durasi metadata podcast dan probe MP3 VBR sering meleset lebih jauh.
2. Batas "terlalu kecil untuk durasi" (1,5 KB/dtk) memakai durasi metadata yang bisa salah.
3. `NotAudio` pada podcast memicu putaran ulang tanpa batas khusus (sampai `MISMATCH_ROUNDS_MAX`).

**Perubahan**
- `DownloadRules.kt`: untuk `free` (podcast/pilihan manual) HANYA integritas dijaga: ukuran minimum dan ukuran dari server
  (`declaredBytes`, berkas terpotong tetap ditolak). Perbandingan durasi dan batas KB/dtk dilewati.
- `DownloadJobRunner.kt`: `NotAudio` pada podcast dibatasi `REJECT_RETRY_MAX` seperti penolakan lain.
- `DownloadRulesTest.kt`: tes disesuaikan + kasus durasi meleset jauh dan berkas terpotong.

# Catatan sesi terakhir + manifest konfigurasi - 2026-11-27
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- Masalah: halaman terakhir & isi kolom hanya bertahan rotasi/proses dimatikan sistem (`rememberSaveable`). Di-swipe dari recent atau ditutup = kembali ke Beranda.
- Berkas baru `session/SessionSnapshotStore.kt`: `files/session/session.json` (+ `.bak`, tulis atomik tmp->fsync->rename) berisi tumpukan navigasi (`NavState.encode`) + peta isi UI. `prepared.json` = manifest pemasangan/pembaruan (versionCode, waktu, jumlah playlist/koleksi/riwayat).
- Dibaca: langkah "Konfigurasi" (`startConfigurationLoad`) memanggil `preload()` sebelum layar pertama dibentuk. Manifest ditulis di akhir langkah itu.
- Ditulis: tiap perubahan (debounce 400 ms); PAKSA saat `onActivityPaused/Stopped`, `MainActivity.onDestroy`, `onTrimMemory(UI_HIDDEN)`; autosave 15 dtk selama proses hidup (musik di latar). Tetap ada setelah update APK.
- Pemulihan nav: pulihan sistem > catatan HP > Beranda. Lapisan (pemutar penuh/antrean) sengaja tidak dipulihkan dari berkas.
- `rememberPersistedText(key)` = `rememberSaveable` + catat ke berkas. Sudah dipakai: kolom Cari, tab/kolom Jelajah, periode Rekap. Layar lain tinggal ganti satu baris.
- Tidak disentuh: antrean/posisi lagu (sudah oleh `SessionRestorer`), tema/pengaturan (sudah persisten).
- Uji: buka Pustaka > Podcast, ketik di Cari, swipe app dari recent, buka lagi. Lihat berkas: `adb shell run-as <paket> cat files/session/session.json`.

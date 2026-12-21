# Catatan: halaman Riwayat (Pustaka → Riwayat)

Sebelumnya rute `/history` masih `RoutePlaceholder`. Sekarang layar sungguhan (PAR-HIS-01..03).

**Yang ada**
- Judul + jumlah putaran, tombol "Rangkuman" (menuju `/history/recap`, kini halaman Rekap dengar: lihat `CATATAN-rekap.md`), "Hapus seluruh riwayat" (tanpa konfirmasi dan tanpa Urungkan, keputusan D3).
- Kartu "Statistik": lagu terbanyak dan artis terbanyak (5 teratas).
- Daftar dikelompokkan per tanggal (Hari ini, Kemarin, lalu tanggal bahasa Indonesia; data legacy tanpa waktu masuk "Tanpa tanggal"). Ketuk baris atau tombol putar = putar lagu itu.
- Tahan lama = menu: Putar sekarang, Simpan ke playlist saya, Mulai radio, Hapus dari riwayat.
- Kosong: "Belum ada riwayat".

**File baru/berubah**
- `shared/.../history/HistoryView.kt` (+ `HistoryViewTest`): `computeHistoryStats`, `groupHistoryByDay` (fungsi murni; zona waktu diberikan UI).
- `PlayLogRepository.remove/clear` + query `deleteLogEntry` di `History.sq`.
- `androidApp/.../ui/history/HistoryModel.kt`, `HistoryScreen.kt`; string `history_*`; wiring di `MusicVerseApp.kt` dan `AppRoot.kt`.

**Belum diverifikasi:** tidak ada Gradle/perangkat di sini, jadi belum dikompilasi dan tesnya belum dijalankan. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug` dulu.
**Halaman Rangkuman:** sudah dibuat, lihat `CATATAN-rekap.md`.

# Listen Together — Scan QR untuk Gabung (kamera tampilan sendiri)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug` dan coba di HP asli (emulator kamera sering tak bisa membaca QR).

## Alur
Gabung dengan kode -> tombol **Scan QR code** (di bawah kolom kode) -> layar penuh pemindai -> QR terbaca (getar singkat) -> **layar baru**: kode room "ditempel" huruf demi huruf + tiga titik memuat (`MvLoadingDots`) ~1,5 dtk -> `joinRoom(kode, nama, emoji)` -> halaman menyambung/room seperti biasa. Kode juga terisi di kolom Gabung. Tombol X di layar mana pun = batal.

## Tampilan (sengaja beda dari contoh)
Bukan bingkai garis penuh: latar gelap berlubang rounded, EMPAT SUDUT tebal membulat, garis pindai bergradasi naik-turun (diam bila Kurangi gerakan), kapsul flash di kanan atas (hanya bila ada lampu flash), judul + petunjuk di bawah. QR bukan room -> kapsul merah "That isn't a MusicVerse room QR" 2 dtk, pemindaian lanjut.

## Teknis
- `ui/together/TogetherQrScanner.kt` (baru): `TogetherQrJoinDialog` (Dialog layar penuh, dua tahap lewat Crossfade), CameraX `Preview` + `ImageAnalysis`, dekode ZXing `MultiFormatReader` (QR saja, TRY_HARDER, bidang Y, ~6 bingkai/dtk). Dekode di perangkat; bingkai tidak disimpan/diunggah. Kamera mati begitu masuk tahap memuat.
- Isi QR diterima bila tautan undangan (`parseTogetherLink`, QR dari "Show QR code" di room) atau kode 6 karakter polos (`normalizeRoomCode`). QR acak ditolak (tidak memakai `extractRoomCode` supaya URL acak tak lolos).
- `TogetherScreen.kt` `StartPage`: state `scanOpen`/`scanJoinCode` + `LaunchedEffect` yang memanggil `dismiss()` lalu `joinRoom`. Gagal langsung (mis. kode salah) = dialog tutup, pesan galat tampil di form. Batas waktu 12 dtk.
- Izin kamera diminta saat layar pemindai dibuka (bukan saat app mulai). Ditolak -> tombol "Allow camera" + "Open settings".
- Dependensi baru: `androidx.camera:camera-{core,camera2,lifecycle,view}:1.4.1` (`gradle/libs.versions.toml`, `androidApp/build.gradle.kts`). Versi belum diverifikasi lewat build; bila tak ada, pakai 1.4.x terbaru.
- `AndroidManifest.xml`: `CAMERA` + `uses-feature camera required=false` (perangkat tanpa kamera tetap bisa memasang app).
- `LegalDocs.kt`: kalimat "tidak meminta akses kamera" diganti (kamera hanya diminta saat Scan QR, bingkai tidak disimpan). Periksa juga halaman Play Store Data safety / kebijakan privasi di situs bila ada salinannya.
- String baru `together_scan_*` (EN + ID).

## Uji
1. Host: Show QR code. Tamu: Gabung dengan kode -> Scan -> arahkan -> layar tempel+titik -> masuk room.
2. QR lain (mis. QR situs) -> kapsul merah, tidak masuk. Kode salah/room tutup -> kembali ke form dengan pesan.
3. Tolak izin -> pesan + tombol; Izinkan -> kamera menyala. Flash. Tombol back / X = tutup tanpa masuk.
4. Mode hemat gerak: garis pindai diam, kode langsung muncul penuh.

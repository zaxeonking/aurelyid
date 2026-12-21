# Catatan perubahan animasi MusicVerse

## Cakupan
- Menyatukan easing dan durasi dasar animasi melalui `MvMotion`.
- Transisi navigasi halaman dibuat lebih singkat dan tidak lagi menunggu delay sebelum halaman baru bergerak.
- Transisi bottom sheet, overlay, ambient mode, header pencarian, shelf beranda, dan pergantian cover diselaraskan.
- Animasi item LazyColumn/LazyRow memakai spesifikasi fade dan perpindahan yang eksplisit agar tidak memakai pegas default yang berpotensi terasa memantul.
- Animasi tekan dan seek bar dibuat lebih teredam; progress seek bar mengikuti pembaruan playback lebih dekat.
- Dukungan `Kurangi gerakan` tetap dipertahankan melalui `MvMotion.ms(...)` dan cabang tanpa animasi.
- Perbaikan sinkronisasi lirik dan provider berbagi dari paket sebelumnya tetap disertakan.

## Pemeriksaan
- Pemeriksaan delimiter/sintaks dasar pada 16 file Kotlin yang disentuh: lolos.
- Pemeriksaan parser Kotlin tanpa classpath: tidak menemukan kesalahan sintaks, tetapi kompilasi penuh tidak dapat dijalankan karena Gradle Wrapper dan dependensi build tidak tersedia pada arsip sumber ini.
- ZIP diuji integritasnya.

## Catatan
Animasi dekoratif/berulang seperti spinner, marquee, dan animasi intro sengaja tidak dipaksa mengikuti durasi transisi UI karena memiliki kebutuhan gerak berbeda. Performa dan rasa animasi akhir tetap perlu diverifikasi di perangkat Android.

## Revisi: pegas ala Metrolist (26 Nov 2026)
Belum dikompilasi / diuji di HP. Cek di build `preview`/release, bukan debug.
- `MvMotion` (`MvTokens.kt`): token baru `spatial()` (pegas 0.9 / 700, gerak & skala) dan `effects()` (pegas 1.0 / 1600, alfa). Pegas bisa diinterupsi dan membawa kecepatan, tidak mulai ulang seperti tween. Nilai mendekati bawaan Material 3 Expressive (ditulis dari ingatan; sesuaikan di perangkat).
- `shell/PageTransition.kt`: transisi halaman = pegas + skala 0.96 + geser tipis (arah maju/mundur tetap). Konstanta durasi EXIT_MS/ENTER_MS dihapus.
- `MvMotionKit.kt`: `mvSwap()` dan `mvIconSwap()` memakai pegas.
- `MvModifiers.kt`: `mvBlockInput(block)` baru; halaman yang sedang KELUAR menelan sentuhan, halaman baru langsung aktif.
- Tidak diubah: `mvIn` (stagger masuk), `mvPressScale`, bottom sheet, mini/penuh. Bisa dimigrasi bertahap bila terasa kurang.

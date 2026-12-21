# Stage 11 — Fix Lyrics Source & Translation UI

## Perubahan
- Pemilih Lyrics Source memperbarui pilihan/centang secara optimistis saat item disentuh.
- Perubahan source pin memicu `LyricsLoader.state()` untuk reload otomatis; menghapus pemanggilan `retry()` tambahan agar fetch pertama tidak dibatalkan oleh fetch kedua.
- Sakelar Show Romanization dan Show Translation memakai state lokal optimistis yang disinkronkan dengan preferensi tersimpan.
- Saat Romanization/Translation dimatikan, centang dihilangkan (tidak meninggalkan centang aktif).
- Membuka Lyrics Source atau Lyrics Translation dari menu lagu kini menunggu sheet induk selesai animasi tutup sebelum sheet baru dibuka. Ini mencegah dua bottom sheet/handle bertumpuk.

## File yang diubah
- `androidApp/src/main/kotlin/com/musicverse/app/designsystem/MvOverlayHost.kt`
- `androidApp/src/main/kotlin/com/musicverse/app/ui/player/LyricsPanel.kt`
- `androidApp/src/main/kotlin/com/musicverse/app/ui/player/PlayerTrackMenu.kt`

## Verifikasi
- Perubahan ditinjau secara statis.
- Build Gradle dan uji perangkat belum dijalankan karena project tidak menyertakan `gradlew` dan environment ini tidak menyediakan Gradle.

# Layout responsif HP / tablet / web (referensi video "Mobile, tablet, web: which layout?")

BELUM dikompilasi / dicoba di HP/tablet (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Panduan video -> kondisi aplikasi:
| Tingkat | Panduan | Status |
|---|---|---|
| HP (< 600) | 4 kolom, margin 16, bottom nav di jangkauan jempol | Sudah ada (gutter 16, dok melayang). Tidak diubah. |
| Tablet (600..1023) | 8 kolom, jangan rentangkan layout HP, daftar + detail, navigasi pindah ke samping | BARU: `ShellLayout.Rail` = rail samping 80 dp (`shell/MvNavRail.kt`), margin 24, tanpa bottom nav, mini player kartu di dasar kolom, sheet melayang. Daftar + detail BELUM. |
| Web (>= 1024) | 12 kolom, sidebar penuh, lebar maksimum isi | Sudah ada (sidebar 272, margin 32, isi maks 1152, panel Antrean). Tidak diubah. |
| Tip | Breakpoint ditentukan isi, bukan perangkat | Dua titik patah: 600 dan 1024 dp (lebar jendela, ikut `textScale`). HP mendatar (>= 600 dp lebar) kini ikut rail. |

File: `shared/.../navigation/ShellLayout.kt` (enum `Rail`, `RAIL_BREAKPOINT_DP`, `RAIL_WIDTH_DP`, `GUTTER_MEDIUM_DP`, gutter + padding bawah),
`ShellLayoutTest.kt` (diperbarui + tes Rail), `shell/MvNavRail.kt` (baru), `shell/MvAppShell.kt` (cabang Sidebar/Rail berbagi kerangka),
`designsystem/MvOverlayHost.kt` (sheet melayang mulai 600 dp).

Perlu dicek: HP mendatar (tinggi ~360 dp: rail + pintasan harus bisa digulir), layar lipat, ganti ukuran jendela (mode multi-window),
Antrean di tablet masih bottom sheet (panel kanan hanya >= 1024), halaman yang memakai `screenWidthDp` sendiri.
Belum: daftar + detail dua panel di tablet (Pustaka -> playlist) dan grid 8/12 kolom per halaman; butuh perubahan navigasi per halaman.

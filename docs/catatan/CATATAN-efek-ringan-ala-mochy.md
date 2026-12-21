# Catatan: efek dibuat ringan ala Mochy (18 Des 2026)

DITULIS dari membaca kode, BELUM dikompilasi / dijalankan / diukur (sandbox tanpa Gradle & perangkat).
Jalankan `./gradlew :androidApp:assembleRelease`, uji di build preview/release (bukan debug), bandingkan dengan `macrobenchmark` (JankBenchmark).

Acuan Mochy: `GlassKit.kt` (`DefaultBlurQuality` = HIGH hanya di HP kuat, LOW di sisanya; `glassDownscale`; kaca berhenti merekam saat tertutup).

## Yang diubah
1. `designsystem/MvPerf.kt` (BARU)
   - `MvEffects` (Auto/Ringan/Penuh/Mati) disimpan di SharedPreferences `mv_perf`; `MvPerf.init(this)` dipanggil di `MusicVerseApp.onCreate`.
   - Auto: HP kuat (performance class >= 12 atau chip flagship, daftar sama dengan Mochy) = Penuh; sisanya = Ringan.
   - Penuh: blur kaca digambar 4x lebih kecil (seperti sebelumnya). Ringan: 8x lebih kecil (GPU memproses 1/4 piksel lagi), radius di layar sama.
     Mati: kaca nyaris pekat (jalur yang sama dengan Android < 12), halaman tidak direkam sama sekali.
   - `Modifier.mvSoftBlur(factor = 10)`: gambar latar disusun 1/10 ukuran (lapisan Offscreen) lalu direntangkan GPU = kabut halus tanpa RenderEffect.
2. `designsystem/MvBackdrop.kt`: `supportsBlur` ikut tingkat efek; `BLUR_DOWNSCALE` tetap -> dinamis; `mvBackdropSource(backdrop, active)`:
   `active() == false` = gambar langsung tanpa merekam ke layer.
3. `shell/MvAppShell.kt`: `backdropRecording` = false saat pemutar penuh terbuka penuh (`sheet.progress >= 0.999f && !sheet.held`), jadi halaman
   tidak lagi direkam + diblur di belakang pemutar yang menutupinya. Dibaca di fase gambar, tidak menyusun ulang.
4. Tiga `Modifier.blur(36.dp)` (RenderEffect Gaussian pada gambar besar) diganti `mvSoftBlur()`:
   hero `MyPlaylistScreen`, hero `AlbumSleeve`, `VideoBackdrop` (`VideoMode.kt`, latar panggung video/pemutar penuh).
5. `UpdateBanner.kt` & `LoginSyncBanner.kt`: animasi cincin (`angle`/`breathe`) tadinya dibaca lewat `by` di komposisi, jadi seluruh banner
   disusun ulang tiap frame selama tampil. Kini `State` dibaca di fase gambar (`{ angle.value }`).
6. Pengaturan > Tema > Gerak: baris "Blur and glass effects" (Auto / Light / Full / Off) + petunjuk. String di `values/strings.xml`.

## Sengaja tidak diubah
- Animasi/desain lain, `LIVE_BACKDROP_BLUR` (tetap true; mati lewat pilihan Off di Pengaturan).
- Bayangan (`.shadow`) 8-24 dp di kartu daftar Beranda/Cari: masih ada, kandidat berikutnya bila gulir masih berat.

## Perlu dicek di HP
- Hero playlist/album/video: kabut `mvSoftBlur` mirip blur lama? Bila terlalu kotak, turunkan `factor` (10 -> 6) di 3 titik pemakaian.
- Auto di HP menengah jatuh ke Ringan: bandingkan Ringan vs Penuh vs Mati saat menggulir dengan mini player aktif.

## Tambahan: peringatan "HP kurang kuat untuk blur" ala Mochy (18 Des 2026)
Belum dikompilasi/dicoba. Acuan Mochy: `BlurCapability.kt` + `BlurWarningPage` (onboarding).
- `designsystem/MvBlurCheck.kt` (BARU): sekali saja (flag `mv_perf/blur_checked`), 2,5 dtk setelah aplikasi tampil mengukur 2 dtk waktu frame
  (`withFrameNanos`, 400 ms pertama diabaikan). Lag bila HP low-RAM, chip Helio G96 (`mt6781`, terbukti lag di Mochy), atau >20% frame lambat /
  rata-rata frame > 1,3x selang refresh. Chip yang terbukti aman (`mt6789`, `t606`, `ums9230`, `sc9863`) hanya dianggap lag bila >50% frame lambat.
- Hanya jalan di Android 12+ dan bila mode masih Auto (pilihan manual tidak diganggu).
- Lag -> `MvConfirmDialog` "Turn off blur" / "No, keep it" + baris "Detected: chip · % frame lambat di N Hz". Setuju = `MvPerf` mode Off. Aman = diam.
- Dipasang `MvBlurCheckHost()` di `AppRoot` (dalam `MvOverlayHost`). String `blur_check_*` di `values/strings.xml`.
- Batas: pengukuran memakai animasi UI yang kebetulan jalan saat itu (seperti halaman Hello di Mochy); bila layar diam hasilnya cenderung "aman".
  Pengaman: chip/low-RAM tetap terdeteksi tanpa pengukuran, dan saklar manual selalu ada di Pengaturan > Tema > Gerak.

## Revisi: disamakan dengan model Mochy (18 Des 2026)
Belum dikompilasi/dicoba. Pengganti pilihan Auto/Light/Full/Off di atas (yang itu sudah tidak ada).
- `MvPerf`: saklar **Blur** nyala/mati (seperti `DisableBlurKey`) + kualitas **Low/High** (seperti `BlurQualityKey`). Awal: High hanya di HP kuat, sisanya Low.
- Kaca disamakan dengan Mochy: radius 48 dp (`GLASS_BLUR_RADIUS`), tint kartu 0,78 (`GLASS_TINT_CARD`), resolusi blur High 2x / Low 4x
  (`glassDownscale` Mochy untuk radius 48).
- **Blur mati = semua blur mati**, seperti Mochy: kaca navbar/mini player/menu jadi nyaris pekat (tanpa merekam halaman), hero playlist/album
  tanpa lapisan kabut, latar video tanpa gambar kabut, blur baris lirik (`LyricsPanel`, `AmbientLyrics`) mati.
- Pengaturan > Tema > Gerak: baris "Blur" + (bila nyala) "Blur quality" Low/High.
- `MvBlurCheck`: berjalan hanya bila pengguna belum menyentuh pengaturan blur (`MvPerf.untouched`); "Turn off blur" = `setBlurOn(false)`.

## Revisi: tanya saat HP tidak kuat / sering patah-patah (18 Des 2026)
Belum dikompilasi/dicoba. Menggantikan cek sekali di awal (bagian "peringatan HP kurang kuat" di atas).
- `MvBlurCheck.kt`: tidak ada lagi pengukuran sekali jalan. Selama saklar Blur NYALA (Android 12+):
  1. HP lemah dari spesifikasi (low-RAM / chip `mt6781`) -> ditanya 2,5 dtk setelah aplikasi tampil.
  2. `FrameWatcher` (`Window.addOnFrameMetricsAvailableListener`, API 24+): memantau frame yang benar-benar digambar, tanpa memaksa frame
     tambahan (hemat baterai). Jendela 90 frame; lag bila >20% frame terlambat (>1,5x selang refresh) atau rata-rata >1,3x selang refresh.
     Jendela lag +1, jendela mulus -1; 3 jendela lag beruntun = ditanya (jadi satu lompatan saat membuka halaman berat tidak memicu).
- Popup sama: "Turn off blur" / "No, keep it" + "Detected: chip · % frame lambat di N Hz".
- Jeda: "No, keep it" = tidak ditanya 3 hari; "Turn off blur" = 1 hari bila blur dinyalakan lagi (SharedPreferences `mv_perf/blur_ask_snooze_until`).
- Blur dimatikan = pemantau berhenti. Angka batas (90 frame, 3 jendela, 20%) ada di `FrameWatcher` / `MvBlurCheck`; ubah bila terlalu cerewet/pelit.

## Perbaikan build (18 Des 2026)
`AppRoot.kt` memanggil `com.musicverse.app.ui.player.MovingCoverLayer(...)` dengan nama paket lengkap; itu fungsi ekstensi (`BoxScope.MovingCoverLayer`)
sehingga Kotlin menolaknya (`Unresolved reference`, baris 283/298). Sudah ada di zip asli sebelum perubahan blur. Kini di-import
(`import com.musicverse.app.ui.player.MovingCoverLayer`) dan dipanggil tanpa awalan paket. Tidak ada pola serupa di berkas lain.

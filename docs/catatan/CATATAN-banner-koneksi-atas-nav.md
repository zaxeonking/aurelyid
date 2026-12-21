# Spanduk "Tidak ada koneksi" selalu di atas bilah nav - 2026-11-27
DITULIS, belum dikompilasi/dicoba di perangkat.

- Sebelumnya spanduk disusun PALING ATAS di kolom dok (di atas mini player/disc) dan hanya punya animasi masuk;
  hilangnya mendadak, jadi mini player/disc loncat dan bertumpuk dengan spanduk (terlihat di rekaman layar).
- Kini urutan kolom dok: mini player/disc -> spanduk -> bilah nav. Spanduk selalu menempel di atas bilah nav.
- `MvAppShell.kt`: spanduk dibungkus `AnimatedVisibility` (tinggi mengembang/menciut dari bawah + memudar, pegas
  `spatialFast`/`effectsFast`, snap bila Kurangi gerakan). Tinggi spanduk beranimasi, jadi mini player/disc naik/turun
  mulus mengikutinya. `spacedBy(8.dp)` diganti padding bawah per anak (anak setinggi 0 tidak lagi menambah 8 dp).
- Teks spanduk terakhir (`lastBadState`) dipertahankan selama animasi keluar.
- Pengaturan: disc yang turun ke baris nav kini turun ditambah tinggi spanduk (`bannerPx`) supaya tidak berhenti di atasnya.
- `MvConnectionBanner.kt`: animasi masuk bawaan dihapus (dipegang pemanggil); impor yang tak terpakai dibuang.
- Belum: padding bawah isi halaman tidak ikut bertambah saat spanduk tampil (ujung daftar bisa tertutup spanduk).

## Perbaikan lag animasi spanduk - 2026-11-27
DITULIS dari membaca kode, belum dikompilasi/dicoba/diprofil di perangkat.

- Dugaan penyebab: `expandVertically`/`shrinkVertically` mengubah TINGGI spanduk tiap frame (~0,3 dtk, pegas `spatialFast`).
  Kolom dok rata bawah, jadi tiap frame mini player/disc di atas spanduk ikut di-layout ulang. Di `MiniDock.kt`
  `onGloballyPositioned { dockBounds = ... }` menulis state yang DIBACA di komposisi (`widthDp`, `measureTravel`), jadi seluruh
  mini player (blur kaca 28 dp via `mvBackdropBlur`, banyak `boundsInWindow`) rekomposisi + gambar ulang tiap frame animasi.
  Selain itu `connState` dibaca di komposisi shell, jadi saat koneksi berubah seluruh dok ikut disusun ulang di frame pertama.
- Perbaikan: `MvConnectionBanner.kt` kini punya `BannerSlotState` + `MvConnectionBannerSlot`. Tata letak berubah SEKALI (tinggi penuh
  dipesan/dilepas seketika); gerak masuk/keluar hanya `graphicsLayer`: spanduk (alpha + geser) dan mini player/disc digeser
  pengoreksi `compensationPx()` (= tinggi x (1 - progres)) supaya tidak loncat. Keluar: tinggi baru dilepas setelah animasi selesai.
- `MvAppShell.kt`: `AnimatedVisibility` + `bannerPx` dihapus; `connState` dibaca di dalam slot (bukan di shell); disc Pengaturan memakai `visualPx()`.
- Yang perlu dicek di perangkat: (1) tidak ada loncatan 1 frame saat spanduk pertama kali muncul (tinggi `heightPx` baru
  terukur setelah layout pertama); (2) blur mini player selama ~0,3 dtk memakai posisi tata letak (bukan posisi geser), seharusnya tak terlihat;
  (3) disc di Pengaturan turun pas ke baris nav saat spanduk tampil; (4) Kurangi gerakan = langsung (snap).
- Ukur: `macrobenchmark` JankBenchmark atau Profile GPU Rendering sambil matikan/nyalakan Wi-Fi (build preview/release, bukan debug).

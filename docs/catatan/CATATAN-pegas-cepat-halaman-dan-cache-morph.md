# Pegas cepat transisi halaman + cache bentuk morph sheet (26 Nov 2026)

Belum dikompilasi, belum dijalankan, belum diprofil (tidak ada Gradle/perangkat). Uji di build `preview`/release, bukan debug.

## A. Pegas cepat untuk transisi halaman (pola `NavigationMotion` Metrolist)
- `designsystem/MvTokens.kt`: `MvMotion.spatialFast()` (0.9 / 1400) dan `effectsFast()` (1.0 / 3800). Nilai dari ingatan (M3 standard `fastSpatial`/`fastEffects`), belum dicocokkan dengan sumber. `spatial()`/`effects()` lama tidak diubah dan tetap dipakai tempat lain.
- `shell/PageTransition.kt`: fade, skala, dan geser memakai varian cepat. `scaleOut` pindah dari `effects` ke `spatial` (seperti Metrolist, skala itu gerak, bukan alfa).
- Bila terasa terlalu cepat/kaku: turunkan stiffness `spatialFast` (mis. 1000) atau kembalikan satu per satu ke `spatial()`.

## B. Cache bentuk klip morph sheet pemutar penuh (pola `PlayerSheetOutlineCache` Metrolist)
- `shell/MvAppShell.kt`: `SheetMorphShapeCache` mengembalikan instans `Shape` yang sama selama masukan (progres, kotak mini, origin, ukuran, travel, density) identik. `SheetMorphShape` menyimpan `Outline` per arah tata letak.
- Hemat alokasi hanya pada frame bermasukan sama. Saat progres berubah tiap frame, bentuk tetap dihitung ulang. Jangan harapkan lonjakan fps dari B; ukur dulu.

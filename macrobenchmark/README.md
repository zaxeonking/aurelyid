# macrobenchmark: Baseline Profile hasil ukur + uji jank

DITULIS, belum dikompilasi/dicoba (sandbox tanpa Gradle/SDK/HP). Versi `benchmark`/`uiautomator`/`test-ext-junit` di `libs.versions.toml` bertanda [I].

## Persiapan (sekali)
1. HP Android 13+ (API 33+ tanpa root; API 28-32 butuh root), kabel USB, USB debugging aktif. Xiaomi/HyperOS: aktifkan juga "Instal via USB" dan "Debug USB (pengaturan keamanan)".
2. Pasang build preview: `./gradlew :androidApp:installPreview`.
3. Buka aplikasi sekali, selesaikan Selamat Datang + semua izin, lalu biarkan di Beranda. Jangan hapus data aplikasi sesudahnya.

## Buat Baseline Profile
```
./gradlew :macrobenchmark:connectedPreviewAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.musicverse.macrobenchmark.BaselineProfileGenerator \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=BaselineProfile
```
Hasil: `macrobenchmark/build/outputs/connected_android_test_additional_output/**/BaselineProfileGenerator_generate-baseline-prof.txt`.
Salin isinya ke `androidApp/src/main/baseline-prof.txt` (menggantikan profil tulisan tangan), lalu build ulang preview/release.

## Ukur dampaknya (jank + start)
```
./gradlew :macrobenchmark:connectedPreviewAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.musicverse.macrobenchmark.JankBenchmark
```
Bandingkan `*None` (tanpa profil) dengan `*Partial` (dengan profil): `frameDurationCpuMs` P90/P99 dan `frameOverrunMs` untuk gulir, `timeToInitialDisplayMs` untuk start. Keduanya ditulis ke laporan JSON di folder hasil yang sama.

## Memperluas perjalanan
Edit `Journeys.kt` (`fullJourney`). Pemilih memakai teks/content-description (Inggris + Indonesia); halaman yang tidak ketemu dilewati tanpa gagal. Tambahkan langkah untuk pemutar penuh (putar satu lagu lalu buka pemutar), pencarian, dan sheet agar animasi paling berat ikut masuk profil.

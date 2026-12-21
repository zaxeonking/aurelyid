> **DIGANTIKAN (15 Des 2026)** oleh `CATATAN-transisi-halaman-ala-mochy.md`: ganti halaman kini beranimasi ala Mochy. Bagian `mvIn` tetap mati.

# Buang animasi ganti halaman (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- `shell/PageTransition.kt`: semua pergantian halaman (tab utama MAUPUN halaman dalam/kembali) sekarang tanpa animasi: tanpa geser, skala, pudar. Sebelumnya hanya antar-tab yang tanpa animasi.
- Fungsi `pageDirection` dan konstanta geser/skala dihapus (hanya dipakai di berkas ini). `spatialFast()/effectsFast()` di MvTokens tidak diubah (masih dipakai MvConnectionBanner).
- Tidak disentuh: animasi di dalam halaman (mis. daftar Pustaka yang memudar masuk, nav morph, mini player).

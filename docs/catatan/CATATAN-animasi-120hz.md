# Catatan: animasi 120 Hz

Belum dikompilasi dan belum dilihat di perangkat (tidak ada Gradle/SDK di lingkungan ini). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`, lalu cek di HP 120 Hz.

**Temuan:** semua animasi Compose (`tween`, `spring`, `animate*AsState`, `AnimatedVisibility`, `animateItem`, `infiniteRepeatable`, `withFrameNanos`) otomatis mengikuti laju layar. Yang menahan di 60/90 fps adalah (1) Android tidak diminta memakai mode 120 Hz, dan (2) satu loop terikat `delay(16)`.

**Perubahan**
- `designsystem/MvRefreshRate.kt` (baru): pilih mode layar ber-refresh-rate tertinggi pada resolusi fisik yang sama, set `preferredDisplayModeId` + `preferredRefreshRate`; API 35+ juga `setFrameRateBoostOnTouchEnabled(true)`. Aman di panel 60 Hz (tidak berubah).
- `MainActivity.kt`: panggil `MvRefreshRate.request(this)` di `onCreate` dan `onResume`.
- `ui/player/QueuePanel.kt`: gulir otomatis saat menyeret antrean tidak lagi `delay(16)`; kini satu langkah per frame (`withFrameNanos`) dengan langkah diskalakan oleh selang frame, jadi kecepatan gulir sama di 60/120 Hz.

**Sudah benar, tidak diubah:** `MvBottomNav` (pegas berbasis dt), `KaraokeText` (per frame), gerak mini/disc (`animate`/`Animatable`). `delay(50)` di lirik hanya untuk pergantian baris, bukan gerak.

**Catatan:** `preferredDisplayModeId` hanya preferensi. Mode hemat daya, "Smooth display" mati di pengaturan sistem, atau baterai rendah bisa menurunkan laju. Cek juga ukuran jank di build `preview`/release, bukan debug.

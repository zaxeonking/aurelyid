# Catatan: animasi mini <-> pemutar penuh saat mode Video (podcast) tidak kaku lagi

Belum dikompilasi dan belum dilihat di perangkat (tidak ada Gradle/SDK di lingkungan ini). Jalankan `./gradlew :androidApp:assembleDebug`, lalu cek di HP.

**Gejala (dari rekaman layar):** episode podcast dengan mode Video aktif, buka/tutup pemutar penuh terasa kaku: tidak ada elemen yang "menyambung" mini ke penuh, panggung video hanya ikut tergeser bersama sheet, dan animasi tersendat di awal buka.

**Penyebab**
1. Di mode Video, sampul persegi (yang terbang mini <-> penuh lewat `coverFlight`) disetel alpha 0, sementara `VideoStageFrame` (selebar layar, rasio 16:9) tidak ikut terbang. Hasilnya tidak ada gerak sambung, hanya geseran sheet.
2. Begitu pemutar penuh dibuka dengan mode Video aktif, panggung video langsung dikomposisi di frame pertama animasi: `ExoPlayer.build()` + `prepare()` + prefetch, latar blur 36 dp, dan lapisan feather offscreen, semuanya di thread utama saat sheet mulai bergerak -> hitch di awal.

**Perubahan (`ui/player/FullPlayer.kt`)**
- Sampul persegi tetap tampil dan terbang selama sheet bergerak, juga di mode Video. Video menggantikannya hanya di ujung buka (`stageReveal`: 0 sampai progres 0,8, lalu smoothstep ke 1). Saat ditutup, video memudar lebih dulu dan sampul mendarat di mini player.
- Panggung video + latar blur baru dipasang setelah progres >= 0,72 (`stageLatched`, `STAGE_LATCH_AT`), jadi ExoPlayer tidak dibuat di awal animasi. Sekali terpasang bertahan sampai pemutar penuh ditutup (seretan batal tidak membongkar-pasang video).
- Alpha panggung dan latar blur dibaca di fase gambar (`graphicsLayer`), tanpa rekomposisi per frame.

**Perlu dicek di HP**
- Kemunculan video di ujung buka: bila terasa terlambat, turunkan `STAGE_LATCH_AT` (mis. 0,6) atau awal `stageReveal` (0,8).
- Crossfade sampul persegi -> video lebar di ujung buka; bila terlalu terlihat, sempitkan rentang `stageReveal`.
- Jika masih berat di HP lemah, set `FEATHER_VIDEO_EDGES = false` di `VideoMode.kt`.

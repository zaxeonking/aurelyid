# Stage 12 — Ambient Mode di menu garis tiga

Perubahan:
- Mode Ambient dipindahkan ke daftar tindakan yang dibuka langsung dari tombol garis tiga pada Full Player (`moreControls`).
- Memilih Mode Ambient langsung menutup sheet menu dan membuka overlay Ambient.
- Entri Mode Ambient dihapus dari sheet Pengaturan Suara.
- Pengaturan Suara tetap memuat output/volume, Crossfade (jika didukung), Equalizer, dan Kecepatan Putar.
- Equalizer dari menu garis tiga tetap membuka Pengaturan Suara seperti sebelumnya.

File utama:
`androidApp/src/main/kotlin/com/musicverse/app/ui/player/PlayerSheets.kt`

Validasi: perubahan sumber diperiksa secara statis. Build Gradle dan pengujian perangkat belum dijalankan.

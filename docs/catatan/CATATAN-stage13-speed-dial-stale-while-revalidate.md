# Stage 13 — Speed Dial stale-while-revalidate

## Perubahan

- Speed Dial tidak lagi diganti skeleton ketika Quick picks sedang dihitung ulang jika kartu Speed Dial lama masih tersedia.
- Konten terakhir tetap tampil selama proses refresh berlangsung di belakang layar.
- Skeleton hanya ditampilkan pada pemuatan pertama ketika belum ada konten Speed Dial yang dapat dipakai.

## Implementasi

`HomeScreen.kt` kini menghitung `hasSpeedDialContent` dari blok yang sudah dibentuk. `dialLoading` hanya aktif jika Quick picks sedang dimuat dan belum ada blok Speed Dial yang bisa ditampilkan.

## Catatan pengujian

Arsip diperiksa integritas ZIP-nya. Build Gradle dan pengujian perangkat belum dijalankan.

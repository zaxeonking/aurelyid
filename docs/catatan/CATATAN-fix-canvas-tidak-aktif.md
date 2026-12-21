# Perbaikan Canvas tidak aktif (15 Desember 2026)

## Penyebab
`AppRoot` memanggil `rememberAnimatedCoverUrl()` sebelum `CompositionLocalProvider` memasang `LocalAnimatedCovers`. Akibatnya, `LocalAnimatedCovers.current` bernilai `null`, sehingga pencarian URL Canvas tidak pernah dijalankan dan `canvasUrl` selalu `null`.

## Perbaikan
- `rememberAnimatedCoverUrl()` menerima parameter `repository` opsional.
- Pemanggilan di `AppRoot` meneruskan `app.animatedCovers` secara langsung.
- Pemanggilan lain tetap dapat memakai `LocalAnimatedCovers` sebagai fallback.

## Catatan perilaku
- Fitur tetap menghormati pengaturan aksesibilitas `Kurangi gerakan`; jika aktif, video sampul tidak diputar.
- Canvas Spotify hanya tersedia untuk lagu yang memang memiliki Canvas dan endpoint/sesi sumber yang berfungsi. Lagu tanpa Canvas akan tetap memakai sampul statis atau sumber video cadangan jika cocok.

## Pengujian
- Pemeriksaan statis: pemanggilan di `AppRoot` kini memasok repository secara eksplisit.
- Pemeriksaan build Gradle belum dapat dilakukan karena proyek ZIP tidak menyertakan `gradlew` dan lingkungan ini tidak memiliki Gradle.

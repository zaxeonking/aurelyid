# MusicVerse Listen Together — Build Fix v25

## Perbaikan dari log CI
- Menambahkan import `fillMaxSize` pada `TogetherLobby.kt`.
- Mengganti import Coil 2 (`coil.compose.AsyncImage`) menjadi namespace Coil 3 (`coil3.compose.AsyncImage`), sesuai dependency `io.coil-kt.coil3:coil-compose:3.3.0` yang sudah ada di version catalog dan `androidApp/build.gradle.kts`.
- Memindahkan `textAlign = TextAlign.Center` ke dalam `TextStyle.copy(...)` pada dua pemanggilan `BasicText` dialog QR.
- Mengganti nama variabel lokal `context` menjadi `appContext` di `RoomPage` untuk menghindari benturan parsing dengan sintaks context function Kotlin pada pemanggilan tombol salin QR.

## Status verifikasi
- Struktur ZIP dipertahankan: semua file project berada langsung di root ZIP, tanpa folder pembungkus.
- Pemeriksaan statis perubahan dan integritas arsip dilakukan.
- Build Gradle belum dijalankan di lingkungan ini. Jalankan workflow APK lagi untuk memastikan tidak ada error kompilasi lanjutan.

## Perbaikan tambahan (buildfix2)
- `RoomPage` masih memakai `context` di dua tempat setelah variabelnya diganti nama menjadi `appContext`: tombol Bagikan (`sendLinkText`) dan laporan debug (`packageManager`/`packageName`). Keduanya kini memakai `appContext` (sebelumnya error `Unresolved reference: context`).
- Pemeriksaan statis: seluruh `R.string.*` yang dipakai kode Together ada di `values/strings.xml`; kurung/kurawal seimbang. Build Gradle tetap belum dijalankan di lingkungan ini.
- Blok dialog QR (`if (showInviteQr) { ... }`) tadinya terselip di akhir `QueueCard`, bukan `RoomPage`, sehingga `showInviteQr`, `s`, `appContext`, `linkCopied` tidak terjangkau (error CI baris 1049–1066). Blok dipindah ke akhir `RoomPage`.
- Lint `ExtraTranslation`: `together_send`, `together_cancel`, `together_done` ada di `values-id` tapi tidak ada di `values` dan tidak dipakai di kode; dihapus dari `values-id`.

## buildfix5: Monochrome dihapus
- Dihapus: `MonochromeSourcePlugin.kt`, `MonochromeActivationScreen.kt`, rute/entri pengaturan `Monochrome` (AppRoute, AppRoot, SettingsHubScreen, ShellLabels), dua string `settings_*_monochrome`.
- `SourceMatcher`: jalur "FLAC lossless dulu (maks 6 dtk)" dan parameter `losslessOnly` dibuang. Urutan sumber sekarang: YouTube Music, YouTube, JioSaavn (Apple Podcasts hanya episode podcast).
- Belum diubah: pemilihan kandidat audio dan mode `Scaled` pada `LyricTiming.kt` (menunggu data stream info MusicVerse).

## buildfix6: Cari manual menampilkan selisih durasi
- Daftar "Pilih sumber yang benar" kini menambahkan selisih durasi terhadap lagu (mis. `+6 dtk dari lagu`) bila beda 3 detik atau lebih. Alasan: Yellow di rekaman dipakai dari pin manual ke video YouTube 272,2 dtk, sedangkan lirik/versi lagu 266 dtk.

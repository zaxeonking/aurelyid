# Pemutar penuh: Canvas selebar layar, lirik di atas seek bar, pil Audio|Video tetap (23 Nov 2026)
Belum dikompilasi/diuji di perangkat.

1. **Sampul bergerak (Canvas) selebar layar**: `rememberAnimatedCoverUrl` + `AnimatedCoverStage` (ui/image/AnimatedCoverView.kt). Pencarian Canvas
   diangkat ke AppRoot (`canvasUrl`) dan diberikan ke `MvFullPlayer`; `CoverWithGlow` menggelar klipnya selebar layar (`bleedHorizontal`),
   tinggi penuh blok sampul, dipangkas tengah, tanpa sudut membulat. Sampul diam tetap di bawahnya (terlihat sampai bingkai pertama).
   Mode Video dipilih = Canvas dibuang (satu pemutar saja).
2. **Baris lirik di atas seek bar** kini tampil juga di mode Audio (dulu hanya saat Video); disembunyikan saat panel lirik besar terbuka dan untuk podcast.
3. **Pil Audio | Video** tidak lagi pudar otomatis (dulu hilang 1,5 dtk setelah dibuka). Bila Canvas aktif, pil dipasang di panggung Canvas.
4. **Pencari klip** (`pickMusicVideo`) lebih longgar: judul tanpa "official video" diterima bila dari kanal artisnya sendiri
   (bukan kanal "- Topic"); yang berpenanda tetap diutamakan. Tes disesuaikan + 1 tes baru.

Perlu dicek: lirik kini dimuat sejak ada lagu aktif (`rememberMiniLyricLine` di AppRoot tidak lagi menunggu mode Video); tampilan Canvas
selebar layar di HP berlayar pendek; pil tetap tak muncul bila lagu memang tak punya klip resmi yang cocok.

## Susulan: episode podcast di playlist dikenali sebagai lagu biasa
Penyebab: menambah lagu ke playlist buatan menyalinnya dengan id baru (`<uid>-track`), jadi awalan `ytpod:` hilang dan pemutar penuh
mengira lagu biasa (ikon mic lirik muncul, tanpa pil Audio|Video). Sekarang AppRoot menurunkan `episodeTrackId`: episode dikenali dari
id `ytpod:`, identitasnya (tautan) tercatat sebagai episode (`episodeIdentities`), atau ada di playlist bertanda podcast; id videonya
diambil dari tautan `watch?v=`. Hasilnya dipakai untuk mode Video, `lyricsEnabled` (ikon mic hilang), dan baris lirik (tidak tampil).
Batas: episode di playlist yang TIDAK bertanda podcast dan belum pernah dicatat/diputar dari hasil cari tetap dianggap lagu biasa
(tandai playlistnya sebagai podcast di Pustaka).

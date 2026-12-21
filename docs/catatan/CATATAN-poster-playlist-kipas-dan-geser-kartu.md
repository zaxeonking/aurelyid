# Poster playlist kipas + perbaikan geser kartu (27 Nov 2026, belum dikompilasi/diuji di HP)

## Poster playlist
- Baru `androidApp/.../ui/library/PlaylistPoster.kt`: poster 1200x630 (dirender 2x): tiga sampul (tengah tegak, kiri-kanan miring 9 derajat), judul, "N lagu".
  Ukuran sama dengan gambar pratinjau tautan, jadi poster di aplikasi = gambar di link.
- Ganti latar: `POSTER_BACKDROP` (`BlurredCover` | `Paper`) di `PlaylistPoster.kt`; samakan `BACKDROP` di `web/api/og.mjs`.
- `SharePosterPreview.kt`: playlist memakai poster ini (lebar penuh, rasio 1200:630); lagu tunggal tetap kartu 9:16 lama.
- `ShareCard.kt`: `backdrop()` menerima `outW/outH` (bawaan tetap 1080x1920).
- Web: `web-share/og.mjs` = salinan acuan; versi yang dipasang ada di repo web (`api/og.mjs`, `api/_share.mjs` + `covers`). Satori tidak mendukung blur,
  jadi latar di link = sampul diperbesar + gelap (bukan buram).

## Geser kartu (pilih)
- `SwipeableRow.kt`: kartu yang digeser `zIndex(1f)` (tidak lagi tertimpa kartu tetangga) dan diberi alas solid `c.card` (tidak tembus pandang).

## Masih terbuka
- Galat "link server rejected this app's access key": `SUPABASE_SHARE_KEY` di `gradle.properties` ditolak Supabase (harus kunci publik `sb_publishable_...` dari proyek yang benar).

## Crash "Corner size in Px can't be negative (NaN)" (27 Nov 2026)
- Penyebab (paling mungkin; trace R8 tanpa nama): `MiniDock` menghitung `startRadiusDp = 12f / (coverDp / BUBBLE_SIZE)`. Bila sampul mini belum terukur
  (lebar 0), hasilnya Infinity; di `MiniRollDisc` `Infinity * grow(0)` = NaN -> `RoundedCornerShape(NaN)` melempar galat di thread utama.
- Perbaikan: `MiniDock.kt` (dua tempat) memakai 12f bila `coverDp <= 0`; `MiniRollDisc.kt` membersihkan `k`, `startRadiusDp`, `grow`, dan radius akhir
  (tidak terhingga/NaN/negatif -> nilai aman). Belum dikompilasi/diuji; gejala hanya muncul saat gulungan/terbang disc mini-player.

## Animasi laci menu (HomeMenuDrawer) lebih luwes (27 Nov 2026, belum dicoba di HP)
Dari rekaman layar: pil sorot pindah antar menu hampir tanpa gerak (pegas 1.0/900 dan 0.9/520 = 2-3 frame), warna teks berganti seketika
sebelum pil tiba, dan buka/tutup laci memakai tween.
- `DrawerHighlight.moveTo` (`HomeHeader.kt`): jari 0.78/650, tanpa jari 0.68/300 (sedikit memantul, meluncur).
- `DrawerRow`: warna ikon+teks dianimasikan dengan pegas 1.0/380 (sebelumnya langsung berubah).
- Buka laci pegas 1.0/380, tutup 1.0/480 (kritis, tidak melewati tepi); mode kurangi gerak = langsung.
- Penyetelan: ubah angka stiffness/damping di tiga tempat itu bila terasa terlalu memantul/lambat.

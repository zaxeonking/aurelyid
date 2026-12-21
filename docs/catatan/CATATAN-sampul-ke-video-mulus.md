# Catatan: transisi sampul -> video dimulus-kan (18 Des 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug`.

## Gejala
Ketuk pil Video di pemutar penuh: terasa glitch (berganti bentuk, berkedip, layar sempat diam).

## Penyebab (jalur ketuk Video saat pemutar sudah terbuka penuh)
1. `FlagshipCover` (sampul PENUH tepi ke tepi, tanpa sudut bulat) memudar keluar 250 ms.
2. Seketika `CoverWithGlow` memasang sampul BULAT berjarak samping di tempat lain dengan alpha 1 = bentuk/ukuran berganti mendadak.
3. Latar buram sampul penuh ikut hilang, latar buram panggung baru muncul SETELAH bingkai pertama video tiba = celah.
4. Sampul bulat (alpha `1-r`) dan video (alpha `r`) saling memudar bersamaan; di tengah keduanya setengah tembus, latar terlihat = kedip.
5. Pil Audio | Video lenyap begitu diketuk selagi video memuat: tidak ada tanda apa pun sampai bingkai pertama.

## Perbaikan (`ui/player/FullPlayer.kt`, `ui/player/VideoMode.kt`)
- `swapInPlace`: video dipilih saat sheet sudah >= `SHEET_SETTLED_AT` (0,98) = "ketuk di tempat". Dihitung sekali per perubahan
  `wantVideo` (`remember(wantVideoNow)`), progres dibaca lewat `Snapshot.withoutReadObservation` (tanpa rekomposisi per frame).
- Sampul penuh TETAP terpasang dan opak sampai video hampir penuh: alpha `flagshipAlpha(r)` = 1 sampai r 0,85, baru melebur di 15%
  terakhir. Video memudar masuk DI ATAS sampul opak, jadi tidak ada celah tembus. Setelah `videoCovered` (r >= 0,995) sampul penuh
  dilepas dari komposisi (satu kali, lewat `derivedStateOf`), jadi tidak ada dekoder/komposisi ganda yang tertinggal.
- Arah sebaliknya (Video -> Audio): sampul penuh langsung opak di bawah video yang memudar (r turun dari 1 melewati 0,85 dalam
  ~70 ms), bukan fade-in 400 ms yang dulu menimbulkan celah.
- `AnimatedVisibility` sampul sekarang hanya untuk buka/tutup lirik (fade masuk 160 ms bila video dipilih, 400 ms selain itu).
- Sampul bulat di `CoverWithGlow` pada jalur ini: alpha `(1 - stageReveal(progres)) * r` = 0 saat sheet terbuka penuh, muncul
  hanya saat sheet ditutup dari mode Video (terbang ke mini player, sama seperti sebelumnya). Cahaya aksen di belakangnya ikut `r`.
- Pil Audio | Video tetap tampil selama memuat (`VideoModePill(whileLoading = true)`: segmen Video berputar, bisa dibatalkan dengan
  mengetuk Audio) dan pudar saat bingkai pertama tiba (pil panggung video mengambil alih).

## Tidak berubah
- Jalur BUKA pemutar dengan video yang sudah menyala (mis. lagu hasil filter Video/podcast): `swapInPlace` = false, sampul bulat
  penerbang + `LocalFlightMotion` bekerja persis seperti sebelumnya.
- `VideoModePill` di slot sampul `AppRoot` (default `whileLoading = false`) tetap hilang begitu video dipilih.
- Waktu `videoReveal` (480 ms), skala 0,96 -> 1 pada video, `feather` tepi video.

## Bila masih terasa
- Kurangi/ubah `0.85f` di `flagshipAlpha` (makin kecil = sampul mulai melebur lebih awal, risiko celah naik tipis).
- Video bisa terlihat "menyala" dari gelap bila dekoder lambat: itu `VideoCoverSurface` (fade 220 ms sendiri) yang berlipat dengan `videoReveal`;
  bila mau, samakan keduanya jadi satu fade.

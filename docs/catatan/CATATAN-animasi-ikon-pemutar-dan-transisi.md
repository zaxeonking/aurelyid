# Animasi ikon pemutar penuh + transisi sampul↔lirik + pemutar penuh↔ambient

Belum dikompilasi/dilihat di perangkat (tidak ada Gradle di lingkungan ini). Jalankan `./gradlew :androidApp:assembleDebug`.

## Gerak ikon saat dipakai (`MvIconFx`, `Modifier.mvIconFx(fx, tick)` di `MvMotionKit.kt`)
| Ikon | Gerak |
|---|---|
| Jam alarm (timer tidur) | bergoyang meredam (Wiggle) |
| Sebelumnya / Berikutnya | meluncur keluar searah tombol + memudar, masuk dari sisi seberang (SkipBack/SkipNext) |
| Putar/Jeda | membesar sekejap (Pop) di atas pertukaran ikon yang sudah ada |
| Acak | bergeser searah panah, keluar dari tepi lalu masuk lagi dari sisi seberang (Wrap), tidak berputar |
| Ulang | berputar 1x melambat (Spin) |
| Mikrofon (lirik), hati, layar penuh lirik | Pop |
| Pengaturan suara (garis tiga), titik tiga | berputar 180° (Tilt) |
| Panah turun (tutup) | turun sedikit (Drop) |
| Bar Berikutnya | ikon daftar Pop, panah naik Rise |

`tick` dinaikkan di klik. Kurangi gerakan: semua mati. Parameter baru `fx` ada di `MvIconButton`, `MvTransportButton`, `MvToggleControl`.

## Transisi
- **Sampul -> lirik** (`FullPlayer.kt`, `AnimatedContent` "coverLyricsSwap"): sampul mengecil ke 0,88 + memudar, lirik naik 28 dp + membesar dari 0,94 + memudar masuk (terlambat 90 ms). Kebalikannya: lirik turun/memudar, sampul mekar dari 0,86.
- **Pemutar penuh -> ambient** (`AppRoot.kt`): `AnimatedVisibility` fade 520 ms + zoom 1,06 -> 1; keluar fade 420 ms + zoom ke 1,04. Bar sistem baru kembali setelah animasi keluar selesai (efek samping `DisposableEffect` di ambient).

## Perlu dicek di perangkat
- Lirik sempat tampil di dalam transisi: pastikan `LyricsPanel` tidak berkedip saat dimasukkan/dikeluarkan.
- Sampul terbang (mini -> penuh) memakai `fullCover` terukur; selama transisi sampul <-> lirik pengukuran tetap berjalan.

## Animasi ikon di seluruh aplikasi (otomatis)
`mvAutoFx(icon)` memilih gerak dari nama ikon, dipakai default oleh `MvIconButton`, `MvRoundAction`, `HeroRoundButton`:
acak = membalik; ulang/muat ulang = berputar; gear, ⋮, +, X = berputar 180°; panah kembali = mendorong ke kiri; unduh/panah bawah = turun;
panah atas/pegangan = naik; sampah/alarm/timer/pensil = bergoyang; selainnya (putar, cari, ⋯, hati, dll.) = membesar sekejap.
Tombol lain: bar kembali header (panah dorong kiri), bottom nav (Beranda naik, Jelajah berputar, Pustaka bergoyang, Unduhan turun; dipicu saat tab menjadi terpilih),
pegangan geser Playlist saya (membesar saat mulai digeser). Isi parameter `fx` untuk menimpa gerak bawaan.
Ikon polos `MvIcon` yang bukan tombol tidak dianimasikan.

## Perbaikan defensif: isi halaman meluber ke header (playlist saya)
Gejala (screenshot): judul "MusicVerse" terpotong separuh bawah + garis/lengkung abu-abu di atas kolase sampul. Penyebab pasti belum terbukti.
`MvAppShell.kt`: area halaman kini `clipToBounds()`, header diberi `zIndex(1f)` + latar `bg`. Bila masih muncul, kirim rekaman layar / langkah muncul.

## Bagikan rekap sebagai GAMBAR (bukan teks)
`ui/recap/RecapShareCard.kt` (baru): kartu 9:16 (1080x1920) digambar dengan Canvas lalu dibagikan sebagai PNG lewat FileProvider `.share` (cache `share/`, sama dengan kartu "Sedang diputar").
Isi: gradasi warna per tipe pendengar (tiap tipe punya palet sendiri) + sampul lagu teratas diburamkan di latar, cincin & titik dekoratif, angka putaran raksasa + lencana waktu dengar,
perbandingan periode sebelumnya, panel tipe pendengar (emoji + deskripsi), baris angka ringkas, 3 lagu teratas dengan sampul, artis teratas, diagram batang 7 hari (hari tersibuk disorot).
`FooterActions` di `RecapScreen.kt`: tombol Bagikan membuat gambar (tombol berubah "Menyiapkan gambar rekap…"); bila gagal -> jatuh ke teks lama. Teks kartu = string `recap_card_*`.
`ShareCard.kt`: `loadCover`, `averageColor`, `backdrop`, `brighten` jadi `internal` agar dipakai ulang.
Belum dikompilasi/dilihat di perangkat: jarak vertikal dihitung (cek di HP: judul lagu panjang, artis 2 baris, tanpa perbandingan/streak, font emoji).

## Pencarian terakhir hanya untuk lagu
`SearchModel.submit`: mode Artis tidak lagi memanggil `remember`; `pickRecent` di mode Artis juga tidak mencatat. Entri artis yang sudah terlanjur tersimpan tidak dihapus otomatis (ketuk "Hapus" pada riwayat).

## Ikon Acak: panah mengulang dari sisi seberang (Wrap)
`MvIconFx.Flip` diganti `MvIconFx.Wrap` (`MvMotionKit.kt`). Isi ikon digambar dua kali dengan `drawWithContent` + `clipRect`: satu bergeser keluar di kanan, satu masuk dari kiri. Berlaku untuk semua ikon Acak (`mvAutoFx` mengenali "shuffle"/"arrowrightleft", plus `PlayerControls.kt`). Kurangi gerakan: mati seperti efek lain. Belum dikompilasi/dilihat di perangkat.

## Penanda butir laci (menu samping) lebih jelas
`ui/home/HomeHeader.kt`, kapsul sorot laci: ditambah isi aksen 10% dan garis tepi 2 dp aksen 70% (sebelumnya hanya garis tipis bawaan permukaan `Raised`). Ikut memudar/berpindah bersama kapsul. Belum dikompilasi/dilihat di perangkat; kalau kurang tebal, ubah `2.dp` / `0.70f`.

## Laci: langsung geser tanpa tahan + sorotan lebih halus
`HomeHeader.kt`: `drawerScrubGesture` tidak lagi menunggu tahan 160 ms; menyentuh butir langsung menyorotnya, menggeser langsung memindahkan sorotan, dilepas = buka butir (juga menggantikan ketuk). Jika daftar bisa digulir (layar pendek) dan jari bergeser tegak sebelum pindah butir, sentuhan diserahkan ke gulir biasa. Pegas sorotan: saat jari di atas butir `damping 1.0 / stiffness 900` (tanpa memantul, menempel di jari), tanpa jari `0.9 / 520`; zoom butir + kapsul `0.85 / 600` (sebelumnya 0.62 yang memantul). Belum dikompilasi/dilihat di perangkat.

## Artis di pemutar penuh bisa ditekan
Baru: `ui/player/PlayerArtistLine.kt`. Baris artis di bawah judul (tampilan biasa, huruf besar) dan di baris info mode lirik layar penuh sekarang bisa ditekan. Lagu beberapa artis ("A, B") tetap satu baris; yang dibuka = nama di bawah jari (`splitArtists`).
`MvFullPlayer(onOpenArtist)` -> `AppRoot.kt`: cari nama lewat `searchModel.artistMatches` (maks 3 dtk), ambil yang namanya sama (atau hasil pertama), `searchModel.open(ArtistOpen.Profile(...))`, tutup pemutar, `navigate(AppRoute.Search())`. Tidak ketemu/lambat = jatuh ke `ArtistOpen.ByName` (daftar artis, seperti Beranda). Aksesibilitas: peran tombol, membuka artis pertama. Belum dikompilasi/dilihat di perangkat.

## Unduhan: titik tiga + penanda lagu yang sedang diputar
- `DownloadedSection.kt`: dua tombol di baris lagu (pindah ke playlist + hapus) diganti SATU tombol titik tiga (`MvIcons.MoreVertical`) yang membuka menu baris yang sama dengan tahan-lama (`DownloadRowMenu`: putar, pindahkan ke playlist, cari sumber manual, hapus). Tombol putar tetap ada.
- Baru `DownloadsNowPlaying.kt`: lagu yang sedang diputar ditandai di daftar terunduh dan folder Lokal seperti Playlist saya: judul beraksen, lapisan gelap + bar equalizer (atau spinner saat memuat) di sampul. Pencocokan `makeSongMatcher` (id/tautan/judul+artis), jadi tetap terbaca walau lagu diputar dari layar lain.
- Baris/tombol putar pada lagu yang sedang aktif = jeda/lanjut (`UserAction.TogglePlayPause`), ikonnya jadi jeda saat memutar; tidak lagi memulai ulang. Lagu lain tetap memutar kelompok dari baris itu.
- `DownloadsScreen(playback, onTogglePlayPause)` diisi `AppRoot.kt` dari `playerSnapshot.state`. String baru `dl_row_pause`. Belum dikompilasi/dilihat di perangkat.

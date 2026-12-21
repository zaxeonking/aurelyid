# Transisi halaman ala Mochy: halaman tumbuh dari kartu (15 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`, uji di build
release/preview (bukan debug) karena ini animasi.

Menggantikan `CATATAN-tanpa-animasi-ganti-halaman.md` (ganti halaman tanpa animasi). `mvIn` / item muncul bertahap TETAP mati
(`CATATAN-hapus-animasi-muncul-halaman.md` tidak diubah).

## Perilaku
- **Detail playlist (`AppRoute.MyPlaylist`) dibuka dari sampul**: halaman TUMBUH dari kartu yang diketuk (container transform),
  menyusut kembali ke kartu itu saat Kembali. Halaman asal mundur ke skala 0,92 dan meredup ke 0,45, lalu maju lagi saat kembali.
  - Buka: pegas lembut 0,88 / 150 (~0,6 dtk, bisa diinterupsi). Tutup: tween 560 ms, kurva (0,4, 0, 0,1, 1). Angka sama dengan Mochy.
  - Sudut membulat dari radius sampul ke 0 (area halaman persegi), dihitung dari batas hidup, bukan jam animasi sendiri.
  - Kartu asal yang sudah dipasangi: sampul grid + baris daftar Pustaka (playlist sendiri, termasuk Lagu Disukai), daftar Podcast,
    petak Speed dial Beranda untuk playlist sendiri yang dipinkan.
- **Perpindahan lain** (antar tab, Pengaturan, Riwayat, dst., atau playlist yang dibuka dari tempat tanpa kartu seperti sidebar):
  geser 1/8 lebar + pudar, pegas 0,92 / 420 (geser) dan 1,0 / 480 (pudar) = `MochyMotion.NavSlide/NavFade`.
  Arah: antar tab utama menurut urutan tab; selain itu tumpukan lebih dalam = maju, lebih dangkal = Kembali.
- **Kurangi gerak** (`MvTheme.motion.reduce`): ganti halaman langsung, tanpa animasi apa pun.

## Berkas
- BARU `designsystem/MvContainerTransform.kt`: `Modifier.mvContainerSource(key, cornerRadius)` (kartu) dan `Modifier.mvContainerTarget(key)`
  (akar halaman), port `ContainerTransform.kt` Mochy. Tanpa NavHost: "layar tempat kartu berada" = kunci halaman
  (`LocalMvPageKey`), "halaman asal" = `LocalMvPageFrom`, keduanya diberikan `PageTransition`. Kunci morph terlingkup
  `playlist-<id>@<halaman>` supaya kartu Beranda dan Pustaka untuk playlist sama tak pernah saling morph saat ganti tab.
  Playlist yang sama tampil di beberapa kartu: kartu yang disentuh jari yang jadi asal (pointer Initial, tidak mengonsumsi).
- DIUBAH `shell/PageTransition.kt`: `SharedTransitionLayout` + `AnimatedContent` bertransisi sungguhan; parameter baru `depth`.
  `coverKeyOf(route)` = kunci sampul halaman (kini hanya `MyPlaylist`; tambah rute lain di sini bila perlu).
- DIUBAH `shell/MvAppShell.kt`: `PageArea` meneruskan `state.stack.size` sebagai `depth` (dua pemanggilan).
- DIUBAH `ui/library/LibraryScreen.kt` (`Tile`, `ListItem`, `playlistTransformKey`), `ui/library/PodcastsScreen.kt`, `ui/home/HomeGrids.kt`
  (`HomeTile`): parameter `transformKey` + `mvContainerSource` di sampul.

## Perlu diketahui
- Morph HANYA bila saat halaman dibuka ada kartu berkunci sama yang sedang tersusun di halaman asal. Bila tidak (tautan dalam, sidebar,
  kartu tergulir keluar, playlist tersimpan lewat Jelajah), halaman memakai geser + pudar biasa. Keputusan diambil di `pageSpec()`
  lewat `MvContainerRegistry.hasSource` (buka) / `targetMatched` (kembali).
- Overlay morph dipotong di batas area halaman (di bawah header, di atas bilah nav/dok), jadi halaman tumbuh sampai penuh area itu,
  tidak sampai ke bawah status bar. Latar halaman digambar pekat HANYA selama morph (`drawBehind` + `isTransitionActive`).
- Tab utama kini menyusun halaman lama + baru bersamaan selama transisi (alasan dulu dimatikan: frame berat). Bila terasa berat di
  perangkat lemah: `ANIMATE_TAB_SWITCH = false` di `PageTransition.kt` mengembalikan pindah tab langsung; transisi kartu tak terpengaruh.
- Belum dipasangi kartu: baris "Album tersimpan" di Jelajah (`MvTrackRow` tanpa slot sampul), sidebar layar lebar, Beranda selain Speed dial.
  Cukup tambah `Modifier.mvContainerSource("playlist-<id>")` pada sampulnya.
- Tidak disentuh: geser-kembali prediktif (halaman ikut jari), sheet pemutar mini <-> penuh, bottom nav, toast.

## Perlu dicek di HP
- Ketuk Lagu Disukai di Pustaka (daftar dan grid) dan petak Speed dial: halaman tumbuh dari sampul, bukan dari tempat lain.
- Kembali: menyusut tepat ke sampul yang tadi diketuk; bila sampul sudah tergulir keluar, hanya geser + pudar (tidak crash).
- Ganti tab cepat berulang kali, dan Kembali saat transisi belum selesai (pegas bisa diinterupsi).
- Sudut sampul: radius awal 6 dp (grid/daftar) dan 12 dp (Speed dial) bisa disetel lewat parameter `cornerRadius`.
- `getClipPath` memakai nama parameter `sharedContentState`; bila compiler memperingatkan nama beda dengan versi Compose terpasang, abaikan atau samakan.

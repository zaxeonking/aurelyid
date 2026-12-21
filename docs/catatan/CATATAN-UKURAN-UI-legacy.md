# Penyamaan ukuran UI dengan legacy (web 0.5.54.7)

Belum dikompilasi dan belum dilihat di layar (tidak ada Gradle/SDK di lingkungan ini). Jalankan build dan cek di HP.

| Komponen | Sebelum | Sesudah (= legacy) | File |
|---|---|---|---|
| Disc/gelembung | 88 dp | 72 dp | shared/.../playerui/MiniGesture.kt (`BUBBLE_SIZE`) |
| Cincin progres disc | 4 dp | 3 dp | ui/player/MiniPlayer.kt |
| Lubang tengah disc | 20 / 36 dp | 16 / 28 dp (ikon 16) | ui/player/MiniPlayer.kt |
| Sampul mini player | 56 dp | 44 dp | ui/player/MiniPlayer.kt |
| Judul mini player | 17 sp | 15,2 sp (`cardTitle`) | ui/player/MiniPlayer.kt |
| Artis mini player | 14 sp | 12 sp (`caption`) | ui/player/MiniPlayer.kt |
| Tombol play mini | 60 dp, ikon 26 | 44 dp, ikon 20 | ui/player/MiniPlayer.kt |
| Lirik di mini player | 16 sp | 14 sp | ui/player/MiniPlayer.kt |
| Judul lagu pemutar penuh | 28 sp | ~~18 sp~~ KELIRU, dikoreksi di putaran 3 (26,4 sp) | ui/player/FullPlayer.kt |
| Radius sampul pemutar penuh | 32 dp | 28 dp | ui/player/FullPlayer.kt |
| Bar "Berikutnya" | padding 16, teks 14, ikon 24, radius 28 | padding 12, teks 16 SemiBold, ikon 20, radius 32 | ui/player/FullPlayer.kt |
| Sampul baris antrean | 66 dp | 44 dp | ui/player/QueuePanel.kt |
| Tombol "Putar semua" | 62 dp, ikon 30 | 56 dp, ikon 24 | ui/search/TrackResultsSection.kt |

Sudah sama dengan legacy, tidak diubah: bottom nav, token teks (`MvType`), tombol bulat 44/56, kontrol pemutar penuh (Xl), baris lagu.
Ruang bawah konten dengan kartu (`CONTENT_BOTTOM_WITH_CARD_DP` = 208 dp) tidak diubah karena itu angka legacy.

## Putaran 2: audit semua layar
Beranda dan shell: sudah sama dengan legacy, tidak ada yang diubah.
Pustaka: subjudul 15->14 sp; tab ikon bulat 48x40->44x36 dp (ikon 16); chip/tombol teks 16->14 sp, padding 16 dp; judul baris playlist 18->16 sp; ikon hati/pin 16 dp. (LibraryScreen.kt)
Unduhan: header grup ikon 28->20 dp, judul 20->18 sp, ringkasan 15->12 sp, chevron 20 dp (DownloadedSection.kt, LocalFolderSection.kt); ringkasan 16->14 sp dan baris tautan pengaturan diperkecil (DownloadsScreen.kt).
Pengaturan/Tema: saklar 44x26->40x24 dp (MvSettingRow.kt, ThemeScreen.kt); segmen tinggi 40->36 dp; kartu tema radius 16->12 dp.
Seek bar pemutar penuh: jempol 16->12 dp, trek 4->6 dp (SeekBar.kt).
Segmen 36 dp berada di bawah target sentuh 44 dp (aturan D19-2) karena mengikuti legacy `h-9`.

## Putaran 3: audit mendalam (font, tinggi baris, dll.)
Belum dikompilasi dan belum dilihat di layar. Perubahan berasal dari membandingkan kode web 0.5.54.7 dengan Compose.

Koreksi: 18 sp/aksen/14 sp di web hanya baris mode *lirik layar penuh*. Mode normal: judul 26,4 sp (1,65rem) bold, maks. 2 baris, artis 16 sp Medium HURUF KAPITAL tracking +0,025em.

Sistemik (MvTokens.kt): `lineHeight` ditambahkan mengikuti Tailwind (12->16, 14->20, 16->24, 18->28, 20->28, 30->36 sp); `letterSpacing` -0,025em untuk cardTitle dan rowTitleHome. Override `fontSize` yang mewarisi lineHeight tetap diberi lineHeight sendiri (HomeHeader, LyricsPanel, MvLogoMark, HomeSections).

Per komponen:
- Pemutar penuh: padding samping 20->24 dp; tombol ikon 44->48 dp; chevron 24->32 dp (MvIconButton kini punya `boxSize`/`iconSize`); judul tajuk SemiBold.
- Judul halaman: Cari 30->24 sp; Playlist saya 30->24 sp; Pustaka 24->30 sp.
- Mini player: bentuk daun 30,4/14,4 dp; garis tepi aksen 45%->25%; radius sampul 6->12 dp.
- Seek bar: waktu sebaris 14->12 sp (waktu di atas trek tetap 14).
- Baris pengaturan: radius 12->8 dp; ikon 24->16 dp; label Medium->Normal; jarak label-hint 2->0.
- Empty state: ikon->judul 8->16 dp (ringkas 12); judul->deskripsi 8->4 dp; aksi 24 dp (ringkas 16).
- Judul kartu Beranda: lineHeight 1,15->1,25em, tracking -0,025em.

Belum diubah (butuh keputusan/cek di layar):
- Padding kartu mini player (web 12/10 dp vs Compose 8/4; handle ikut di dalam padding Compose).
- ~~Warna latar baris pengaturan~~ (selesai di putaran 4).
- ~~DM Sans belum dibundel~~ (selesai putaran 4); Bricolage masih hanya 400/700 statis tanpa sumbu opsz.
- ~~Judul halaman Pengaturan~~ (selesai putaran 4, 8 halaman; Legal tetap Bricolage).
- Skala Kecil/Besar: web tidak menskalakan nilai px literal, Compose menskalakan semuanya.
- Layar Unduhan, Equalizer, Backup, Update, Lirik, Antrean, hasil pencarian belum diaudit baris per baris.

## Putaran 4
Belum dikompilasi dan belum dilihat di layar.
- Baris/kartu pengaturan: `raised` -> `card`, radius 12 -> 8 dp (MvSettingRow, Hub, Pembaruan, Cadangan, Kualitas Unduhan, kotak kontak Legal). Ikon saklar aksen saat aktif.
- Font: DM Sans 400/500/600 dibundel (`res/font/dm_sans_*.ttf`, opsz 14, lisensi di `assets/licenses/DMSans-OFL.txt`). Token `settingsTitle` (DM Sans SemiBold 30 sp) untuk 8 halaman Pengaturan lewat `SettingsHeader`. Legal tetap `pageTitle` (web: font-display).
- Equalizer, Cadangan, Pembaruan, Antrean, Lirik: lihat komentar `legacy ...` di kode (jarak, radius, tinggi tombol/chip, ukuran ikon, font baris lirik). `MvButton.minHeight`, `MvChip.height`, token `micro`, ikon `PlayerIcons.Layers` ditambahkan.

### Belum selesai
- ~~Layar Unduhan belum diaudit~~ (selesai putaran 5, kecuali menu tahan-lama baris: lihat "Belum diubah" di putaran 5).
- Hasil pencarian belum diaudit baris per baris.
- Slider Equalizer jempol 16 / trek 4 dp = dugaan bawaan Chromium **[I]**.
- Konten web yang belum ada di Compose: baris Tutorial (Hub), kartu "Rapikan unduhan lama", saklar "Cadangan server", ringkasan "Sekarang: ..." dan ikon tombol (Cadangan), pesan "belum diatur" (Pembaruan), pesan error di baris "Sedang diputar".
- Chip preset Equalizer web "bleed" sampai tepi layar (-mx-4); Compose belum.
- Header lirik web berada di luar daftar gulir; Compose masih item pertama daftar.
- Tombol/chip 36-40 dp di bawah target sentuh 44 dp (mengikuti legacy).
- Dari putaran 3 yang masih terbuka: padding kartu mini player, skala Kecil/Besar, Bricolage tanpa sumbu opsz.

## Putaran 5: layar Unduhan (Pustaka > Unduhan)
Belum dikompilasi dan belum dilihat di layar (tidak ada kompilator Kotlin/Gradle di lingkungan ini). Dibandingkan baris per baris dengan
`DownloadsSection.tsx`, `LocalFolder.tsx`, `index.css` (`.icon-btn`, `.btn-secondary`) legacy 0.5.54.7. Kelas Tailwind standar:
text-xs 12/16, sm 14/20, base 16/24, lg 18/28, 3xl 30/36; `rounded-md` 6, `lg` 8.

| Komponen | Sebelum | Sesudah (= legacy) | File |
|---|---|---|---|
| Ringkasan di bawah judul | 14/20 sp | 16/24 sp (token baru `bodyLarge`) | DownloadsScreen.kt, MvTokens.kt |
| Baris tautan pengaturan | satu baris tidak dipotong | `truncate` (1 baris, elipsis) | DownloadsScreen.kt |
| Ikon baris unduhan (putar/pindah/hapus) | 24 dp, tanpa jarak | 20 dp, jarak 12 dp (`gap-3`) | DownloadedSection.kt |
| Ikon tombol hapus kelompok / pindai ulang Lokal | 24 dp (pindai ulang: warna ink) | 20 dp, ink-muted | DownloadedSection.kt, LocalFolderSection.kt |
| Kepala kelompok (playlist, Lagu satuan, Lokal) | jarak ikon 12 / 16 dp, py 8, judul tracking -0,025em, jarak judul-ringkasan 2 dp, tombol hapus 12 dp lebih ke kanan dari legacy | jarak 8 dp, px 4 / py 4 dp (`px-1 py-1`), tanpa tracking, tanpa jarak, tombol hapus rata dengan tepi isi (`gap-1` dari tombol kelompok) | DownloadedSection.kt, LocalFolderSection.kt |
| Toolbar antrean (Jeda / Coba ulang) | tombol 44 dp, ikon 20, latar raised | pil 28 dp (`px-3 py-1.5 text-xs font-semibold`), ikon 14, latar card (`MvPill` baru) | TransferQueueSection.kt, MvButtons.kt |
| Kartu antrean | padding 12/10, jarak 8, radius 6, judul Medium, kartu 8 dp lebih rapat | padding 16 / 12, jarak 12, radius 8 (`lg`), judul 14 Normal | TransferQueueSection.kt |
| Ikon kiri kartu antrean | kotak 40 dp untuk semua keadaan, ikon galat 20 | tombol 44 dp ikon 20 (tahan/lanjut/Wi-Fi/cas; margin negatif legacy -ml-2 diwujudkan lewat padding kiri 8 dp); galat dan putar polos 16 dp tanpa kotak | TransferQueueSection.kt |
| Tombol "Coba lagi" / "Tutup" kartu | ikon 24 | ikon 16 (`h-4 w-4`); "Tutup" -mr-2 | TransferQueueSection.kt |
| "Cari manual" | tombol 44 dp raised | pil 28 dp raised, Medium, ikon 14 | TransferQueueSection.kt |
| Kartu status folder Lokal (izin / tidak didukung / gagal) | teks Medium tanpa kartu | kartu card px 16 / py 12, radius 8, teks 14 Normal | LocalFolderSection.kt |
| Tombol "Izinkan akses" / "Buka pengaturan" | Primary 44 dp, px 20 | Secondary 36 dp, px 16 (`btn-secondary h-9 px-4`); `MvButton.horizontalPadding` baru | LocalFolderSection.kt, MvButtons.kt |
| Tombol "Tampilkan N lagu lagi" | 44 dp, selebar isi | 36 dp, selebar penuh, px 16 | LocalFolderSection.kt |
| "Memindai..." / "Tidak ada lagu lain" | teks Medium | `px-1 py-2` 14 Normal, pemindai berputar 16 dp | LocalFolderSection.kt |
| Ikon status kosong "Belum ada unduhan" | ikon Music | ikon Download (legacy) | DownloadedSection.kt |

### Jarak vertikal (sebelumnya semua item `spacedBy(8)`)
`LazyColumn` kini `spacedBy(0)` dan jarak dipasang per item, mengikuti legacy: judul mb-4 (16); tautan mb-3 (12); toolbar mb-2 (8);
kartu antrean space-y-2 (8), setelah kartu terakhir 12; folder Lokal tanpa jarak atas; setiap kelompok baru dan status kosong 20 dp di atas (`space-y-5`,
jadi tidak ada ekor 20 dp di akhir daftar); isi menyusul 4 dp setelah kepala saat terbuka (`mt-1`); tombol "Tampilkan lagi" 8 dp (`mt-2`).
Akibat penting: baris lagu kini rapat (64 dp per baris, sebelumnya 72 dp karena celah 8 dp).

### Sudah sama, tidak diubah
Judul halaman (30 sp ExtraBold, tracking -0,025em), kartu tautan pengaturan (px 16, py 10, ikon 16, 12 sp), baris lagu (sampul 48, judul 16 Medium, artis 14, padding 8, radius 6),
batang progres (4 dp, mt 8), ikon kepala kelompok/chevron 20, status teks kartu antrean 12 sp, `MvEmptyState` ringkas.

### Belum diubah (butuh keputusan)
- Konfirmasi hapus kelompok: legacy kartu inline (`bg-card px-4 py-3 text-sm`, tombol `h-9 px-4`), Compose memakai `MvConfirmDialog` (beda bentuk, sudah tercatat **[I]**).
- Baris folder Lokal: legacy menaruh durasi di subjudul ("Artis · 3:45") dan ada tombol putar 44 dp; Compose menaruh durasi di kanan tanpa tombol putar.
- Catatan toolbar (mis. "Dijeda"): legacy sebaris dengan pil (`flex-wrap`), Compose di bawahnya.
- Status "Gagal memindai": legacy punya tombol "Coba lagi"; Compose hanya teks (itu perilaku, bukan ukuran).
- Menu tahan-lama baris (`DownloadRowMenu`): sheet bersama dengan menu lagu, belum dibandingkan dengan `TrackMenu` legacy.
- Pil toolbar/"Cari manual" (28 dp) dan tombol `h-9` (36 dp) di bawah target sentuh 44 dp karena mengikuti legacy.


## Antrean: menu tahan lama dihapus
Tahan baris di panel Antrean tidak lagi membuka sheet (Putar sekarang / Pindah ke atas / Pindah ke bawah / Hapus dari antrean). Pegangan 6 titik: tahan lalu geser = urut ulang; tahan tanpa geser = tidak terjadi apa-apa (onLongClick kosong supaya lepas tahan tidak dihitung ketukan dan memutar lagu). Ketuk baris/ikon play tetap memutar. Aksi aksesibilitas ↑/↓ tetap ada. Belum dikompilasi (tidak ada Gradle/SDK di sini); file: androidApp/.../ui/player/QueuePanel.kt, res/values/strings.xml (4 string menu dibuang).

## Putaran 6: detail Playlist saya (screenshot legacy #25)
Belum dikompilasi dan belum dilihat di layar (tidak ada Gradle/SDK di lingkungan ini). Dibandingkan dengan `MyPlaylistPage.tsx`,
`RoundAction.tsx`, `index.css` (`.icon-btn`, `.back-glass`) legacy 0.5.54.7 dan screenshot (jarak diukur: baris 64 dp, tombol ikon 36 dp,
aksi 44/56 dp, jarak blok 24 dp).

| Komponen | Sebelum | Sesudah (= legacy) | File |
|---|---|---|---|
| Deret aksi | tombol pil "Putar semua" + tombol ikon 44 dp ikon 24, satu `Row` (tidak membungkus) | `FlowRow` gap 12: Putar bulat 56 dp terisi (ikon Play/Pause terisi), lainnya bulat 44 dp `raised` ikon 20; Hapus putih (merah saat ditekan) | MyPlaylistScreen.kt, MvButtons.kt (`MvRoundAction.tint`), LibraryIcons.kt (`PlayFilled`, `PauseFilled`, `PinOff`) |
| Konfirmasi hapus | kolom di bawah deret | sebaris di deret: teks 14 muted + Batal / Hapus (`px-4`) | MyPlaylistScreen.kt |
| Tombol kembali "Koleksi" | 44 dp, px 12, ikon 20 | 40 dp, px 16, gap 8, ikon 16 (`BackPill(legacySize = true)`; layar lain tidak berubah) | SearchComponents.kt |
| Jarak antar blok | 12 dp rata | 24 dp (`space-y-6`); baris lagu rapat | MyPlaylistScreen.kt |
| Kepala | (layar sempit: sampul di atas, teks di bawah, seperti legacy `flex-wrap basis-56`) label 11 sp, sampul tanpa bayangan, pensil ikon 24 | label 12/16 tracking 0,025em, sampul 112 dp + bayangan hitam 50%, pensil ikon 16, jarak 4 dp; ganti nama = input bulat 44 dp + tombol Simpan/Batal bulat | MyPlaylistScreen.kt |
| Baris lagu | `MvTrackRow`: judul 16, artis 14, tombol 44 dp ikon 24 | judul 14 Medium, artis 12, tombol 36 dp ikon 16, sampul 48 dp + lapisan hitam 40% + ikon putar / batang equalizer, baris aktif latar `raised`, mode pilih = lingkaran centang + latar aksen 10% | MyPlaylistScreen.kt |

Judul playlist tetap 24 sp ExtraBold (font display); konstanta ukuran ada di bagian bawah `MyPlaylistScreen.kt` (`TITLE_SP`, `ROW_BUTTON`, `ROW_ICON`, `SECTION_GAP`) supaya mudah disetel.
Catatan: jalur ikon `PinOff` dari ingatan (lucide), belum dilihat di perangkat.

## Perbaikan logika: "Tambah ke playlist" di hasil cari lagu satuan
Sebelumnya tombol itu memanggil `addAsPlaylist` (membuat playlist baru "Hasil pencarian: ..." lewat `saveSourcePlaylist`). Legacy (`PlaylistView.tsx`): hasil cari
(`source === 'search'`) tidak punya tombol itu; ia punya "Tambah ke playlist" (ikon `ListPlus`) yang membuka pemilih playlist untuk lagu hasil
(`AddToPlaylistSheet`), dan "Tambah ke antrean" (ikon `ListEnd`). Kini sama: `onAddToPlaylist` -> `sheets.addTo(listOf(track))`, `onAddAsPlaylist` hanya
untuk tautan playlist, ikon antrean/playlist yang tertukar dibetulkan. File: TrackResultsSection.kt, SearchScreen.kt. Belum dikompilasi.

## Perbaikan sampul: playlist dan Unduhan
- Penyebab sampul Unduhan kosong: `MusicVerseApp.downloadCoverUri` menghasilkan `file://...`, tetapi `CoverImage`/`RemoteImage` hanya menggambar URL http(s)
  (`isSafeHttpUrl`), jadi alamat lokal selalu ditolak dan yang terlihat hanya gradien/ikon cadangan. Sekarang `CoverImage(..., allowLocal = true)` menerima
  `file://` dan `content://` (hanya dipakai di Unduhan dan folder Lokal; data jaringan tetap http(s) saja). `downloadCoverUri` memeriksa berkasnya ada; bila tidak,
  baris Unduhan memakai sampul jaringan lagu (`track.coverUrl`), baru gradien.
- Sampul playlist: sebelumnya selalu sampul lagu PERTAMA; bila lagu itu tanpa sampul, kartu/kepala jatuh ke ikon. Kini `firstCoverOf(tracks)` = lagu pertama yang
  punya sampul. Dipakai di daftar Pustaka (playlist saya + tersimpan), kepala Playlist saya, menu kartu playlist, dan kartu hasil cari.
Belum dikompilasi.

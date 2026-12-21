# Penggabungan Fase 24 (4, 5, 8, 10, 11)

Urutan tumpukan: 24-4 (dasar penuh + docs) -> 24-5 (Unduhan) -> 24-8 (Cadangan, Hukum, Pemutaran, Playlist) -> 24-10 (Pembaruan) -> 24-11 (Tema).
AppRoot, MusicVerseApp, strings.xml, SettingsHub/Icons bersifat kumulatif (tidak ada baris dihapus antar patch), jadi tidak ada konflik.
Catatan 24-10 dan 24-11 ada di docs/migration/catatan-fase24/.
Manifest sudah ditambah izin REQUEST_INSTALL_PACKAGES dan UpdateFileProvider (butir WAJIB 24.10).

## KEKURANGAN
1. Fase 24.9 (Equalizer): zip aslinya tidak ada, jadi DITULIS ULANG (lihat bagian "Equalizer" di bawah). Belum dikompilasi.
2. Jembatan tema: SUDAH terpasang di AppRoot (usang). Sisa tema mati (ikon ikut tema, warna splash, latar jendela, cahaya latar): lihat `CATATAN-tema-fitur-hidup.md`.
3. Zip 24.1-24.3, 24.6, 24.7 tidak diterima (24.5 memuat Unduhan; 24.6/24.7 tidak jelas isinya).
4. Belum ada: pengambil warna sampul (setCoverAccent tanpa pemanggil), banner/cek berkala pembaruan, tombol Tutorial,
   pembaca "Kurangi gerakan", ikon aplikasi ikut tema.
5. UPDATE_REPO = zaxeonking/musicverse-releases (perlu keputusan pemilik).
6. Semuanya belum dikompilasi/diuji di perangkat.

## Equalizer (ditulis ulang, pengganti 24.9 yang hilang; dicocokkan dengan legacy 0.5.54.7)
File baru: shared/.../equalizer/Equalizer.kt (+ commonTest/.../EqualizerTest.kt, 10 tes), androidApp/.../playback/EqualizerEngine.kt,
ui/settings/EqualizerModel.kt, EqualizerScreen.kt; string settings_eq_db dan settings_eq_preset_group ditambah.
Mengikuti `services/equalizer.ts`, `EqualizerPage.tsx`, dan `PlaybackService.gainAt/applyEq` [K]: kunci, JSON `{enabled,preset,gains}`
(gains harus tepat 10, selain itu Flat), 9 preset bawaan (Flat, Bass Boost, Bass Reducer, Treble Boost, Vokal, Pop, Rock, Elektronik, Klasik),
langkah 0,5 dB, jepit ±12, preset pengguna maks. 10 / nama maks. 20 / spasi dirapikan / nama bawaan dan "custom" ditolak /
nama sama persis menimpa, kartu simpan hanya saat "Custom", tombol hapus hanya saat preset pengguna terpilih,
isi redup dan tak bisa disentuh saat EQ mati, slider hijau tetap, pemetaan ke pita perangkat log-frekuensi.
Beda disengaja dari legacy: efek langsung berlaku pada lagu berjalan (legacy: "mulai lagu berikutnya"); EQ mati melepas efek.
Tidak ada: pra-penguat anti-clipping (hanya ada di grafik Web Audio legacy, tidak di jalur native).
Belum dicoba: kompilasi, tes, perangkat, TalkBack.

## Patch shell/beranda (logo, nav bawah, laci, ikon) — digabung 2026-11-19
File: shell/MvLogoMark.kt (baru), MvHeader.kt, MvBottomNav.kt, ShellIcons.kt, ui/home/HomeHeader.kt, strings.xml (+home_drawer_tutorial).
Isi: logo Canvas + nama dua bobot di header dan laci; tab bawah terpilih melebar + label (lainnya ikon saja); ikon Home/Compass/Library/Download/Settings
mengikuti geometri lucide + HelpCircle baru; laci memakai DrawerRow, butir Tutorial di dasar (onTutorial = null -> hanya menutup laci).
Belum dikompilasi/diuji di perangkat. Pemanggil HomeHeader belum mengisi onTutorial (tur belum dimigrasi).

## Patch disc mini player + banner — digabung 2026-11-19
File: ShellLayout.kt (+param `scrolling`), MiniMode.kt (+SCROLL_DISC_IDLE_MS 700), MiniGesture.kt (BUBBLE_SIZE 72 -> 88), MvAppShell.kt (deteksi gulir, padding pakai bentuk dasar),
MiniDock.kt (Crossfade + transientDisc: ketuk disc sementara membuka pemutar penuh), MiniPlayer.kt (cincin progres di pinggir, piringan di dalam cincin), HomeBanner.kt (autoplay kunci settledPage, durasi 600 ms, rapat ke slide terdekat),
tes: ShellLayoutTest, MiniGestureTest. Hanya menimpa 9 file; tidak ada konflik (semua perubahan tambahan di atas versi gabungan). Belum dikompilasi/diuji di perangkat.

## Unduhan: sampul + lirik ikut diunduh — 2026-11-19
Sampul: sudah berjalan (DownloadFinisher menyimpan `download/covers/<kunci>.jpg` dan menyematkannya ke tag; sumber `track.coverUrl`, cadangan dari sumber audio).
Lirik: SEBELUMNYA `NoDownloadLyrics` (stub) -> kini `FetchingDownloadLyrics` (domain/download/run/DownloadLyricsFiles.kt) dipanggil efek `SaveLyrics` setelah lagu selesai:
mencari lewat `LyricsFetcher` yang sama dengan layar lirik (pilihan sumber pengguna ikut), menyimpan `download/lyrics/<kunci>.json` (format sama dengan cache lirik/legacy).
`FileOfflineLyrics` menyambung `OfflineLyricsStore` ke berkas itu: layar lirik membaca lirik lagu unduhan tanpa jaringan. `AndroidTextFiles` = adaptor berkas atomik.
`LyricsHost` kini menerima `offline` dan membuka `fetcher`. Hapus unduhan sudah ikut menghapus berkas lirik (DownloadEraser). Tes: DownloadLyricsFilesTest (4).
Belum: lirik untuk lagu yang SUDAH diunduh sebelum patch ini (tidak diisi ulang otomatis); belum dikompilasi/diuji. Unduhan nyata tetap menunggu penyelesai sumber (Fase 18).

## Ikon aplikasi + aset notifikasi dari legacy — 2026-11-19
Disalin dari legacy `native/android/res` (0.5.54.7), hanya varian bawaan ("hijau"):
- Ikon peluncur: `mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher(.png|_round.png)`, `mipmap-anydpi-v26/ic_launcher(_round).xml` (adaptif + monokrom/themed icon),
  `drawable-nodpi/mv_icon_foreground.png`, `values/mv_colors.xml` (mv_icon_bg #121212). Manifest: `android:icon`, `android:roundIcon`.
- Notifikasi: `ic_stat_musicverse.xml` diganti ke empat bar logo (sebelumnya not musik generik); `notif_default_cover.xml` (placeholder vektor) diganti
  `drawable-nodpi/notif_default_cover.png` 512 px dari legacy (kode `defaultCover()` tidak berubah). `ic_media_*` sudah setara legacy, tidak diubah.
- Jendela/splash: `values/mv_splash.xml` + `values(-v31)/themes.xml` (`Theme.MusicVerse`, latar #121212; Android 12+ memakai ikon peluncur di splash sistem,
  beda dari legacy yang mengosongkan ikon karena ada splash web).
Belum (ikut Fase tema/25): 14 ikon peluncur per tema + `activity-alias` + pengalih "Ikon ikut tema", widget layar utama (6 ukuran), Android Auto, `RelaunchActivity`.
Belum dikompilasi/diuji di perangkat.

## Animasi buka aplikasi (splash) dari legacy — 2026-11-19
File baru: `androidApp/.../splash/MvSplash.kt` (`MvSplashGate` + `MvSplash`), `res/drawable/mv_splash_empty.xml`.
Diubah: `AppRoot.kt` (membungkus `MvOverlayHost` dengan `MvSplashGate`), `res/values-v31/themes.xml` (ikon splash sistem dikosongkan).
Disalin dari `index.html` + `main.tsx` legacy 0.5.54.7: logo 4 batang (138 dp, tumbuh dari bawah, jeda 80 ms/batang) -> nama "MusicVerse" huruf per huruf
(45 sp, mulai 520 ms, jeda 55 ms, easing membal) -> zoom pelan 0,68 -> 1 (2800 ms) -> tahan sampai minimal 3,4 dtk -> zoom keluar 1 -> 2,2 (680 ms) + memudar,
bersamaan dengan aplikasi masuk (0,94 -> 1, opacity 560 ms). "Kurangi gerakan" = ±0,5 dtk tanpa gerakan. Android 12+ kini polos #121212 tanpa ikon (parity legacy).
Konten aplikasi baru disusun setelah 2 frame splash tergambar; Kembali/ketukan diblokir selama splash.
TEMA: warna masih konstanta bawaan legacy (hijau + gelap) di `SplashSpec`; menyusul bersama konfigurasi tema (cache warna sebelum komposisi pertama).
Belum dikompilasi/diuji di perangkat.

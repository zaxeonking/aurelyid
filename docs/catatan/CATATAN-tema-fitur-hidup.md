# Tema: fitur yang tadinya mati, kini disambung (20 Nov 2026)

Sumber acuan legacy 0.5.54.7: `src/native/appearance.ts`, `src/utils/theme.ts`, `src/pages/ThemeSettingsPage.tsx`,
`native/android/java/{MusicVerseNativePlugin,RelaunchActivity,MainActivity}.java`, `scripts/{setup-android.mjs,gen-icon-variants.py}`,
`index.html` (splash), `src/index.css` (`.mv-glow`).

## Keadaan sebelum patch (dibaca dari zip)
Jembatan tema -> `MvTheme` SUDAH terpasang di `AppRoot` (catatan 24.11 sudah usang soal ini), aksen sampul (`CoverAccentSync`) dan
"Kurangi gerakan" (`MvTheme.motion.reduce`, dibaca banyak layar) juga sudah hidup. Yang MASIH MATI:

| Fitur tema | Keadaan | Sekarang |
|---|---|---|
| Ikon aplikasi ikut tema | saklar disembunyikan; tidak ada alias/ikon/buka-ulang | saklar tampil, 15 alias, `LauncherIcons` + `RelaunchActivity` |
| Warna layar pembuka (splash) | konstanta hijau/#121212 | ikut tema (tanpa aksen sampul), seperti cache `musicverse:splash:v1` legacy |
| Latar jendela native | tetap #121212 (kedipan gelap di tema terang) | ditulis tiap tema berubah, dipasang `MainActivity` sejak frame pertama |
| Cahaya latar (glow) | `mvGlow` hanya dipakai galeri debug; opsi di layar Tema tidak berefek | dipasang di akar `MvAppShell`, geometri = CSS `.mv-glow` |

## File
Baru: `shared/.../theme/Appearance.kt` (+ `commonTest/.../theme/AppearanceTest.kt`), `androidApp/.../appearance/{AppearancePrefs,LauncherIcons,RelaunchActivity,AppearanceSync}.kt`,
`res/mipmap-anydpi-v26/ic_launcher_<id>.xml` (15), `res/drawable/mv_icon_fg_<id>.xml` (15), `res/mipmap-{h,xh,xxh,xxxh}dpi/ic_launcher_<id>.png` (60), `res/values/mv_icon_variants.xml`
(semua disalin dari legacy; PNG/XML identik).
Diubah: `ThemeStore.kt` (+`iconFollowsTheme`, kunci `musicverse:appearance:v1` = `{"icon":true}`, terpisah dari kode tema), `ThemeModel.kt`, `ThemeScreen.kt` (grup "Layar pembuka & ikon"),
`strings.xml` (+4), `AppRoot.kt` (`AppearanceSync`, warna splash), `MvSplash.kt` (warna jadi parameter), `MainActivity.kt` (latar jendela, `resumed`),
`AndroidManifest.xml` (pintu LAUNCHER pindah ke 15 `activity-alias` `MvIcon_<id>`, `RelaunchActivity` di proses `:relaunch`), `MvModifiers.kt` (`mvGlow`), `MvAppShell.kt` (pasang glow).

## Perilaku (sama dengan legacy kecuali dicatat)
- Saklar mati = ikon bawaan `hijau`; menyala = ikon preset tema; tema Kustom = preset dengan aksen terdekat (jarak berbobot 2/4/3).
- Ganti tema: ikon baru dikirim setelah 1,5 dtk tenang; menyalakan/mematikan saklar: langsung. Aksen sampul diabaikan.
- Bila aplikasi sedang dilihat: `RelaunchActivity` (layar penuh berlatar tema + ikon) dibuka, alias baru menyala 250 ms kemudian, alarm `setAlarmClock` jadi cadangan.
- `verse` TANPA ikon (keputusan pemilik K3/D25-6; legacy juga 15 id): memilih Verse tidak mengubah ikon. `iconIdFor` tetap mengembalikan `verse` seperti legacy, `LauncherIcons.apply` mengabaikannya.
- BEDA DISENGAJA 1: ikon tersimpan kosong dianggap `hijau`. Legacy menganggapnya "belum sama", jadi pada peluncuran pertama aplikasi membuka-ulang dirinya hanya untuk memasang ikon bawaan.
- BEDA DISENGAJA 2: splash membaca tema langsung dari penyimpanan tema (sudah sinkron sebelum komposisi pertama), tanpa cache terpisah. Akibatnya peluncuran PERTAMA sudah memakai warna Verse (legacy: hijau/#121212 sampai cache terisi).
- Glow: gradasi elips 120% x 50% di tepi atas, penuh di pusat, hilang di 72%; opasitas Lembut/Sedang/Kuat x gelap/terang dari `GlowLevel`. Header lengket yang berlatar `bg` tetap menutupinya (seperti `bg-bg` di legacy).

## Diuji
- `AppearanceTest` (8 tes; 72 kasus emas + perilaku): nilai emas DIHASILKAN dari `splashColorsFor`/`iconIdFor` legacy (node 22, `theme.ts` asli): 16 preset x gelap/terang + 8 tema Kustom x gelap/terang (48 warna splash), 8 aksen Kustom + 16 preset (24 id ikon). TES KOTLIN BELUM DIJALANKAN (sandbox tanpa Kotlin/Gradle).
- Manifest dan semua XML res lolos pengurai XML.
- Seluruh kode Android (Compose, `LauncherIcons`, `RelaunchActivity`) BELUM dikompilasi dan BELUM dicoba di perangkat.

## Uji manual (perangkat)
1. Pengaturan > Tema > nyalakan "Ikon aplikasi ikut tema" dengan tema Biru: layar "memulai ulang" muncul, aplikasi terbuka lagi, ikon peluncur biru. Matikan: kembali hijau.
2. Tema Kustom aksen #FF0000 -> ikon Merah. Tema Verse -> ikon tidak berubah.
3. Ganti tema beruntun cepat: ikon hanya berganti sekali setelah berhenti 1,5 dtk.
4. Tutup paksa lalu buka dari ikon baru; tautan `musicverse://settings/theme` dan ketukan notifikasi pemutar tetap membuka aplikasi.
5. Tema terang: splash berlatar terang; buka ulang aplikasi tanpa kedipan gelap.
6. Cahaya latar nyala/mati dan tiga tingkat; Beranda, Cari, Pustaka, Unduhan, Pengaturan.
7. Build debug (`.dev`): alias tetap ditemukan (nama kelas berbasis namespace). Android Studio "Run" butuh memilih launcher `MvIcon_hijau` bila tidak otomatis.

## Belum / perlu keputusan
- Android 12+ memakai splash sistem polos #121212 (parity legacy): tidak bisa mengikuti tema.
- Widget layar utama ikut tema (Fase 25.2) belum ada.
- "Kembali ke tema bawaan" masih ke Verse (legacy memasang `hijau`); tidak disentuh.

## Susulan (20 Nov 2026): gaya permukaan dan bentuk sudut tidak terlihat berubah
Penyimpanan, `ThemeBridge`, dan `MvTheme` sudah benar (pilihan sampai ke `MvTheme.colors.surface` / `MvTheme.shapes`). Penyebabnya di pemakai:
- Gaya permukaan: hanya `MiniPlayer` yang memakai `mvSurface`; 46 tempat lain memakai `.background(c.card|c.raised, shape)` langsung, jadi Kaca/Garis tidak pernah tergambar.
  Kini semuanya lewat `mvSurface(MvSurfaceRole.Card|Raised, shape)` (32 berkas). Tidak diubah (sengaja): latar tanpa bentuk/berwarna transparan (`QueuePanel`, `MvAppShell` panel antrean, `MvBottomNav`, `MiniPlayer`, lirik, trek ekualiser, sampul kosong) dan ikon bulat kecil.
- `mvSurface` mode Solid + terang menggambar garis 5% SEBELUM latar sehingga garisnya tertutup; urutan dibalik (latar lalu garis). Efek: kartu solid di mode terang kini punya garis tipis (sesuai 03 §5).
- Bentuk sudut: `HomeHeader` (3 tempat, 16 dp) dan `BrowseTile` (12 dp) di-hardcode; kini mengikuti pengali. Elemen `control` (tombol/kolom/chip bulat penuh) memang tidak ikut pengali (legacy `rounded-full`), jadi perubahan terlihat di kartu, baris, ubin, dan sheet.
- Cahaya latar: jalur kodenya (`MvAppShell` -> `mvGlow`) tidak ditemukan salah; tidak ada yang menutupinya di kode. Belum bisa dipastikan tanpa perangkat.
BELUM dikompilasi dan belum dicoba di perangkat.

## Susulan (20 Nov 2026): warna notifikasi ikut tema
`AppearanceSync` menyimpan aksen tema (`splashColorsFor(...).accent`, tanpa aksen sampul) ke `AppearancePrefs.ACCENT`; `PlaybackNotifications` dan `AndroidDownloadNotifier` memanggil `setColor(...)` dengannya (layanan latar dibuat tanpa Compose, jadi dibaca dari SharedPreferences).
- Bentuk ikon kecil (`ic_stat_musicverse`) tetap sama: ikon status bar wajib monokrom, sistem yang mewarnai. Hanya warna aksen notifikasi yang ikut tema.
- Android 13+ menggambar notifikasi media lewat kontrol media sistem, yang memakai warna dari sampul dan bisa mengabaikan `setColor`; notifikasi unduhan dan Android lama tetap memakainya.
- Tidak berubah: sampul bawaan notifikasi (`notif_default_cover`, statis). Belum dicoba di perangkat.

# Catatan: kotak pemutar penuh morph ke/dari bentuk kartu mini

Belum dikompilasi (Compose) dan belum dilihat di perangkat. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.
Logika murni `SheetMorph` sudah dites di luar Gradle (6 tes lulus).

**Sebelumnya:** lapisan pemutar penuh = kotak setinggi layar yang meluncur turun (sudut atas 28 dp, latar pekat di 10% pertama,
gradasi pudar di tepi atas). Saat menutup terlihat blok hijau tinggi yang turun, sampul kecil terbang, dan mini player baru muncul belakangan.

**Sekarang:** kotak lapisan diklip ke persegi panjang yang berinterpolasi dari kartu mini ke layar penuh, mengikuti `sheet.progress`
yang sama (seret jari 1:1 dan pegas lepas):
- progres 0 = posisi, lebar, tinggi, dan sudut daun (30,4/14,4 dp) kartu mini persis; progres 1 = layar penuh, sudut 0.
- Latar naik halus sampai pekat di progres 0,28; dekat 0 ia memudar sehingga kartu mini asli di bawahnya tampil utuh
  (serah-terima tanpa lompatan saat lapisan dilepas).
- Isi pemutar penuh tetap meluncur seperti dulu (`translationY`), sampul tetap terbang ke sampul mini. Gradasi tepi atas dihapus.
- Berlaku dua arah: ketuk/seret dari mini -> penuh, dan tombol turun/seret/Kembali -> mini.
- Mini berbentuk disc atau belum terukur (`miniCard == null`): perilaku lama (meluncur dari bawah) tetap dipakai.

**File:** `shared/.../playerui/SheetMorph.kt` (baru) + `SheetMorphTest`, `ui/player/PlayerSheetState.kt` (`miniCard`),
`ui/player/MiniDock.kt` (melaporkan `miniCard`), `shell/MvAppShell.kt` (`FullPlayerLayer`, `SheetMorphShape`).

**Perlu dicek di HP:** bayangan kartu mini tidak ikut morph (kotak morph tanpa shadow); isi mini yang tembus sesaat di bawah
latar yang memudar (progres < 0,28); posisi kartu bila shell tidak mulai di (0,0) jendela (offset diukur lewat `positionInWindow`).
Bila morph terasa terlalu cepat/lambat, ubah `SHEET_MORPH_BG_OPAQUE_AT`.

## Susulan: gulungan kartu mini -> disc lebih halus

**Gejala:** kartu -> disc terasa tersendat karena memakai kecepatan legacy (380 ms, kurva FastOutSlowIn).
**Perubahan:** `MINI_ROLL_SETTLE_MS` 380 -> 560 ms (`KEYBOARD_MORPH_WAIT_MS` ikut jadi 660); kurva `cubic-bezier(0.32,0.72,0,1)`
(`MiniRollEasing`, sama dengan kartu tumbuh dari disc); gulungan yang dilepas di tengah jalan memakai `miniRollRemainingMs`
(sebanding sisa jarak, minimal 55% durasi penuh). Berlaku untuk geser samping, papan ketik, dan gulir halaman.
**Perlu dicek di HP:** bila masih terasa cepat/lambat, ubah `MINI_ROLL_SETTLE_MS`.

## Susulan 2: gulungan kartu -> disc patah-patah (tetap disc)

Tidak ada profil perangkat di sini (kedua rekaman layar ~22-23 fps, jadi tidak bisa dipakai mengukur), jadi perbaikan menarget tiga
penyebab paling mungkin:
1. **Sendat di frame pertama:** disc pratinjau (`MvMiniRollDisc`, termasuk memuat sampul) baru DIKOMPOSISI saat `rolling` menyala,
   bersamaan dengan frame pertama animasi. Kini selalu terpasang selagi kartu tampil (alfa 0 saat e = 0, tidak digambar).
   `coverDp` dibaca di lambda gambar karena `miniCover` mungkin belum terukur saat komposisi.
2. **Kerja berulang per frame:** `disc()` dipanggil dari ~8 lambda gambar tiap frame (hitung + alokasi). Kini di-cache lewat
   `derivedStateOf` di `MvMiniRollDisc`.
3. **Kartu dirender ulang tiap frame:** selama gulungan kartu berlapis offscreen (alfa < 1 + klip bentuk berubah), sementara sapuan
   karaoke menggambar ulang isinya tiap frame. Kini `KaraokeText` berhenti memperbarui frame saat `LocalMiniMotionFrozen` true
   (roll > 0 atau disc terbang), lalu lanjut sendiri sesudahnya.

**Perlu dicek di HP (build `preview`/release, bukan debug):** apakah awal gulungan masih tersendat; bila ya, kirim `adb shell dumpsys gfxinfo
<paket> framestats` atau rekaman Perfetto saat gulungan, supaya penyebab sisanya (mis. sampul ganda, bayangan 12 dp, papan ketik) bisa diukur.

## Susulan 3: gulir, pindah menu, dan ganti tampilan patah-patah (rekomposisi akar)

**Penyebab (dibaca dari kode, belum diukur di perangkat):** dua nilai yang sering berubah dibaca langsung di komposisi akar
`AppRoot` (di dalam `MvOverlayHost`), jadi SELURUH shell + halaman + overlay dikomposisi ulang berulang kali selama lagu diputar,
termasuk saat menggulir atau pindah menu:
1. `rememberShellPlayer`: `positionMs`/`durationMs` (tiap 250 ms) disalin ke `ShellPlayerUi` (data class) di komposisi -> 4x/detik.
2. `rememberMiniLyricLine`: `val line by ...collectAsState(); return line` dibaca di AppRoot -> tiap ganti baris lirik (dua kali:
   mini dan `videoLyric`).

**Perubahan**
- `shell/ShellPlayer.kt`: `ShellPlayerUi` bukan data class lagi; `positionMs`/`durationMs` dibaca dari `LongState` saat diakses,
  `equals/hashCode` mengabaikan keduanya. Hanya komposable yang menampilkan posisi (seek bar mini/penuh/ambient, cincin disc) yang
  ikut berubah.
- `ui/player/MiniLyricLine.kt`: `rememberMiniLyricState` (mengembalikan `State`); `rememberMiniLyricLine` tetap ada (membungkusnya).
- `AppRoot.kt`: memakai `State`; `videoLyric.value` dibaca di lambda `fullPlayer`; `lyricLine = { miniLyric.value }` ke shell.
- `MvAppShell.kt`/`MiniDock.kt`: parameter `lyricLine` jadi `() -> MiniLyric?`, dibaca hanya di `MvMiniDock`.

**Perlu dicek di HP:** seek bar dan lirik mini masih bergerak normal; gulir Beranda saat lagu diputar tidak lagi tersendat tiap ~250 ms.
Untuk build `preview`/release, setelah dipasang jalankan sekali `adb shell cmd package compile -m speed -f <nama paket>`
(kompilasi AOT penuh; tanpa baseline profile, JIT membuat gulir/transisi pertama tersendat). Baseline profile resmi belum ditambahkan
karena tidak bisa diverifikasi tanpa build.

## Susulan 4: audit semua layar

- Perbaikan Susulan 3 berlaku untuk SEMUA layar (semuanya anak `AppRoot`): posisi lagu dan baris lirik tidak lagi menyusun ulang shell + halaman.
- Audit `collectAsState` di Beranda, Cari, Jelajah, Pustaka, Playlist, Riwayat, Podcast, Pengaturan: semuanya aliran berbasis kejadian
  (bukan per detik), tidak perlu diubah.
- Satu pengecualian: **Unduhan**. `DownloadsModel.state` menggabungkan antrean yang berubah tiap kemajuan unduhan lalu menghitung ulang
  seluruh layar. Kini `conflate()` + jeda minimal 150 ms antar emisi (nilai pertama langsung).
- Belum diukur: biaya komposisi pertama tiap halaman saat pindah menu (`PageTransition`) dan pemuatan gambar. Kalau masih terasa, kirim
  `gfxinfo framestats` atau Perfetto saat pindah menu itu.

## Susulan 5: galat build CI (`:shared:compileAndroidMain`)

`PodcastFollows.kt` baris 206-215: `Unresolved reference 'UserPlaylist'` (dan `tracks` akibatnya). Berkas itu memakai `UserPlaylist` tanpa
import (bukan dari perubahan morph/performa). Ditambah `import com.musicverse.shared.domain.playlist.UserPlaylist`.

## Susulan 6: pembatalan (terasa lebih berat setelah Susulan 2)

- Disc pratinjau gulungan kembali dipasang HANYA saat `rolling` (bukan permanen). Versi permanen menyalakan salinan sampul kedua
  (bisa video sampul bergerak) terus-menerus di belakang kartu mini. Cache `derivedStateOf` dan jeda karaoke tetap.
- Lapisan pemutar penuh: klip bentuk hanya saat progres < 1 (diam terbuka = tanpa klip).

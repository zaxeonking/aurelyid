# MusicVerse Motion Overhaul — perubahan awal

Tanggal: 15 Desember 2026

## Fokus perubahan
Peningkatan ini memperbaiki titik pusat motion dan beberapa transisi yang sering terlihat pengguna. Referensi fisika diambil dari `Mochy-Music-main` yang disediakan, terutama `MochyMotion.kt` (Morph/NavFade/NavSlide) dan pola `TouchFeedback.kt`.

## File yang diubah
- `androidApp/src/main/kotlin/com/musicverse/app/designsystem/MvTokens.kt`
  - `spatial()` diubah dari spring yang lebih kaku (0.8 / 550) ke profil morph yang lebih natural (0.88 / 300), mengikuti karakter Mochy Morph.
  - `effects()` diubah dari 1.0 / 1600 ke 1.0 / 480 agar opacity tidak terasa hampir instan dan lebih selaras dengan gerak spasial.
- `androidApp/src/main/kotlin/com/musicverse/app/designsystem/MvMotionKit.kt`
  - Exit reveal sekarang memakai spring untuk shrink, sehingga pembalikan state di tengah animasi lebih kontinu.
  - Slide-up exit memakai spring, bukan perpindahan tween tetap.
  - `mvSwap()` memakai spring untuk gerakan masuk dan keluar, bukan hanya saat masuk.
- `androidApp/src/main/kotlin/com/musicverse/app/ui/home/HomeHeader.kt`
  - Perubahan jarak search header dan slot filter memakai spring interruptible.
  - Popup menutup dengan spring scale yang lebih lembut.
- `androidApp/src/main/kotlin/com/musicverse/app/ui/player/LyricsPanel.kt`
  - Skala baris lirik aktif memakai spring.
  - Blur memakai spring tanpa overshoot agar perpindahan level blur tidak terasa mekanis.
- `androidApp/src/main/kotlin/com/musicverse/app/shell/MvBottomNav.kt`
  - Gerak collapse/expand bilah navigasi memakai spring ala Mochy Nav motion.

## Yang sengaja tidak diubah
- Tidak ada elemen UI, dekorasi, atau efek visual yang dihapus.
- Tidak ada business logic, playback, navigasi rute, atau state aplikasi yang diubah.
- Animasi yang memang berbasis waktu/gestur (mis. progress scrub, hold-to-delete, putaran loading) tidak dipaksa menjadi spring karena karakter waktunya memang disengaja.

## Validasi
- Static inspection dilakukan pada file yang diubah dan referensi Mochy.
- Build Android belum dapat dijalankan di lingkungan ini: ZIP sumber tidak menyertakan `gradlew`, `gradlew.bat`, atau `gradle-wrapper.jar`; executable `gradle` juga tidak tersedia. Karena itu hasil ini belum boleh dianggap ter-build atau teruji di perangkat.
- Wajib validasi berikutnya: build `:androidApp:assembleDebug`, lalu uji di perangkat fisik untuk tab navigation, bottom nav, search header, lyrics active-line transitions, reveal/slide-up, dan perubahan state cepat berulang.


## Lanjutan audit — FullPlayer dan audit lintas aplikasi

Tanggal: 15 Desember 2026

### File yang diubah pada lanjutan ini
- `androidApp/src/main/kotlin/com/musicverse/app/ui/player/FullPlayer.kt`
  - `coverTint`: memakai spring effects bersama token motion aplikasi agar perubahan warna aksen sampul tidak terasa seperti tween terpisah; Reduce Motion memakai `snap()`.
  - `fsState` / `fullLyricsProgress`: memakai spring spatial yang interruptible agar perubahan mode layar penuh dapat berbalik dengan kecepatan berlanjut; Reduce Motion memakai `snap()`.
  - Cover ↔ lyrics `AnimatedContent`: fade diselaraskan ke spring effects dan pengaturan jeda masuk 60 ms dihilangkan agar opacity tidak tertinggal dari scale/slide. Spring spatial untuk scale/slide tetap dibedakan antara membuka dan menutup, mengikuti karakter PlayerPageTransition Mochy (buka lebih responsif, tutup lebih teredam).
  - `SizeTransform` cover ↔ lyrics sengaja tetap `snap()`: kedua konten memakai viewport penuh yang sama, sehingga animasi ukuran tidak menambah nilai visual dan berpotensi memicu clipping/layout work.
  - Info row: fade, scale, dan slide kini memakai spring effects/spatial yang konsisten; `SizeTransform` menggunakan spring yang teredam agar tinggi konten tidak tertinggal dari transformasi. Reduce Motion memakai transisi instan.
  - `statusHeight`: memakai spring Dp teredam untuk slot peringatan, dengan snap saat Reduce Motion aktif.
  - Animasi satu baris lirik video kini menghormati Reduce Motion; sebelumnya durasi enter/exit tetap berjalan.
  - Tidak mengubah state playback, navigasi, business logic, komposisi elemen, blur, glow, atau efek visual.

### Audit lintas aplikasi
- `shell/PageTransition.kt`: transisi halaman sudah memakai spring NavSlide/NavFade yang selaras dengan referensi Mochy; morph buka/tutup kartu tetap mempertahankan spesifikasi khususnya. Tidak diubah.
- `shell/MvBottomNav.kt`: simulasi lensa membaca state pada fase layout/gambar dan memakai integrasi gerak berbasis frame; tidak ditemukan alasan aman untuk mengganti simulasi gestur dengan tween/spring generik. Tidak diubah.
- `ui/home/HomeHeader.kt`: slot filter dan gerak header sudah spring dan Reduce Motion-aware; popup dan elemen lain tetap memakai karakter masing-masing. Tidak diubah.
- `ui/player/LyricsPanel.kt`: audit baris aktif/blur menemukan spring yang sudah diterapkan pada perubahan sebelumnya; sapuan karaoke berbasis posisi audio tetap frame-driven karena harus mengikuti playback, bukan animasi menuju nilai statis. Tidak diubah pada tahap ini.
- `ui/player/MiniDock.kt`: roll, drag, dan close memiliki fase yang bergantung pada gesture/kecepatan; tween yang tersisa dipertahankan karena mengkodekan durasi/tempo gerak dan bukan sekadar perubahan state.
- `ui/player/SeekBar.kt`: posisi/progress mengikuti playback dan drag secara langsung; smoothing saat tidak dragging dipertahankan sebagai interpolasi singkat, sementara ukuran thumb sudah spring.
- `designsystem/MvModifiers.kt`: press feedback menggunakan profil yang sama dengan Mochy TouchFeedback (termasuk overshoot ringan saat lepas); dipertahankan agar tactile feel tidak berubah.
- `designsystem/MvMotionKit.kt`, `MvTokens.kt`: helper dan token motion dari tahap sebelumnya diperiksa; tidak diduplikasi atau ditimpa.
- `ui/player/VideoMode.kt`, `designsystem/MvOverlayHost.kt`, `MvShuffle.kt`, `MvTopNotice.kt`, `MvLoadingDots.kt`, `MvSpinner.kt`, `MvContent.kt`, `MvPlayingBars.kt`, `MvMarqueeText.kt`, `MvSmoothScroll.kt`, `splash/MvSplash.kt`, `welcome/*`, dan `settings/*`: pola yang ditemukan merupakan kombinasi progress berbasis waktu, shimmer/loop, gestur, reveal, dan perpindahan state. Tidak dilakukan penggantian massal; animasi yang membutuhkan tempo tetap dan loop visual dipertahankan.

### Validasi lanjutan
- Pemeriksaan statis source dilakukan setelah patch; tidak ada perubahan pada signature composable atau parameter fitur.
- `FullPlayer.kt` ditinjau ulang untuk import dan pemakaian token motion.
- Build belum dapat dijalankan: arsip tidak menyediakan `gradlew`, `gradle-wrapper.jar`, atau executable `gradle` pada lingkungan kerja. Tidak ada klaim build sukses maupun pengujian perangkat.
- Audit ini mencakup seluruh berkas Kotlin aplikasi melalui pencarian pola animasi, lalu pemeriksaan lebih dekat pada titik utama dan titik yang berpotensi sensitif terhadap gestur/performa. Karena tidak ada build/perangkat, perilaku runtime, frame pacing, dan kompatibilitas API tetap perlu diverifikasi di Android.

## Lanjutan — responsivitas pencarian live

Tanggal: 15 Desember 2026

### File yang diubah
- `shared/src/commonMain/kotlin/com/musicverse/shared/search/SearchForm.kt`
  - Debounce pencarian live lintas mode diturunkan dari 400 ms menjadi 180 ms, lebih dekat dengan pola input Mochy (120–180 ms). Aturan minimal dua karakter, deteksi tautan, dan pencegahan pengulangan kueri yang sama tetap dipertahankan.
  - Nama konstanta baru `LIVE_SEARCH_DEBOUNCE_MS`; alias `ARTIST_LIVE_DEBOUNCE_MS` dipertahankan agar pemanggil lama tidak rusak.
- `shared/src/commonMain/kotlin/com/musicverse/shared/data/remote/SearchSuggestionsApi.kt`
  - Menambahkan `suggestPrimary()` untuk mengambil saran cepat hanya dari YouTube Music, tanpa menunggu fallback iTunes/MusicBrainz.
  - API `suggest()` lengkap yang sudah ada tidak diubah.
- `androidApp/src/main/kotlin/com/musicverse/app/ui/search/SearchModel.kt`
  - Menambahkan `suggestFast()` sebagai jalur UI untuk saran provider utama; metode saran lengkap tetap tersedia.
- `androidApp/src/main/kotlin/com/musicverse/app/ui/search/SearchScreen.kt`
  - Pencarian live utama dan permintaan saran dijalankan paralel setelah debounce 180 ms.
  - Saran ditampilkan sebagai chip ketika kolom fokus dalam mode Lagu. Memilih chip mengirim pencarian melalui alur `model.submit()` yang sudah ada, sehingga riwayat tetap mengikuti perilaku pencarian manual.
  - `LaunchedEffect` membatalkan permintaan saran lama ketika kueri berubah; `CancellationException` diteruskan agar hasil usang tidak menimpa state terbaru.
- `shared/src/commonTest/kotlin/com/musicverse/shared/data/remote/SearchSuggestionsApiTest.kt`
  - Menambahkan tes untuk memastikan jalur cepat hanya memanggil YouTube Music dan tidak melakukan fallback saat provider utama tidak tersedia.

### Perilaku dan batasan
- Hasil pencarian lagu utama kini mulai diminta setelah jeda input 180 ms, bukan 400 ms. Waktu respons jaringan/backend setelah permintaan tetap bergantung pada koneksi dan provider.
- Chip saran hanya tersedia bila endpoint YouTube Music memiliki API key dan berhasil merespons. Jalur saran cepat sengaja tidak menunggu fallback iTunes/MusicBrainz agar tidak menahan tampilan.
- Tidak mengubah backend pencarian lagu, pemetaan hasil, navigasi, playback, atau desain utama; penambahan chip memakai komponen desain MusicVerse yang sudah ada.

### Validasi
- Source dan signature API diperiksa secara statis.
- Tes unit baru ditambahkan, tetapi belum dapat dijalankan.
- Build belum dapat dilakukan karena arsip tidak menyertakan `gradlew` maupun `gradle-wrapper.jar`, dan executable `gradle` tidak tersedia di lingkungan ini.


## Tema Crimson — referensi karakter (2026-12-15)

### Perubahan
- `shared/src/commonMain/kotlin/com/musicverse/shared/theme/ThemeState.kt`: preset bawaan berpindah dari `hijau` ke ID preset yang sudah ada, `merah`; nilai default aksen dan latar kustom diselaraskan ke palet burgundy/charcoal. Katalog preset `merah` diberi label `Crimson` dengan aksen `#762F43`, latar gelap `#17151B`, dan latar terang `#F1EDEF`.
- `shared/src/commonMain/kotlin/com/musicverse/shared/designsystem/ThemeSettings.kt`: katalog dan nilai bawaan Compose/shared diselaraskan agar hasil resolusi warna konsisten.
- `shared/src/commonTest/kotlin/com/musicverse/shared/theme/ThemeTest.kt` dan `shared/src/commonTest/kotlin/com/musicverse/shared/designsystem/ThemeTokensTest.kt`: ekspektasi preset bawaan diperbarui. Tes yang secara eksplisit menguji preset Green tetap dipertahankan.
- `androidApp/src/main/res/values/mv_colors.xml`: latar jendela native mengikuti charcoal `#17151B`.

### Kompatibilitas
- Tidak membuat ID preset baru. ID `merah` yang sudah dikenal dipakai ulang agar data tema tersimpan dan pemetaan ikon launcher yang sudah ada tetap dikenali. Pilihan Green tetap tersedia sebagai preset opsional, tetapi bukan tema default baru.
- Pengaturan tema yang sudah tersimpan di perangkat tidak ditimpa paksa; pengguna lama yang sebelumnya menyimpan preset `hijau` perlu memilih `Crimson` di Pengaturan > Tema untuk menerapkannya. Instalasi baru memakai Crimson sebagai default.
- Efek glow, kaca, blur, radius, animasi, dan elemen UI tidak dihapus atau dikurangi.

### Validasi
- Perubahan dilakukan secara terarah pada katalog dan nilai default yang ada. Build dan tes Gradle belum dijalankan di lingkungan ini.

- `androidApp/src/main/kotlin/com/musicverse/app/ui/settings/EqualizerScreen.kt`: warna fill/track equalizer kini memakai `MvTheme.colors.accent`, bukan hijau Spotify yang di-hardcode, agar mengikuti preset aktif.
- `shared/src/commonMain/kotlin/com/musicverse/shared/theme/CoverAccent.kt`: warna fallback untuk aksen sampul yang belum tersedia menjadi burgundy.
- `shared/src/commonMain/kotlin/com/musicverse/shared/home/FallbackCover.kt`: palet sampul cadangan pertama diubah dari hijau ke burgundy; bentuk dan pemilihan palet berdasarkan seed tetap sama. Ekspektasi tes sampul cadangan terkait diperbarui.

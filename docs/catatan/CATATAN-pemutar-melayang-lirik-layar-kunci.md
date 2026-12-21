# CATATAN — Pemutar melayang, lirik melayang, dan penyempurnaan layar kunci

Status: **kode ditulis, BELUM dikompilasi dan BELUM diuji** (sandbox tanpa Android SDK/jaringan). Semua butir uji di bawah
masih terbuka. Jangan dicatat "lulus" sebelum benar-benar dijalankan di perangkat.

## Temuan awal
- Brief mengira ada layanan overlay, alur izin "Tampil di atas aplikasi lain", dan jendela melayang. **Tidak ada** di
  proyek (tanpa `SYSTEM_ALERT_WINDOW`, tanpa `WindowManager` overlay). Semuanya dibuat baru.
- Layar kunci (`PlaybackMediaSession`) sudah punya: art + album art, judul/artis/album, durasi, posisi, seek, Ulang, Suka,
  sampul cadangan. Hanya `DISPLAY_ICON` yang ditambah (bitmap sama, tanpa alokasi baru).

## Berkas baru
- `overlay/OverlayPermission.kt` — cek izin + intent `ACTION_MANAGE_OVERLAY_PERMISSION`.
- `overlay/FloatingPlayerService.kt` — satu jendela `TYPE_APPLICATION_OVERLAY`, ComposeView + pemilik lifecycle, seret +
  jepit ke layar, penerima layar mati/hidup, berhenti sendiri bila tidak ada lagu / izin dicabut. Bukan foreground service.
- `overlay/FloatingPlayerUi.kt` — mode `Mini`, `Full`, `Lyrics`; palet koral `#FF7657`, ungu pekat, hitam ambient.
- `ui/settings/FloatingPlayerSection.kt` — sakelar di Pengaturan > Pemutaran + dialog penjelasan (`MvConfirmDialog`).

## Berkas diubah
- `AndroidManifest.xml` (izin + `<service>`), `strings.xml` EN + ID (`overlay_*`, `settings_floating_player*`).
- `PlaybackSettingsScreen.kt` (+1 baris sakelar, lirik jadi `mvIn(6)`).
- `AmbientLyrics.kt` (`AmbientLyricWindow.plain`, default false; set true di cabang `LyricsResult.Plain`).
- `PlaybackMediaSession.kt` (`METADATA_KEY_DISPLAY_ICON`).

## Langkah berikutnya (urut)
1. **Build** `:androidApp:assembleDebug`; perbaiki galat kompilasi. Titik rawan: `ViewTreeSavedStateRegistryOwner.set`,
   `FloatMode.entries`, `MvConfirmDialog(danger=false)`, `app.themeModel.state.reduceMotionPref`, `PlayerIcons.Layers`.
2. **Jalankan tes yang ada** (`shared` commonTest) — `AmbientLyricWindow` kini punya field baru; harusnya tidak memecah apa pun.
3. **Uji perangkat** (daftar 1–40 di brief), prioritas: izin (cabut/beri/kembali), overlay tidak ganda, Play/Next/Seek,
   lirik mengikuti seek/jeda/ganti lagu, tutup overlay tidak menghentikan musik, layar mati/hidup.
4. ~~Seret jendela~~ — DIKERJAKAN (belum dikompilasi/diuji). Ada DUA masalah: (a) `clampToScreen` kembali lebih awal bila
   posisi tidak terpotong, jadi seretan di dalam layar tidak pernah memanggil `updateViewLayout` (hanya bergerak di tepi);
   (b) delta lokal Compose ikut bergeser bersama jendela. Kini `DragFrame` (FrameLayout akar jendela) mencatat
   `rawX/rawY` di `dispatchTouchEvent`; posisi = asal seretan + (raw sekarang - raw awal), lewat `place()` yang selalu
   menerapkan perubahan. Compose hanya memberi tahu mulai / gerak / selesai.
5. ~~Margin glow 10dp~~ — DIKERJAKAN (belum diuji): margin dibuang, jendela = kartu. Bayangan luar diganti cahaya aksen
   DI DALAM kartu (gradien radial + garis tepi bergradien), karena bayangan di luar batas jendela terpotong dan margin
   transparan menelan ketukan. Konsekuensi: tidak ada lagi bayangan jatuh di luar kartu.
6. ~~Posisi tersimpan~~ — DIKERJAKAN (belum dikompilasi/diuji): `overlay/OverlayPositions.kt` (SharedPreferences, dp, per
   mode). Disimpan saat seretan selesai dan saat ganti mode; mode yang belum pernah digeser tetap di tempat sekarang.
   Uji: geser mini, tutup, buka lagi; ganti ke Penuh/Lirik; putar layar.
7. ~~Titik masuk lain~~ — SEBAGIAN (belum dikompilasi/diuji): alur izin dipindah ke `overlay/FloatingPlayerLauncher.kt`
   (satu alur: penjelasan -> layar izin Android -> lanjut saat kembali). Dipakai sakelar Pengaturan DAN baris baru
   "Pemutar melayang" di sheet "Pengaturan suara" (pemutar penuh). Mode ambient BELUM diberi tombol.
8. ~~Buka layar lirik di app~~ — DIKERJAKAN (belum dikompilasi/diuji): tombol di kartu lirik melayang mengirim
   `MainActivity.EXTRA_OPEN_LYRICS` -> `PendingLink.openLyrics` -> `AppRoot` (`lyricsRequested`, sekali pakai) ->
   `MvFullPlayer(openLyricsRequested, onOpenLyricsHandled)` yang membuka panel lirik. Tidak ada rute lirik terpisah:
   lirik memang panel di dalam pemutar penuh. Uji: cold start, app di latar, dan pemutar penuh sudah terbuka.
9. ~~Tema~~ — DIKERJAKAN (belum dikompilasi/diuji): overlay memakai `MvTheme(settings, aksen sampul, font)` lalu
   `MvDarkScope` (tetap gelap); aksen, latar gelap, font, dan skala teks mengikuti pengguna. Skala teks hanya
   memperbesar teks, bukan lebar jendela. Dengan tema bawaan aksennya koral. Ungu pekat tetap konstanta.
   Titik rawan kompilasi: getter `@Composable` pada properti top-level, `ts()` kini `@Composable`.
10. ~~Tombol Acak di layar kunci~~ — DIKERJAKAN (belum dikompilasi/diuji): `NowPlaying.shuffle` (dari
    `queue.shuffle`), `NotificationExtra.Shuffle` ("shuffle"), `NotificationButton.Shuffle`, aksi sesi `SHUFFLE`,
    `PlaybackActions.SHUFFLE` -> `UserAction.ToggleShuffle`, ikon `ic_media_shuffle_on/off`, sakelar di Pengaturan.
    Tetap batas 2 tombol tambahan dari 3 pilihan (Ulang, Suka, Acak); pengguna lama tidak berubah. Tes baru di
    `NotificationExtrasTest` dan `NowPlayingTest`.
    Pratinjau lirik di layar kunci — DIKERJAKAN sebagai opt-in (belum dikompilasi/diuji), tanpa rebuild metadata:
    sakelar "Lirik di layar kunci" (`LockLyricsModel`, bawaan mati). `PlaybackService.collectLockLyrics` mengumpulkan
    `ambientLyricFlow` (mesin lirik yang sama; kini `internal`) HANYA saat sakelar hidup + terkunci (siaran
    SCREEN_OFF/ON/USER_PRESENT + KeyguardManager) + memutar. Hasilnya hanya mengganti `contentText` notifikasi
    (`PlaybackNotifications.build(..., lyricLine)`); `MediaSession.setMetadata` tidak dipanggil per baris, dan tidak ada
    `notify` tambahan karena ticker 1 dtk sudah menggambar ulang notifikasi untuk bilah progres. Lirik tanpa waktu,
    keterangan, dan galat tidak ditampilkan (kembali ke nama artis). KETERBATASAN: kontrol media layar kunci Android 13+
    digambar dari metadata sesi, bukan teks notifikasi, jadi di sana baris ini mungkin tidak terlihat (tertulis di
    petunjuk sakelar). Pilihan lain yang SENGAJA tidak dibuat: menaruh baris di metadata sesi tiap ganti baris (menembus
    aturan brief). Uji: terkunci + memutar, seek, jeda (baris terakhir dipertahankan), ganti lagu (baris lama hilang),
    buka kunci (kembali ke artis), lirik tanpa waktu.
11. ~~Foreground service~~ — DIKERJAKAN (belum dikompilasi/diuji): `FloatingPlayerService` kini foreground tipe
    `specialUse` (izin `FOREGROUND_SERVICE_SPECIAL_USE` + `<property>` subtype di manifest), saluran `musicverse_overlay`,
    ID 4712, notifikasi rendah dengan tombol Tutup (VISIBILITY_SECRET). `show()` memakai `startForegroundService`;
    `startForeground` dipanggil di awal `onStartCommand` (juga di jalur yang langsung berhenti). Catatan: tipe
    `specialUse` butuh pembenaran di formulir Google Play bila dirilis di sana.

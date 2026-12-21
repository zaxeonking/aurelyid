# Halaman Listen Together layar penuh seperti Akun (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- `ui/together/TogetherScreen.kt`: `TogetherScreen` memanggil `MvHideShellHeader()` (pola sama dengan `AccountScreen`), jadi header aplikasi (logo + pintasan) hilang selama halaman Together tampil, untuk ketiga keadaan (mulai, menyambung/menunggu, di dalam room).
- Tiga kolom halaman (`PendingPage`, `StartPage`, `RoomPage`) diberi `.statusBarsPadding()` supaya bilah atas sendiri (panah kembali + judul) tidak tertutup status bar.
- Bottom nav dan mini player tidak diubah (Akun juga masih memakainya).
- Uji: Beranda > garis tiga > Buat/Gabung; cek ketiga keadaan, juga di tablet/sidebar (padding status bar nol di sana).

## Ikon avatar baru + label rarity dihapus (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- `ui/together/TogetherAvatarArt.kt`: +10 ikon vektor (Swirl Orb, Star Shard, Wings, Crystal Cube, Pickaxe, Sword, Spellbook, Skull, Slime, Storm Shield). Enum `AvatarRarity` + label Mythic/Legendary/Epic/Rare dihapus dari kisi dan dari teks di bawahnya; ikon kini di tengah ubin.
- `shared/.../together/TogetherProtocol.kt`: `TOGETHER_FACES` +10 kunci emoji (🌀 🌟 🪽 🧊 ⛏ 🗡 📖 💀 🟢 🛡) supaya identitas tersimpan tidak dibuang `TogetherIdentityStore`. Perangkat lama menampilkan emoji itu sebagai teks.
- Bila ada kembaran daftar di server (`protocol.js`), cek apakah memvalidasi isi `face` (selain panjang maks 16).

## Tamu bisa melihat antrean (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Tanpa perubahan server/protokol: `queue`+`index` memang sudah dikirim host ke tamu (disimpan di `roomState`), hanya belum ditampilkan.
- `shared/.../together/TogetherSession.kt`: `TogetherQueueView(nowPlaying, upcoming)` + `TogetherState.toQueueView()` (upcoming = antrean setelah `index`; indeks tak dikenal = kosong; antrean belum ada = null).
- `TogetherController.kt`: `roomState` kini punya setter yang memperbarui `queueView: StateFlow<TogetherQueueView?>` (ikut null saat keluar / ganti peran). StateFlow dedupe, jadi tidak recompose tiap tick posisi.
- `app/together/TogetherModel.kt`: `queueView` diteruskan ke UI.
- `ui/together/TogetherScreen.kt`: `QueueCard` di `RoomPage`, antara kartu anggota dan tombol Keluar, HANYA untuk tamu. Isi: Sedang diputar, "Berikutnya (N)" bernomor + durasi, maks. 50 baris lalu "+N lagu lagi". Lagu lokal host diredupkan dengan keterangan (tamu tidak bisa memutarnya).
- String baru `together_queue_*` (EN + ID).
- Hanya dilihat: tamu belum bisa mengetuk/menghapus/mengurutkan. Sampul lagu belum ditampilkan (teks saja).
- Uji: host memutar playlist, tamu gabung -> kartu muncul; host tambah/hapus lagu -> daftar ikut berubah; host pindah lagu -> nomor maju; tamu jadi host -> kartu hilang.

## Animasi Listen Together (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Semua animasi berhenti sendiri (tidak ada yang berjalan terus), memakai token `MvTheme.motion` (easing monotonic, tanpa pantulan untuk tata letak), dan LANGSUNG (tanpa gerak) bila Kurangi gerakan aktif.
- `TogetherScreen`: halaman mulai / menyambung / di room berganti lewat `AnimatedContent` (fade masuk + naik tipis, fade keluar cepat). `contentKey` = jenis halaman, jadi update status di halaman yang sama (anggota masuk, sinkron) tidak memicu transisi.
- `RoomPage`: avatar anggota muncul bertahap (skala 0,7 -> 1 + fade, jeda 45 ms per anggota, maks. 6); anggota baru yang masuk juga muncul dengan animasi, yang lama tidak mengulang (`key(id)`).
- `QueueCard`: kartu muncul naik tipis; baris antrean muncul bertahap (35 ms, maks. 8 baris); tinggi kartu berubah halus (`animateContentSize`) saat antrean bertambah/berkurang; saat host pindah lagu baris lain tidak memutar ulang animasinya.
- `FaceGrid` (pemilih avatar): latar + bingkai memudar, ikon terpilih membal ke 1,14x (pegas), centang muncul membesar, tekan = skala 0,92 (`mvPressScale`).
- Tidak diubah: kartu kode room, tombol, teks status. Bila terasa kurang/berlebihan, durasi ada di `popIn(...)` dan `transitionSpec` (`TogetherScreen.kt`).

## Hapus tombol "Sinkron lagi" + perbaikan jeda host tidak sampai ke tamu (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- Tombol "Sinkron lagi" dihapus di halaman room (`TogetherScreen.kt`) dan di bar bawah pemutar penuh (`TogetherSheet.kt` `TogetherNoticeLine`, `FullPlayer.kt`). `TogetherNotice.resync` dan string `together_resync` ikut dihapus. Teks "Tidak sinkron" tetap tampil sebagai info.
- `TogetherController.onGuestState`: dulu, selama tamu "Tidak sinkron", SEMUA state host dibuang (`if (outOfSyncFlow.value) return`), termasuk jeda; keluar hanya lewat tombol. Sekarang state baru dari host otomatis mengembalikan tamu ke room (flag dihapus, `appliedState` di-reset, diterapkan penuh).
- `TogetherController.guestPlaying`: `Resolving` kini dihitung memutar. Dulu tamu yang masih resolve dianggap jeda, jadi host jeda -> langkah Pause tidak dibuat dan tamu tetap memutar setelah resolve selesai.
- `TogetherModel.resync()` / `TogetherController.resync()` dibiarkan (tak terpakai UI).
- Uji: host jeda saat tamu (a) sedang memutar, (b) baru ganti lagu/masih memuat, (c) sempat "Tidak sinkron" (mis. memutar lagu dari Cari) -> tamu harus ikut jeda. Efek samping: tamu yang sengaja memutar lagu lain akan ditarik balik ke room pada state host berikutnya (paling lama sekitar 20-30 dtk saat host memutar).

## Konfirmasi keluar room saat tamu memutar lagu sendiri / menutup mini player (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- `PlaybackHost.dispatch`: bila tamu terkunci (`transportLocked`) dan aksinya `PlayQueue` (Cari/Pustaka/playlist), TIDAK langsung diputar; membuat `guestExitRequest`. `startRadio` dan `requestStop()` (mini player diseret tutup, dipanggil `ShellPlayer`) sama. Perintah dari room tetap lewat `dispatchSystem`, jadi tidak terkena.
- `AppRoot.kt`: `MvConfirmDialog` "Keluar dari room?" + kode room. Setuju = `togetherModel.leave()` lalu aksi yang tertunda dijalankan. Batal = tidak ada yang terjadi (lagu room tetap).
- String `together_exit_*` (EN + ID). Nama room = kode room (room belum punya nama).
- Tidak dikonfirmasi: tombol tutup di notifikasi / geser notifikasi / timer idle layanan (app bisa tidak terlihat); tetap keluar otomatis seperti sebelumnya.
- Catatan: jalur lama "Tidak sinkron" (tamu memutar lagu lain tanpa tanya) kini praktis tak terjadi lewat UI; auto-resync dari perbaikan sebelumnya tinggal jadi jaring pengaman.
- Uji: tamu ketuk lagu di Cari -> dialog; Batal = tetap ikut room; Setuju = keluar + lagu itu diputar. Seret tutup mini player -> dialog; Setuju = keluar + player tertutup. Host tidak terpengaruh.

## Ruang kosong bawah halaman Together dipangkas (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. `TogetherScreen.kt`: padding bawah `PendingPage`, `StartPage`, `RoomPage` dari `contentPadding + 72.dp` jadi `+ 24.dp` (sama dengan `AccountScreen`). Uji: gulir sampai dasar di ketiga halaman; kartu berhenti dekat bottom nav, tanpa ruang kosong panjang.

## Bilah atas (panah kembali + judul) tetap saat digulir (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. `TogetherScreen.kt`: `PendingPage`, `StartPage`, `RoomPage` dipecah jadi kolom luar (status bar + padding atas + horizontal) berisi `TogetherTopBar(up)` (composable baru, di akhir berkas) dan kolom dalam `weight(1f)` yang `verticalScroll` + padding bawah. Jarak 16 dp di bawah bilah atas pada RoomPage dipertahankan lewat `Spacer`. Uji: gulir di ketiga halaman; panah kembali harus diam di atas, isi bergulir di bawahnya.

## Hanya tombol kembali yang menempel; judul ikut tergulir (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Menggantikan bilah atas tetap di atas. `TogetherScreen.kt`: tiap halaman kini `Box` { kolom gulir penuh (judul `TogetherTitleRow` jadi anak pertama, ikut tergulir) + `TogetherBackButton` melayang di pojok kiri atas }. Tombol berlatar bulat `MvSurfaceRole.Raised` supaya terbaca di atas isi. Uji: gulir di ketiga halaman; tombol diam, judul naik bersama isi.

## Bunyi anggota masuk/keluar room (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- `together/TogetherPresenceSounds.kt` (baru, dipasang di `MusicVerseApp` di sebelah `TogetherRequestNotifier`): membandingkan daftar anggota `InRoom` antar state. Ada yang baru = nada naik, ada yang hilang = nada turun. Diri sendiri dan state awal saat baru masuk tidak berbunyi; sambung ulang tidak mereset daftar.
- `res/raw/together_join.wav` dan `together_leave.wav`: dua nada sinus pendek (±0,25 dtk) buatan sendiri (skrip Python), bukan salinan suara Discord. Bisa diganti berkas lain dengan nama sama.
- `SoundPool` + atribut sonifikasi: tidak meminta fokus audio (musik tidak terpotong), ikut volume sistem/mode senyap. Volume 0,7 di `VOLUME`.
- Perbaikan (29 Nov 2026): usage SoundPool diganti dari ASSISTANCE_SONIFICATION ke MEDIA, karena sonifikasi mengikuti volume "sistem" (sering 0/senyap) sehingga tidak terdengar. Sekarang mengikuti volume media. Ada log tag `TogetherSounds` bila file gagal dimuat / belum siap.
- Belum ada pengaturan untuk mematikannya. Uji: host + 1 tamu; tamu masuk -> host dengar nada naik; tamu keluar -> nada turun; tamu sendiri tidak berbunyi saat baru masuk.

## Login terhubung ke Listen Together, tahap F (28 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat; tanpa tes (permintaan pemilik). Detail lengkap + uji manual: `CATATAN-listen-together.md` bagian 31. Server perlu `npx wrangler deploy` (ada `FIREBASE_PROJECT_ID` baru di `wrangler.toml`).
- Pengguna yang login: halaman mulai Together menampilkan foto + nama depan akun (bukan kolom nama/emoji), tautan "Masuk sebagai tamu saja" untuk memilih tamu. Di room: foto profil + centang kecil untuk anggota berakun.
- Worker memverifikasi ID token Firebase (`auth.js`); host berakun bisa kembali jadi host tanpa `hostToken`; kick berlaku lintas perangkat untuk akun.

## Host menutup lagu = room tetap, tamu ikut tertutup (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`. Tanpa perubahan server (`parseState` sudah menerima `track: null`).
- `TogetherController.onHostSnapshot`: dulu pemutar host ditutup (Stop) = `leave()` + `Ended(REASON_HOST_STOPPED)` (room bubar). Sekarang blok itu dihapus (`hostHadTrack` ikut dihapus): state tanpa lagu dikirim seperti biasa, host TETAP di room.
- `TogetherController.applyToPlayer`, langkah `GuestStep.Stop`: dulu hanya `Pause`; sekarang `remote(UserAction.Stop)` sehingga mini player tamu ikut tertutup. Tidak memicu "tamu menutup sendiri -> keluar room" karena `appliedState.track` sudah null dan perintah lewat `remote` (jalur sistem, tanpa dialog).
- `mergeQueue`: bila host tak punya lagu, antrean lama tamu dibuang (kartu antrean tidak menampilkan sisa daftar).
- Host memutar lagu lagi -> tamu memuatnya otomatis (`LoadTrack`).
- Tamu menutup lagu: dialog "Keluar dari room?" sudah ada (mini player diseret tutup -> `PlaybackHost.requestStop()`); tidak diubah. Setuju = keluar + player tertutup, Batal = tetap di room.
- `REASON_HOST_STOPPED` + string `together_ended_host_stopped` kini tak dipakai (dibiarkan).
- Uji: (1) host seret tutup mini player -> host tetap di room, mini player tamu ikut hilang, tamu tetap di room; (2) host putar lagu lagi -> tamu ikut memutar; (3) tamu seret tutup -> dialog; Batal = lagu tetap, Setuju = keluar; (4) tamu baru gabung saat host tanpa lagu -> tidak ada yang diputar.

## Tamu patah / loncat maju-mundur (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Dugaan penyebab (belum terbukti): ambang `seek` 250 ms + cek tiap 5 dtk terlalu ketat untuk lagu streaming; tiap `seek` memicu buffering, tamu tertinggal, lalu di-`seek` lagi.
- `TogetherSync.kt`: `SYNC_IGNORE_DRIFT_MS` 250 -> 700 ms (juga batas atas `DriftNudger`, jadi selisih 60-700 ms diredam lewat kecepatan 0,97-1,03x, bukan loncatan); `SYNC_MIN_CORRECTION_GAP_MS` 3 -> 10 dtk. `immediate` (host geser / lagu baru) tetap langsung.
- Tes `TogetherSyncTest` tetap cocok (selisih tes 200 ms = diam, >=1000 ms = seek, jeda tes memakai `minGapMs` eksplisit).
- Uji: host memutar lagu streaming 3+ menit, tamu mendengarkan; posisi tidak boleh melompat sendiri. Bila masih: catat apakah terjadi tiap ~5 dtk atau ~25 dtk (koreksi host), dan kirim logcat.

## Sync otomatis: "Tidak sinkron" tidak bertahan (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Masalah: tamu yang sekali "Tidak sinkron" baru kembali bila host mengirim state BARU; host yang sedang jeda tidak mengirim apa pun, jadi jeda/lanjut host tidak terikuti dan tamu tetap lepas.
- `TogetherController.guestTick`: bila `outOfSync` bertahan >= `TogetherConfig.autoResyncMs` (2 dtk, baru) -> `resync()` otomatis, memakai `roomState` terakhir (selalu diperbarui walau tamu lepas), jadi langsung ikut jeda/lanjut/lagu host.
- `resync()` (dulu tak terpakai UI) kini juga mengosongkan `lastTickAtMs/PosMs` supaya posisi sebelum koreksi tidak dibaca sebagai "geser sendiri" (mencegah lepas lagi).
- `markOutOfSync` mencatat `outOfSyncSinceMs`. Tulisan "Tidak sinkron" tetap muncul sebentar (maks. ±3 dtk) lalu hilang.
- Uji: tamu dibuat lepas (mis. diganggu aplikasi lain / fokus audio hilang), lalu host jeda -> tamu ikut jeda dalam ±3 dtk; host lanjut -> tamu ikut lanjut. Bila lepas terus-menerus tiap ±3 dtk, penyebab lepasnya masih ada (cek logcat).

## Pengaman anti-glitch untuk sync otomatis (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Mencegah sync otomatis (bagian di atas) menimbulkan patah/tarik-lepas-tarik:
- Sync otomatis TIDAK jalan saat pemutar tamu `Resolving`/`Loading`/`Buffering` (jangan memulai ulang pemuatan lagu).
- Jeda berlipat bila lepas terus: 2, 4, 8, 16 dtk (`autoResyncDelayMs`, tes `autoResyncDelayDoublesAndCaps`); hitungan diulang setelah sinkron stabil 30 dtk (`autoResyncResetMs`). Awalnya tetap 2 dtk.
- Deteksi lepas saat memuat lagu room diberi toleransi 10 dtk dari perintah terakhir (`loadGraceMs`, dulu 1,5 dtk): resolve yang lambat tidak lagi dibaca "tamu memutar lagu lain", yang bisa memicu pemuatan ulang berulang.
- State baru dari host juga mengosongkan penanda `outOfSyncSinceMs`.
- Uji: host ganti lagu berkali-kali cepat, tamu dengan jaringan lambat; tamu tidak boleh memuat ulang lagu yang sama atau lompat-lompat. Bila masih, kirim logcat tag Together.

## Mulai bareng + cap jam host + nudge proporsional (29 Nov 2026)
Lihat `CATATAN-listen-together.md` bagian 34 (protokol, perilaku, uji). Ringkas: host menunggu tamu siap saat lagu baru; `ambang seek` 750 ms; nudge proporsional maks. 1,5%; server perlu deploy ulang. Satu tes server lama (`attachmentOf`) diperbaiki karena kurang `pending: false` (bukan akibat perubahan ini).

## Pemutar penuh morph dari/ke kartu pemutar room (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.
Gejala (rekaman layar): di room Together, membuka pemutar penuh hanya meluncur sebagai lempengan dari bawah, menutupnya turun lurus dan kartu room muncul tiba-tiba. Sampul tidak terbang, sudut tidak berubah.
Penyebab: room menyembunyikan MvMiniDock (`MvHideMiniPlayer`) dan memakai `NowPlayingStrip` sendiri, yang tidak pernah mengisi `PlayerSheetState.miniCard/miniCover/miniGhost`, jadi `FullPlayerLayer` jatuh ke jalur cadangan tanpa morph.
- `TogetherScreen` + `RoomPage` menerima `sheet: PlayerSheetState?` (diteruskan dari `AppRoot` = `fullSheet`).
- `NowPlayingStrip`: melapor `miniCard` (kotak kartu) dan `miniCover` (sampul 48 dp), memasang `miniGhost` (salinan strip tanpa permukaan, `ghost = true`), menyembunyikan kartu asli saat `progress > SHEET_HANDOFF_AT`, dan membersihkan semuanya saat keluar komposisi. Seluruh kartu kini bisa diketuk (dulu hanya sampul).
- `PlayerSheetState.miniCornerDp` + `SheetMorphShapeCache(cornerDp)` di `MvAppShell.kt`: radius awal morph = radius kartu room (`sheetRadius`), bukan bentuk daun mini bawaan.
- Uji: buka room, ketuk kartu Playing -> kotak tumbuh dari kartu, sampul terbang; seret/ketuk turun -> menyusut kembali ke kartu tanpa kedip. Cek juga ganti lagu saat pemutar terbuka, dan Kurangi gerakan (harus langsung).
- Belum: seret-naik dari kartu room (MiniDock punya `miniCardPointer`, strip room belum).

## Menu tahan-lama ikon aplikasi: Library + Search (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. `AppShortcuts.kt` (baru) memublikasikan 2 shortcut dinamis (`ShortcutManagerCompat`) dari `MusicVerseApp.onCreate`; tujuan `musicverse://library` dan `musicverse://search` (sudah ditangani `MainActivity.linkFrom`/`RouteCodec`, singleTask -> `onNewIntent`). Dinamis, bukan `shortcuts.xml`, karena build `.dev` mengubah applicationId. Ikon: `ic_shortcut_library.xml`, `ic_shortcut_search.xml`; string `shortcut_library/search` (EN + ID). Uji: tahan ikon -> dua menu muncul; ketuk saat app tertutup dan saat sudah terbuka (harus pindah layar). Tambahan mudah: Unduhan, Dengar bareng.

## Warna ikon menu tahan-lama + notifikasi ikut default (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat.
- `AppShortcuts.kt`: ikon menu tahan-lama kini bitmap adaptif: latar = `AppearancePrefs.savedBg` (bawaan #121212), glif putih diwarnai `AppearancePrefs.notificationColor` (aksen tema, bawaan hijau #1DB954) = sama dengan ikon aplikasi bawaan. Bentuk ikut peluncur. Dipublikasikan ulang di `saveAccent`/`saveBg` (tema berubah). Drawable `ic_shortcut_*` kini glif saja.
- `AppearancePrefs`: `DEFAULT_ACCENT` + `notificationColor(context)` (= `savedAccent` ?: bawaan). Semua notifikasi memakainya (`setColor`); sebelumnya, tanpa aksen tersimpan warna jatuh ke abu-abu sistem, dan Crash/Push/AutoBackup tidak memanggil `setColor` sama sekali.
- Belum: ikon menu tidak diperbarui otomatis saat alias ikon peluncur berganti tanpa perubahan aksen/latar (diperbarui pada peluncuran berikutnya).

## Ikon aplikasi + ikon notifikasi + menu tahan-lama = tema AMOLED (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Menggantikan catatan warna sebelumnya.
- Ikon peluncur bawaan = `ic_launcher_amoled` (latar #000000, logo putih): manifest `android:icon/roundIcon`, alias `MvIcon_amoled` `enabled="true"`, `MvIcon_hijau` `enabled="false"`. `ICON_DEFAULT_ID` (shared `Appearance.kt`) = "amoled" supaya `LauncherIcons.current()` dan "Ikon ikut tema mati" cocok dengan alias yang menyala; tes `AppearanceTest` memakai konstanta ini.
- Notifikasi: `AppearancePrefs.notificationColor` kini selalu putih AMOLED (ikon status `ic_stat_musicverse` tetap monokrom putih); tidak lagi mengikuti aksen tema.
- Menu tahan-lama: latar hitam + glif putih.
- Pembaruan dari versi lama: alias yang aktif ditentukan status komponen di perangkat. Bila pengguna pernah mengganti ikon, alias pilihannya tetap; selain itu peluncur beralih ke ikon amoled (sebagian peluncur perlu beberapa detik/restart peluncur).

## Semua indikator memuat = animasi tiga titik seperti Beranda (20 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. `designsystem/MvSpinner.kt`: `MvSpinner(color, size, modifier)` kini menggambar `MvLoadingDots` (parameter baru `color`), bukan busur berputar. Tanda tangan sama, jadi 25 pemanggil (tombol `MvButton(loading)`, mini player, kontrol pemutar, unduhan, Together, impor/bagikan, pengaturan, dst.) ikut otomatis. Titik = `size * 0.24` (3..9 dp), jarak 0,8x titik, warna = warna pemanggil. Tidak diubah: `mv_boot_spinner` (splash sistem). Uji: tombol dengan `loading`, mini player saat memuat lagu, play/jeda di kartu room, impor tautan; cek tidak terpotong di kotak kecil (mis. 36 dp).

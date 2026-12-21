# Baris lagu ringan ala Mochy (20 Des 2026)
Status: DITULIS, belum dikompilasi/diprofil. Uji di build release/preview: `./gradlew :androidApp:assembleRelease`.

- `MvModifiers.kt` `mvIn`: animasi masuk hanya untuk index < 8 (baris ke-8 dst. tanpa animasi).
- `MyPlaylistScreen.kt`: `mvIn` dilepas dari baris lagu; `animateFloatAsState` geser hanya dibuat saat ada seretan; `onSizeChanged` hanya baris pertama; alpha/warna judul statis (tanpa animasi per baris); `DragHandle` hitung posisi saat drag mulai, bukan tiap frame.
- `SwipeableRow.kt`: `onGloballyPositioned` diganti `onPlaced` (simpan koordinat), `positionInWindow` dihitung saat geser mulai.
- `CoverImage.kt`: motif cadangan dibuang setelah gambar berhasil dimuat.

## Diterapkan ke semua daftar
- `mvIn` dibatasi global (index < 8) sehingga Pustaka, Remote, Cari ikut ringan.
- Warna judul baris statis (tanpa `animateColorAsState` per baris): `MvContent.kt` (`MvTrackRow`, dipakai Cari/Riwayat/Unduhan), `HomeComponents.kt`, `LibraryScreen.kt` (baris playlist), `TransferQueueSection.kt` (label).
- `SearchComponents.kt`: alpha terkunci hanya dipasang bila perlu.
- `SwipeableRow` dan `CoverImage` sudah global, jadi semua layar yang memakainya ikut.

## Together: loading terlihat (20 Des 2026)
Belum dikompilasi.
- `TogetherModel.kt`: `publicRoomsLoaded` (true setelah pengambilan direktori room publik pertama selesai).
- `TogetherLobby.kt` + `TogetherScreen.kt`: "Room aktif" menampilkan tiga titik (`MvLoadingDotsBlock`) selama belum selesai dimuat, bukan "Belum ada room".
- `TogetherScreen.kt`: tombol Buat/Gabung berputar (`loading`) sejak diketuk sampai menyambung, gagal/berakhir, atau 12 detik; ketukan ganda diabaikan.
- `TogetherChat.kt`: Obrolan publik yang sedang menyambung menampilkan tiga titik + teks.

## Together: loading memuat lagu (20 Des 2026)
Belum dikompilasi.
- `TogetherModel.kt`: `nowPlayingLoading` (status Resolving/Loading/Buffering).
- `TogetherScreen.kt` (`NowPlayingStrip`): sampul digelapkan + spinner, tombol putar/jeda jadi spinner, label status "Memuat lagu…" berwarna aksen selama lagu dimuat atau tamu sedang menyinkronkan.
- `strings.xml` (EN + ID): `together_state_loading`.

## Together: menu titik tiga dirapikan + popup Requests (20 Des 2026)
Belum dikompilasi. Pratinjau: `preview-menu-room-baru.png`, `preview-requests-tanpa-room-settings.png`.
- `TogetherSheet.kt` (`HostControls`): entri "Room settings" + dialognya dihapus dari popup Requests (`HostSettingsDialog` jadi tak terpakai, boleh dihapus nanti).
- `TogetherScreen.kt` (`RoomMenuDropdown`): dikelompokkan ROOM / ACCESS / MUSIC / MANAGE dengan judul bagian; centang kiri diganti saklar mini di kanan (`RoomMenuSwitch`, tanpa animasi); "Close room" jadi baris merah tipis terpisah; lebar 300 dp, batas tinggi 80% layar, baris 44 dp. Menu tamu: saklar "ikuti volume" + "Leave".
- `strings.xml` (EN + ID): `together_menu_section_room/access/music/manage`.

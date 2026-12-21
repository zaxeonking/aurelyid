# Pemutar penuh: tombol suka + lirik layar penuh

- Tombol hati di kanan judul/artis (pemutar penuh). Terisi + warna aksen bila lagu aktif ada di Lagu Disukai; ketuk = suka/batal suka
  lewat `SearchModel.toggleLike` (sama dengan geser kiri di daftar), hasilnya toast "Ditambahkan ke / Dihapus dari Lagu Disukai".
  Status dibaca dari `userPlaylistRepository.playlists()` (playlist `my-liked`) di AppRoot, hanya selama pemutar penuh tersusun.
- Saat mode lirik (ikon mik) menyala, tombol layar penuh (ikon panah keluar) muncul di KIRI hati.
- Layar penuh lirik (`FullLyricsLayout` di FullPlayer.kt): lirik memenuhi layar; di bawah hanya sampul kecil 64 dp, judul, artis (warna aksen),
  tombol keluar layar penuh, menu titik tiga, seek bar + status. Latar: rona aksen dari atas. Tombol Kembali = keluar layar penuh.
- File: FullPlayer.kt, PlayerIcons.kt (Maximize, Minimize, HeartFilled), AppRoot.kt, strings.xml (player_like, player_unlike,
  player_lyrics_fullscreen, player_lyrics_fullscreen_exit).
- Belum dikompilasi/diuji di perangkat. Perlu dicek: posisi tombol di baris judul saat judul panjang, tampilan rona latar, dan
  perilaku seret-tutup di layar penuh.

## Rona warna sampul (semua mode pemutar penuh)
- Rona latar kini mengikuti WARNA SAMPUL lagu aktif (`CoverAccentSync` + `CoverAccent`, cache dipakai bersama; tidak bergantung opsi
  "aksen ikut sampul" di Tema) dan dipasang di `MvFullPlayer`: gradien dari atas (alpha 42% -> transparan di 65% tinggi) untuk mode sampul,
  mode lirik, dan lirik layar penuh. Warna berganti halus 500 ms saat lagu berganti; tanpa warna layak jatuh ke aksen tema.
- Cahaya bundar di belakang sampul (`CoverWithGlow`) ikut warna sampul juga.
- Belum diuji di perangkat: kekuatan rona (42%) bisa disetel di `MvFullPlayer` (`drawBehind`).

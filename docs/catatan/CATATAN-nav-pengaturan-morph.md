# Catatan: nav jadi satu tombol + disc terkunci di Pengaturan

Belum dikompilasi dan belum dilihat di perangkat (tidak ada Gradle/Kotlin di lingkungan kerja ini). Jalankan
`./gradlew :shared:allTests :androidApp:assembleDebug`, lalu cek di HP.

## Perilaku
- Masuk Pengaturan (HP, layout BottomBar): bilah nav menciut (morph) jadi SATU lingkaran di kiri = tab tempat terakhir masuk
  (`NavState.selectedTab`: tab pemilik rute di bawah Pengaturan). Ketuk lingkaran = ke tab itu (keluar dari Pengaturan).
- Pemutar dikunci jadi disc di kanan bawah (sejajar lingkaran nav). Tidak bisa jadi kartu/penuh/pindah sisi selama di Pengaturan.
  - Tadinya kartu: kartu menggulung jadi disc (animasi yang sudah ada), baru disc turun ke baris nav. Keluar: disc naik dulu, baru kartu tumbuh.
  - Tadinya sudah disc (diciutkan pengguna atau disc sementara karena gulir): keluar tetap disc.
- Gestur disc di Pengaturan: ketuk 1x = putar/jeda; ketuk 2x cepat = berikutnya; ketuk 2x berjeda = sebelumnya;
  tahan lama = hapus lagu (`actions.onStop`, sama dengan kartu diseret ke bawah: hentikan + kosongkan pemutar).

## Berkas
- `shared/.../navigation/ShellLayout.kt`: `miniPlayerPresentation(..., lockedDisc)`; tes `settingsLocksPlayerToDiscOnPhoneOnly`.
- `shell/MvBottomNav.kt`: parameter `collapsed`; lebar kotak menyusut (`collapsingBarWidth`), isi tetap diukur selebar penuh
  (`pinnedFullWidth`) lalu digeser supaya tab terpilih ke tengah lingkaran; tab lain memudar, lensa dan nama tab memudar.
  Semua dibaca di fase layout/gambar (tanpa recomposition per frame).
- `shell/MvAppShell.kt`: `settingsMode`, `discLock` (dilepas SETELAH disc naik), `dockDrop` (disc turun 76 dp ke baris nav).
- `ui/player/MiniDock.kt`: `lockedDisc` + `lockedDiscPointer`; posisi dasar disc meluncur saat sisi dipaksa kanan.

## Konstanta yang bisa disetel (MiniDock.kt)
- `LOCKED_FAST_GAP_MS = 260`: jeda ketukan 1 -> 2 yang dihitung "cepat" (next).
- `LOCKED_SLOW_GAP_MS = 620`: batas ketuk ganda "berjeda" (prev). Ketuk tunggal (putar/jeda) baru jalan setelah jeda ini,
  jadi ada tunda ~0,6 dtk. Itu harga membedakan 1x / 2x / 2x-berjeda.
- `LOCKED_DELETE_HOLD_MS = 900`: lama tahan untuk hapus lagu (disc mengecil perlahan sebagai tanda).

## Perlu dicek di HP
- Morph nav (lebar + geser ikon ke tengah) mulus, lingkaran 64 dp tidak gepeng.
- Disc 72 dp sejajar lingkaran 64 dp (turun 76 dp); tidak menutupi lingkaran di layar sempit.
- Pengguna dengan disc di sisi kiri: saat keluar ke kartu, sisi disimpan jadi kanan (disc sempat di kanan).
- Layar lebar (Sidebar): tidak berubah.

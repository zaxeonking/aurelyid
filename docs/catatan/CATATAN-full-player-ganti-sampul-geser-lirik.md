# Full player: animasi ganti sampul, tanpa menu tahan-lama, geser turun di lirik (BELUM di-build, BELUM dites di perangkat)

## Diubah (ui/player/FullPlayer.kt saja)
- Ganti lagu (tombol Next/Prev atau geser sampul): sampul lama geser keluar + mengecil + memudar, sampul baru geser masuk
  dari sisi arah gerak (maju dari kanan, mundur dari kiri; pegas 0,86/320). Sebab lain (lanjut otomatis, pilih dari
  antrean) selalu maju. Prev yang hanya mengulang lagu (>3 dtk) tidak menganimasikan sampul. Kurangi-gerakan: ganti langsung.
- Geser sampul kiri/kanan: sampul ikut jari (0,55x; tertahan 0,2x bila tak ada lagu tujuan), lepas = pegas kembali.
- Tahan lama pada sampul tidak lagi membuka menu (`detectTapGestures(onLongPress)` dihapus). Menu tetap dari tombol titik tiga.
- Geser turun di panel lirik: `LazyColumn` menelan seretan, jadi `fullSheetDragClose` mundur. Ditambah `NestedScrollConnection`
  di pembungkus lirik: sisa seretan ke bawah (daftar sudah di paling atas) menurunkan lapisan; naik lagi = lapisan naik dulu;
  lepas: proyeksi progres + v*0,18 < 0,8 (FULL_CLOSE_PROJECTION) = tutup ke mini, selain itu kembali penuh.

## Perlu dicek di perangkat
- Arah animasi sampul saat tombol Next/Prev dan saat geser.
- Seretan turun di lirik pada posisi paling atas vs sudah tergulir; lirik layar penuh juga.

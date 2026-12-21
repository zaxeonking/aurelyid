# Playlist: kolom cari membuka halus + menutup sendiri saat papan ketik hilang

- Kolom filter kini item `LazyColumn` yang selalu ada; isinya dibungkus `MvReveal(filtering)` (buka/tutup tinggi + memudar) tanpa `animateItem`,
  jadi tidak ada sisip/hapus item yang bikin kedip dan daftar di bawahnya turun/naik mulus bersama tinggi kolom.
- Fokus + papan ketik diminta langsung setelah satu bingkai (tidak menunggu gulir), gulir ke kolom berjalan bersamaan.
- Papan ketik pernah tampil lalu hilang (mis. tombol kembali) sementara kolom kosong -> kolom cari ikut tertutup. Ada ketikan = tetap terbuka.
- Belum dikompilasi/diuji di perangkat. Perlu dicek: apakah gulir + papan ketik terasa pas bersamaan di perangkat.

# Gulir lebih mulus (26 Nov 2026)
Belum dikompilasi/diuji/diprofil di HP. Dua titik mahal yang ditemukan dari membaca kode:

1. designsystem/MvBackdrop.kt `mvBackdropBlur`: layer blur kaca (mini player melayang) direkam seukuran SELURUH halaman lalu dipotong ke elemen.
   RenderEffect blur dihitung per piksel layer, jadi saat halaman digulir (layer sumber berubah tiap frame) GPU memburamkan satu layar penuh
   tiap frame. Kini layer blur seukuran elemen kaca saja (isi digeser ke wilayah di belakang elemen). Tampilan sama, biaya GPU jauh lebih kecil.
   (Hanya Android 12+ dan gaya permukaan Kaca.)
2. shell/MvAppShell.kt `mvTopEdgeFade`: lapisan Offscreen untuk seluruh area halaman selalu menyala. Kini hanya menyala saat halaman sudah
   tergulir (fade tepi atas memang baru ada saat itu); di posisi paling atas memakai Auto.
Bila masih patah-patah: sebutkan layar dan tipe HP; kandidat berikutnya = bayangan `.shadow(8.dp)` pada kartu Beranda, blur di ArtistHero /
TrackResultsSection / VideoMode, dan MiniPlayer yang menggambar ulang tiap frame.

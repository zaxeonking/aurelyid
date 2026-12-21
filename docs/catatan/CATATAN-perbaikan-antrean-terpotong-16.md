# Perbaikan: panel antrean hanya memuat 16 baris (antrean 79 lagu)

**Gejala:** header "Antrean 1 / 79", tetapi daftar "Berikutnya" berhenti di nomor 16 dan sisanya kosong walau digulir.

**Penyebab:** `UpcomingList` di `ui/player/QueuePanel.kt` hanya menyusun baris yang terlihat (jendela baris). Jendela dihitung dari
`boundsInRoot()` area gulir lewat `onGloballyPositioned`. Callback itu tidak terpanggil ulang bila panel hanya berubah lewat transform
`graphicsLayer` (animasi morph sheet), dan `boundsInRoot()` terpotong saat panel belum penuh terlihat. Hasilnya jendela macet di
`FIRST_PAINT_ROWS = 14` (baris 0..14 = nomor 2..16).

**Perbaikan:** jendela kini dihitung dari nilai layout murni: `scroll.value`, tinggi viewport (`onSizeChanged`), dan tinggi blok header
di atas daftar (`onSizeChanged`). `listTop`/`viewTop`/`viewBottom` dihapus. Posisi layar untuk gulir otomatis saat seret dibaca
langsung dari `positionInRoot()` pada saat dipakai, dan loop gulir otomatis dilewati bila viewport belum terukur.

**Cek manual:** buka panel, gulir cepat ke lagu ke-79 (semua baris terisi); seret urut ulang dekat tepi atas/bawah (gulir otomatis jalan).

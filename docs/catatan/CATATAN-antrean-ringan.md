# Antrean tidak berat saat dibuka (26 Nov 2026)
Belum dikompilasi/diuji di HP.

Penyebab: `MvQueuePanel` menyusun SEMUA lagu "Berikutnya" sekaligus (Column + verticalScroll, bukan lazy). Tiap baris punya sampul (muat gambar),
animateFloatAsState, tombol, pendeteksi seret, dll., jadi antrean 200+ lagu = 200+ baris disusun di frame pertama. Daftar juga dihitung ulang
(`upcomingTracks` + 2x `map`) tiap snapshot pemutar berubah.

Perbaikan (ui/player/QueuePanel.kt):
- Jendela baris: hanya baris yang terlihat + 5 penyangga yang disusun; sisanya Spacer setinggi baris (rowHeight seragam), jadi panjang gulir
  dan hitungan seret/urut ulang tidak berubah. Baris yang sedang diseret / baru dilepas tetap disusun walau keluar jendela.
  Baris diberi `key(pos)` agar state animasi tidak tertukar saat jendela bergeser. Sebelum tinggi baris terukur: 14 baris pertama.
- `upcoming`, daftar track, dan nomor di-`remember` (hanya hitung ulang bila antrean/urutan berubah).
Yang perlu dicek di HP: seret urut ulang dengan auto-scroll di antrean panjang, dan gulir cepat (baris kosong sesaat tidak boleh terlihat).

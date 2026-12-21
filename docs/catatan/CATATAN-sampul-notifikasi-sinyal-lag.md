# Sampul notifikasi tetap langsung muncul saat sinyal lag

**Gejala:** ganti lagu di sinyal lemah/lag, notifikasi + layar kunci menampilkan ikon bawaan sampai sampul selesai diunduh (bisa 10 dtk).

**Penyebab:** `PlaybackService.render` mengosongkan `cover` tiap ganti lagu lalu mengunduh dari nol (`CoverLoader` hanya memo 16 sampul di RAM, tanpa cache disk, tanpa ulang, tanpa pramuat).

**Perbaikan:**
- `CoverLoader`: cache DISK (`cacheDir/notif-covers`, 60 berkas, LRU) untuk sampul jaringan; `peekCached` (memo -> disk); unduhan diulang 2x, batas waktu 6 dtk; `prefetch`.
- `PlaybackService.prefetchUpcomingCovers`: tiap lagu/antrean berubah, sampul lagu aktif + 2 lagu berikutnya (urutan putar, acak ikut; sumber lokal/unduhan ikut) diunduh duluan. Saat lagu ganti, `loadCover` menemukannya di memo dan sampul terpasang di render yang sama (notifikasi + `MediaSession` memakai bitmap yang sama).
- Dynamic Island sudah dihapus (lihat CATATAN-hapus-dynamic-island.md); yang dimaksud di sini notifikasi media + layar kunci.

**Belum:** dikompilasi / dicoba di perangkat. Uji: putar playlist, matikan data setelah lagu 1 mulai, tekan Next -> sampul lagu 2 tetap tampil; lalu Next lagi (lagu 4+ yang belum dipramuat) = tetap ikon bawaan sampai online (wajar).

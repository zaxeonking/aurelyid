# Animasi ✓ pada tombol kartu hasil (antrean / playlist)

Tombol bulat di kartu hasil Cari (`HeroRoundButton`) kini punya parameter `done`: ikon mengecil, memudar, dan berputar
sedikit menjadi ✓ beraksen (wadah ikut beraksen), lalu kembali dengan arah sebaliknya. Durasi mengikuti pengaturan gerak
(`mvAnimatedFloat`/`mvAnimatedColor`).

| Tombol | Perilaku |
|---|---|
| Tambah ke antrean (`ListEnd`) | Berhasil (Started/Added/Moved) -> ✓ ±1,4 dtk -> ikon semula. Duplikat/sudah diputar/ditolak -> tanpa ✓, toast saja. |
| Tambah ke playlist (`ListPlus`, hasil cari lagu) | Setelah lagu masuk playlist lewat sheet -> ✓ MENETAP. Ketuk ✓ -> lagu keluar dari playlist -> animasi kembali ke ikon semula. |
| Tambah/Perbarui playlist (tautan playlist) | ✓ sebentar saat status berubah jadi "sudah jadi playlist", lalu kembali. |

## Detail
- ✓ menetap diturunkan dari `TrackPlaylistIndex` (sama dengan label "Sudah ada di ..."), jadi tetap benar setelah keluar-masuk
  layar, dan ikut berubah bila lagu dihapus dari playlist di tempat lain. "Lagu Disukai" tidak dihitung.
- Ketuk ✓ memanggil `SearchModel.removeFromPlaylist` -> `removalTarget` (shared): bila lagu ada di beberapa playlist, yang
  dikeluarkan adalah yang paling baru diubah (hampir selalu yang baru ditambahi). Toast: "Dihapus dari playlist".
- `onAddToQueue` di `trackResultsItems` sekarang mengembalikan `Boolean` (berhasil atau tidak).
- Deskripsi aksesibilitas tombol berganti jadi "Hapus dari playlist" saat ✓ menetap.
- Tes baru: `RemovalTargetTest` (2 kasus). Belum dikompilasi: jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

## Ikon Muat ulang berputar sampai selesai
- `Modifier.mvSpin(spinning)` (`MvMotionKit.kt`): 1 putaran = 0,9 dtk linear, terus selama `spinning`. Saat selesai, putaran yang
  sedang berjalan dituntaskan sampai posisi semula (tidak berhenti miring). Mode kurangi gerak: tidak berputar.
- **Kartu hasil Cari** (lagu, tautan lagu, tautan playlist): saat Muat ulang, hasil lama TETAP tampil (sebelumnya diganti kerangka,
  jadi tombolnya ikut hilang) dan ikon Muat ulang berputar; ketukan saat berjalan diabaikan. Pencarian baru tetap memakai kerangka.
  Deteksi: status `Loading` + hasil lama ada + `result.url == input` (muat ulang = permintaan yang sama).
- **Playlist saya**: selama "Perbarui playlist" berjalan, tombol bulat Muat ulang yang berputar muncul di samping tombol ⋯,
  hilang setelah selesai (`MvRoundAction(spinning = true)`).
- Panel Artis belum punya tombol Muat ulang, jadi belum ada yang diputar di sana.

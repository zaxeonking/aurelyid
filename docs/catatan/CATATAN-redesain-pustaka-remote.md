# Redesain Pustaka Spotify & YouTube Music (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests`, `:androidApp:assembleDebug`, lalu cek di perangkat.
CATATAN: gambar referensi yang disebut di brief TIDAK ikut terunggah; desain mengikuti teks brief. Kirim gambarnya bila ingin disesuaikan.

## Berkas
- BARU `ui/library/RemoteUi.kt`: satu set komponen (bilah atas, tab garis bawah bergerak, cari+urut, sampul+lencana, baris daftar, kerangka memuat,
  blok kosong/galat, pesan, penanda 5 status sinkron). Skala dan aturan permukaan tertulis di komentar atas berkas.
- DITULIS ULANG `ui/library/RemoteLibraryScreen.kt` (bagian daftar) dan `ui/library/RemotePlaylistDetail.kt`.
- `AvailabilityPanel`: parameter `compact` (sudut 8 dp, bantalan kecil, tanpa teks petunjuk); pemakai lain tidak berubah.
- `FilterField`: parameter `shape` (bawaan tetap pil).
- `RemoteLibraryModel.RemoteOpen`: `syncedAtMs`, `syncFailed` (diisi di `addToLibrary`; logika sinkron TIDAK diubah).
- BARU `shared/library/RemoteListArrange.kt` + `RemoteListArrangeTest`: saring + urut (Urutan akun / A-Z / Terbanyak) di sisi klien.
- String baru `remote_*` (EN + ID).

## Perilaku
- Daftar: kembali (ikon), judul + titik warna layanan + jumlah, tab garis bawah (garis aksen meluncur), cari + urut (muncul bila >= 6 item),
  baris 56 dp (artis = bulat). "Sudah ada di MusicVerse" = lencana centang aksen di sampul (ada deskripsi aksesibilitas), bukan baris teks.
  Memuat = kerangka berdenyut; kosong/galat = blok seragam. Baris masuk dengan memudar+naik (`mvIn`), tekan mengecil halus.
- Detail: sampul 200 dp, judul, "N lagu • durasi", "Dari <layanan>", status sinkron (Belum disinkronkan / Menyinkronkan / Tersinkron /
  Ada di MusicVerse / Perlu diperiksa) dengan ikon+warna yang bertransisi, tombol Sync again / Tambah ke Pustaka (+ Ikuti untuk artis),
  pemeriksaan audio ringkas (n/total + bilah, hasil, Lihat / Cek ulang / Cari manual tetap ada), lalu daftar lagu dengan lencana + nama playlist.
- "Perlu diperiksa" muncul bila sinkron gagal atau pemeriksaan audio menemukan lagu tak ditemukan / belum bisa diperiksa.

## Batasan yang jujur
1. "Terakhir disinkronkan" hanya diketahui untuk sinkron yang terjadi di sesi ini; waktu sinkron lintas sesi belum disimpan di mana pun
   (butuh kolom baru di basis data, sengaja tidak disentuh). Sebelum itu tampil "Ada di MusicVerse" + petunjuk.
2. Menu tindakan per lagu/baris TIDAK ditambahkan: fitur itu belum ada di layar remote (pemutaran juga belum ada).
3. Transisi elemen bersama (sampul -> detail) belum ada; diganti masuk bertahap (`mvIn`).
4. `MvButton` masih bentuk pil (komponen bersama seluruh aplikasi); yang dihindari pil: tab, cari, baris, pesan, panel, sampul.
5. Warna titik layanan (hijau Spotify / merah YTM) ditulis langsung di layar, belum jadi token tema.

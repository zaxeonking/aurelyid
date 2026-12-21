# Catatan: Banner pembaruan bergaya notifikasi heads-up

Banner pembaruan (`ui/update/UpdateBanner.kt`) sekarang meniru notifikasi heads-up dari video referensi.

- **Posisi**: tengah-atas, tepat di bawah bar status (sebelumnya melayang di atas bilah bawah). `AppRoot` memakai
  `Alignment.TopCenter`; parameter `bottomPadding` dihapus.
- **Animasi masuk**: pil kaca kecil dan kosong melebar dari tengah-atas (720 ms) -> ikon + teks memudar dari buram ke
  tajam (mulai 380 ms) -> dua tombol pil naik dari bawah kartu (mulai 900 ms). Keluar: tombol dan isi memudar, kartu
  mengecil kembali ke atas (260 ms). "Kurangi gerakan" = tanpa animasi.
- **Tepi**: cincin menyala bergradasi cyan -> biru -> ungu -> merah muda, berputar tiap 5 dtk, cahaya "bernapas".
- **Kartu**: warna mengikuti tema dan mode (terang/gelap): permukaan `mvSurface(Card, floating = true)` (kaca diblur bila
  didukung, selain itu nyaris pekat; gaya Garis dipaksa solid supaya tulisan halaman tidak tembus), teks `ink`/`inkMuted`,
  tombol pil `raised`, ikon aksi berwarna aksen. Cincin menyala memakai warna tema (aksen, aksen lembut, coral, aksen dalam).
  Poles (22 Nov 2026): tombol utama terisi aksen tema (teks `onAccent`; gagal = `danger`/`onDanger`), "Nanti" tetap netral; ikon/teks aksi pakai `accentDeep` di mode terang; cahaya luar cincin 70% di mode terang; lencana ikon bercincin aksen. Tidak dikompilasi.
  Isi kartu: ikon aplikasi, baris kecil "MusicVerse versi lama -> baru",
  judul tahap, penjelasan. Tombol: "Nanti" (ikon silang) dan aksi utama (Perbarui/Pasang/Coba lagi).
- **Mengunduh**: batang progres di dalam kartu, tombol disembunyikan.
- **Tarik ke atas** pada kartu = "Nanti".

Belum ada: cincin di sekitar lubang kamera.

## Posisi (22 Nov 2026): sejajar "Good evening"
Belum dikompilasi/dijalankan. Penyebab kartu terlalu turun: kartu ada di dalam area halaman (sudah di bawah bar status) tetapi `UpdateBanner` menambah `windowInsetsPadding(statusBars)` lagi = bar status terhitung DUA kali (~41 dp). Inset itu dibuang; `TOP_GAP` = 8 dp supaya tepi atas kartu sejajar teks "Good evening". Geser dengan mengubah `TOP_GAP`.

## Banner tertutup header (18 Des 2026)
Belum dikompilasi/dijalankan. Gejala: banner pembaruan / popup sync (yang turun dari atas) tertutup header. Penyebab: keduanya
dipasang DI DALAM isi halaman (lambda `MvAppShell` di `AppRoot`), padahal `MvCompactTitle` (judul kecil Pustaka/Unduhan/
Pengaturan saat digulir) digambar shell SESUDAH halaman = di atasnya, dan halaman non-Beranda diberi `mvTopEdgeFade`
(gradasi warna latar 20 dp teratas) yang ikut memudarkan banner. Perbaikan: `UpdateBanner` dan `LoginSyncBanner` dipindah ke
lapisan atas `AppRoot`, di luar shell (sebelah `LoginSyncTopBar`, di bawah video layar penuh), dengan `statusBarsPadding()`
sendiri. Akibat: banner kini juga tampil di atas pemutar penuh, dan jaraknya sama di semua halaman (bar status + 8 dp;
sebelumnya halaman non-Beranda 16 dp). `MvTopNotice` (toast pil) tidak berubah: itu `Popup` jadi sudah selalu di atas.

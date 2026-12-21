# Kejutan Speed dial: animasi kocok kartu - 2026-12-16
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

- Ketuk petak Kejutan -> sheet: 6 kartu dikocok (1,3 dtk), satu terbalik (0,5 dtk), hasil tampil 0,9 dtk, lalu diputar/dibuka.
- "Lewati" = langsung ke hasil. Tutup sheet (Kembali/geser/ketuk luar) = batal. Kurangi-gerakan = langsung, tanpa sheet.
- Berkas: `ui/home/SurpriseReveal.kt` (baru), `HomeGrids.kt`, `strings.xml` (en, in). Dadu berputar di petak dihapus.
- Kartu "Kejutkan aku" di layar Cari (mood) tidak diubah.

## Kolam undian ala Mochy
- Dulu: isi petak Speed dial (sematan, Quick picks, terlupakan) + tautan.
- Kini: terbanyak didengar 30 hari (20), favorit terlupakan, 15 lagu terbaru, Quick picks. Hanya lagu bersampul, tanpa "tidak suka". Kolam < 4 = perilaku lama.
- Radio sesudah lagu terpilih tidak diubah.

## Radio dan rekomendasi Beranda
- Radio pemutar: dulu radio artis Deezer, kini radio YouTube Music (cadangan Deezer), sama seperti Quick picks.
- "Because you often listen to …": radio YouTube Music dari lagu terakhir artis itu.
- Belum diubah: saringan radio (batas per artis, lagu baru diputar diturunkan), bagian genre, chart, deretan kurasi.
- [?] Jalur radio YouTube Music belum pernah diuji terhadap respons asli; bila gagal, diam-diam jatuh ke Deezer.
- Lanjutan: radio pemutar kini mengikuti urutan sumber (tanpa batas per artis / penurunan lagu baru diputar; "tidak suka" dan kembar tetap disaring). Rekomendasi dari riwayat pencarian juga memakai radio YouTube Music.

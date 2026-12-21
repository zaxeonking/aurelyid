# Mode ambient

Layar penuh gelap untuk HP yang sedang diisi daya / disandarkan. Dibuka dari pemutar penuh (tombol piringan di baris
bawah, di antara Lirik dan Pengaturan suara). Ditutup dengan tombol X (muncul saat layar diketuk) atau Kembali.

## Isi
- **Sampul bertab (map/sleeve)**: kartu berbentuk map dengan tab di kanan, piringan sampul yang berputar saat lagu
  jalan (diam saat jeda; diam juga bila "kurangi gerakan" aktif), latar titik halftone berwarna sampul, panel abu-abu di
  kiri dengan judul vertikal + artis, pita silang, bidikan, percikan. Semua teks dari data lagu; tidak ada gambar/teks
  pihak ketiga.
- **Atas**: jam (ikut 12/24 jam sistem), baterai real-time (persen, kilat + hijau saat mengisi, kuning <= 20, merah <= 10),
  jaringan real-time (Wi-Fi / data seluler / kabel / lainnya / tidak ada koneksi; diredupkan bila belum ada internet).
- **Bawah (saat diketuk)**: sebelumnya / putar-jeda / berikutnya, lalu penggeser **volume media sistem** (sama dengan
  tombol fisik; ketuk ikon speaker = bisu/bunyi). Kontrol memudar sendiri setelah 5 dtk.
- Bar sistem disembunyikan + layar tetap menyala selama ambient; isi bergeser 8 dp tiap menit (cegah burn-in OLED).
- Landscape pendek: sampul kiri, info + kontrol kanan.

## Berkas
- `shared/.../playerui/AmbientMode.kt` (+ `AmbientModeTest.kt`): aturan murni (persen baterai, nada baterai, peta volume,
  format jam, geseran anti burn-in).
- `androidApp/.../ui/player/AmbientMode.kt` layar utama; `AmbientCover.kt` kartu; `AmbientStatus.kt` pembaca
  jam/baterai/jaringan/volume; `AmbientIcons.kt` ikon.
- Diubah: `FullPlayer.kt` (parameter `onOpenAmbient` + tombol), `AppRoot.kt` (state `ambientOpen` + lapisan di atas
  shell), `strings.xml`.

## Keputusan
- Lapisan ambient dipasang di `AppRoot` (sibling shell), bukan di dalam `MvFullPlayer`: seret-tutup lapisan pemutar
  penuh akan menangkap seretan di layar ini.
- Volume = `AudioManager.STREAM_MUSIC`, BUKAN `EngineGain` (itu ducking fokus + sleep timer).
- Volume dibaca ulang tiap 400 ms (bukan `VOLUME_CHANGED_ACTION` yang tidak resmi); berhenti saat layar ditutup.
- Izin: tidak ada tambahan (`ACCESS_NETWORK_STATE` sudah ada).

## Belum terbukti (ditulis tanpa compiler/perangkat) **[?]**
- Kompilasi: sandbox penulis tidak punya Kotlin/Gradle. Kemungkinan yang perlu dibetulkan: impor, tanda tangan
  `drawText`/`arcTo`, `registerDefaultNetworkCallback` di minSdk 23 (sudah dicabangkan).
- Geometri kartu (`FolderTabShape`, `panelPath`, posisi piringan/teks) diturunkan dari satu gambar acuan: perlu dilihat
  di perangkat dan disetel. Judul sangat panjang: ukuran font dikunci 4,5% lebar kartu lalu dipotong titik-titik.
- `setStreamVolume` pada HP yang sedang mode jangan ganggu / volume dikunci kebijakan: dibungkus `runCatching`,
  penggeser akan mental balik ke nilai sistem.

## Tes manual
1. Putar lagu, buka pemutar penuh, ketuk tombol piringan: layar gelap, bar sistem hilang, layar tidak mati sendiri.
2. Colok/cabut charger: kilat + warna hijau muncul/hilang tanpa menutup layar.
3. Matikan Wi-Fi (data nyala) lalu mode pesawat: ikon Wi-Fi -> sinyal seluler -> Wi-Fi coret.
4. Ketuk layar: kontrol muncul, X muncul; tunggu 5 dtk: memudar. Geser volume dan tekan tombol volume fisik: sinkron.
5. Jeda: piringan berhenti; putar: lanjut dari sudut yang sama. Lagu ganti: warna latar/kartu berubah halus.
6. Putar layar ke landscape; Kembali menutup ambient (bukan pemutar penuh); bar sistem kembali.

## Bilah progres di tepi panel + sampul lebih besar (landscape pendek)

- **Progres**: tepi lengkung panel abu-abu (garis yang sama dengan `panelPath`) sekarang jadi bilah progres lagu.
  Jalur tipis = sisa lagu; garis tebal putih berbingkai hitam terisi dari atas sampai posisi lagu. **Bidikan** yang
  tadinya diam kini jadi penandanya dan bergerak di sepanjang lengkungan (disisakan jarak dari ujung supaya tidak
  terpotong tepi kartu).
- **Geser/ketuk tepi atau bidikan** = lompat posisi. `onSeek` dipanggil SEKALI saat jari diangkat (sama seperti
  `MvSeekBar`); selama digeser bidikan membesar dan mengikuti jari, lalu menahan titik tujuan sampai posisi pemutar
  menyusul. Sentuhan di luar tepi tetap menampilkan/menyembunyikan kontrol seperti biasa. TalkBack: `progressBarRangeInfo`
  + `setProgress`.
- **Ukuran**: piringan 0,85 -> 0,87 lebar kartu; di landscape pendek sampul memakai padding bawah 16 dp (sebelumnya 48 dp)
  sehingga kartu + piringan ~16% lebih besar. Kolom info kanan tidak diubah. Potret tidak berubah.
- Belum dilihat di perangkat **[?]**.

## Landscape pendek: sampul naik (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan. Kotak sampul menempel ke bawah (jarak atas ~3x jarak bawah) karena ruangnya mulai tepat di
bawah bilah atas dan hanya diberi padding bawah 16 dp. Kini kotak diperluas `COVER_RISE` (36 dp) ke atas lewat `Modifier.layout`, jadi kartu
berpusat. Tombol X (kiri atas) tetap tidak tertutup; cek di perangkat, setel `COVER_RISE` bila kartu terlalu dekat X atau tepi atas.

# CATATAN — Ubah ukuran manual pemutar melayang

- Gagang kecil (garis diagonal) di pojok kanan-bawah kartu melayang (Mini / Penuh / Lirik). Tarik = besar/kecil,
  ketuk dua kali = kembali ke ukuran bawaan (1.0x).
- Skala seragam (isi tidak disusun ulang): `FloatingPlayerUi.kt` mengukur kartu pada ukuran aslinya lalu
  `placeWithLayer` dengan `scaleX/scaleY`, pojok kiri-atas tetap. Ukuran jendela = ukuran asli x skala.
- Logika tarik di `FloatingPlayerService` (`resizeStart/Move/End/Reset`): koordinat layar mentah, diproyeksikan ke
  diagonal kartu sehingga pojok mengikuti jari. Batas 0.6x..2.5x dan tidak melewati tepi layar dari posisi sekarang.
- Skala disimpan PER MODE (`OverlayPositions.getScale/putScale`, SharedPreferences `musicverse_overlay`), dipulihkan
  saat jendela dibuka dan saat ganti mode. `fitScaleToScreen` mengecilkan skala bila layar berputar / terlalu besar.
- String baru: `overlay_resize` (en + in); hint `settings_floating_player_hint` diperbarui.
- Belum dikompilasi di sandbox (tanpa Gradle/jaringan): mohon build + uji di perangkat.

## Diagnostik pemulihan backup
- Layar Cadangan kini menampilkan kode galat asli di belakang pesan "bukan cadangan valid", mis. `[backup_empty]`
  atau `[Storage(...)]`, supaya penyebab gagal pulih terlihat. Hanya mengubah `BackupModel.kt` + `BackupScreen.kt`.

## Perbaikan kemulusan & responsivitas (v13)
- Sebab lag: jendela `WRAP_CONTENT` berubah ukuran tiap frame (relayout jendela oleh sistem, tertinggal dari jari) + pendengar layout yang merapikan posisi/skala berantai. Kini saat gagang ditarik jendela dikunci ke ukuran tetap sampai tepi layar, skala hanya di lapisan gambar, dan jendela dikembalikan membungkus kartu SEKALI saat jari dilepas.
- Batas atas bukan lagi "sampai tepi layar dari posisi sekarang": kartu boleh membesar sampai muat di layar; jendela digeser kiri/atas otomatis bila perlu, dan kembali ke posisi asal saat dikecilkan lagi.
- Gagang: area sentuh 30 dp (sebelumnya 20 dp), gerak mulai di sentuhan pertama (tanpa zona mati touch-slop), ketuk dua kali = reset tetap jalan; ketukan biasa tidak mengutak-atik jendela.
- Belum dikompilasi/diuji di perangkat.

## Perbaikan v34: gagang ubah ukuran terasa "terkunci"
Status: **ditulis, BELUM dikompilasi dan BELUM dijalankan di perangkat.**
- Sebab utama (dari hitungan, bukan dari uji perangkat): kartu dirancang 320-328 dp, hampir selebar layar ponsel
  (360-430 dp). Batas atas skala = kartu harus muat di layar, jadi pada 1.0x hanya bisa membesar ~1.1x-1.3x (bukan 2.5x
  seperti `MAX_SCALE`); tarikan ke luar tampak tidak berbuat apa-apa, hanya mengecil yang terasa jalan.
- Perbaikan: ukuran awal (dan hasil ketuk-dua-kali) kini `DEFAULT_SCALE = 0.8f`, `MIN_SCALE` 0.5f. Ruang tumbuh dari
  ukuran awal jadi ~1.4x-1.7x. Skala yang SUDAH tersimpan (mis. 1.0 dari reset lama) tidak diubah: ketuk dua kali
  gagang sekali untuk memakai ukuran awal baru. Kembali ke ukuran lama: `DEFAULT_SCALE = 1f`.
- Pengaman: gestur gagang (`FloatingPlayerUi.kt`) kini memanggil `onEnd` di blok `finally`, jadi bila gestur
  dibatalkan di tengah tarikan, jendela tidak tertahan terkunci ke ukuran layar (`resizing` tersangkut true).

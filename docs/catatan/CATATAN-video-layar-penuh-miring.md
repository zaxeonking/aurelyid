# Video layar penuh miring (landscape)
Belum dikompilasi/dicoba di perangkat.

- BARU `ui/player/VideoFullscreen.kt`: layar penuh landscape (ikut sensor kiri/kanan), bilah status disembunyikan,
  ketuk = tampil/sembunyi kontrol (perkecil, seek, putar/jeda). Video tegak tidak diputar.
- `AppRoot.kt` memasangnya; `FullPlayer.kt` tidak lagi melipat saat layar penuh video.
- Satu pemutar video (`VideoPlayerOwner` di AppRoot) dipakai tampilan tegak dan miring; hanya tampilannya yang dipasang ulang, buffer dan posisi tetap.

# Tamu Dengar bareng: tombol putar jadi tombol bisukan

Lanjutan dari "kontrol tamu dikunci". Meniru rekaman referensi: selama kita TAMU di room, tombol putar/jeda
(pemutar penuh, mini player, mode ambient) tidak lagi diredupkan, tapi berubah jadi ikon speaker.

- Ketuk = bisukan / bunyikan audio **di HP ini saja**. Lagu tetap berjalan, posisi tetap sinkron dengan host.
- Volume perangkat dan slider volume tidak disentuh; bisukan adalah faktor terpisah di `EngineGain`
  (`setMuted`), dikalikan bersama duck (fokus audio) dan fade (timer tidur) tanpa menimpanya.
- Keluar dari peran tamu (keluar room / jadi host) otomatis membunyikan lagi, supaya tidak tertinggal senyap.
- Ikon: `PlayerIcons.Volume2` (baru, padanan lucide) dan `PlayerIcons.VolumeX` (dicoret).
- Sebelumnya/berikutnya, bar progres, acak, ulang tetap dikunci seperti sebelumnya.
- Tidak ada di notifikasi/headset: tombol putar di sana tetap dibuang diam-diam untuk tamu.

Berkas: `EngineGain.kt` (+ tes), `PlaybackHost.kt` (`guestMuted`, `toggleGuestMute`), `PlayerControls.kt`
(`MvPlayPauseButton(guestMute = …)`), `MiniPlayer.kt`, `AmbientMode.kt`, `PlayerIcons.kt`, strings (en/in).

Belum dikompilasi di lingkungan ini (tanpa Gradle/jaringan); belum dicoba di perangkat.

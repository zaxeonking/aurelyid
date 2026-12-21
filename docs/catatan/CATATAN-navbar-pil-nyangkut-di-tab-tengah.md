# Navbar: pil berhenti di ikon perantara lalu lanjut (BELUM di-build, BELUM dites di perangkat)

Gejala (rekaman layar 20 Des 2026, Beranda <-> Unduhan): pil sorot tidak meluncur lurus; ia berhenti di Explore/Pustaka dulu baru lanjut.

Diagnosis dari rekaman (frame demi frame, `ffprobe` pts):
- Laju rekaman rata-rata ~20 fps, tetapi ada celah 183 ms (frame #25 -> #26), 100 ms, 117 ms, 99 ms tepat saat pindah tab.
- Celah itu = main thread menyusun halaman tujuan (`AnimatedContent` di `PageTransition.kt` menyusun halaman lama + baru sekaligus) pada
  frame yang sama dengan pegas pil. `smoothFrames` membatasi waktu animasi 25 ms/bingkai, jadi sesudah celah pil hanya maju 25 ms:
  tampak diam di ikon perantara, lalu lanjut. Itu perilaku yang disengaja `smoothFrames`; ia tidak menghilangkan celahnya.

Perubahan (`shell/MvBottomNav.kt`):
- `commitTab`: pil digerakkan dulu (`moveTo`), `NavPillState.awaitNear` menunggu sampai kedua sisi pil < 0,35 tab dari tujuan atau 200 ms
  waktu animasi, BARU `onSelect` (ganti halaman) dipanggil. Celah penyusunan halaman jadi terjadi saat pil nyaris berhenti.
- Dipakai oleh ketuk ikon, lepas seretan, dan aksi aksesibilitas. Tab yang sama / Kurangi gerakan = langsung seperti sebelumnya.
- `awaitNear` hanya mengamati (tidak `animateTo`): animateTo dari penunggu bisa dibatalkan animateTo lain (gestur/LaunchedEffect) dan ikut
  membatalkan penunggunya, sehingga halaman tidak pernah diganti.

Harga: halaman berganti paling lama ~200 ms setelah ketukan (biasanya lebih singkat). Bila terasa lambat, kecilkan `GLIDE_COMMIT_MAX_MS`
atau naikkan `GLIDE_NEAR`.

Akar masalah sebenarnya tetap: menyusun Beranda/Unduhan terlalu berat untuk satu bingkai. Ukur di perangkat (Perfetto / `dumpsys gfxinfo`,
atau JankStats di `macrobenchmark`) dan ringankan halaman (daftar malas, tunda bagian bawah, Baseline Profile).

Uji di HP: ketuk Beranda <-> Unduhan (lompat 3 tab), ketuk tab sebelah, seret pil lalu lepas, ketuk cepat berganti-ganti, TalkBack klik tab.

# Perbaikan: sampul/disc nyangkut miring di atas kartu mini, disc tak bisa jadi mini player (BELUM di-build, BELUM dites di perangkat)

Gejala (tangkapan layar 16 Des 2026): kartu mini sudah terbuka penuh, tetapi sampul "disc terbang" masih tergambar miring di
atas slot sampul; kadang tertahan di disc dan ketukan tidak lagi membuka kartu.

Penyebab yang ditemukan dari kode (`ui/player/MiniDock.kt`; tidak direproduksi di perangkat, jadi ini diagnosis dari bacaan kode):
1. `LaunchedEffect(presentation)` yang menjalankan penerbangan dan menyetel `displayed` bisa dibatalkan SEBELUM sempat jalan
   (presentasi berganti lagi). `finally`-nya tidak ikut jalan, jadi `motion.flying`/`handoff` tetap true (sampul nyangkut) dan
   `displayed` tetap Bubble (UI tertahan di disc).
2. `expandFromDisc()` dipanggil saat sudah kartu atau saat terbang: `prepareFlight()` mengulang `flyMs = 0` dan pengaman 800 ms
   tidak membersihkan karena presentasi memang sudah bukan Bubble.
3. `commitRoll` dan `closeMusic` tidak punya `finally`: bila dibatalkan, `busy` tetap true (kartu tak bisa disentuh).

Perubahan
- `expandFromDisc`: bila `reduce`, sedang terbang, atau `displayed` bukan Bubble -> hanya `onExpand()`, tanpa menyiapkan terbang lagi.
- `MiniMotion.flightId` (naik tiap `prepareFlight`) + penjaga `LaunchedEffect(flightId)`: bila 1,2 dtk setelah durasi terbang
  `flying` masih true, dibersihkan.
- Penjaga `LaunchedEffect(presentation, displayed)`: `displayed` yang tertinggal dari `presentation` > 1,5 dtk (dan tidak
  `busy`) dipaksa menyusul, dengan membersihkan `flying`/`handoff`/gerak.
- `commitRoll` dan `closeMusic`: `try/finally` mengembalikan `busy` (dan `handoff`).

Uji di HP: ketuk disc berulang cepat, ketuk disc lalu langsung tutup papan ketik / gulir ke atas, geser kartu ke pojok lalu
buka lagi berulang, putar layar. Kalau masih nyangkut, kirim rekaman layar: kandidat berikutnya `MvMiniRollDisc` dan `miniFlySlot`.

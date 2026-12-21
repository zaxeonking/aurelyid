# Dropdown sumber lirik (pill di atas layar lirik)

- Pill "Automatic ▼" TIDAK selalu ada: baru muncul setelah menu titik tiga > Lyrics source dipilih (langsung terbuka). Di bawah pil ada tombol Close saat dropdown belum dibuka; Close menyembunyikan pil sepenuhnya. Setelah memilih sumber, daftar menutup kembali jadi pil saja (pil + Close tetap, lirik digeser turun sedikit supaya tidak tertutup). Ketuk pil = dropdown daftar sumber dengan titik status: hijau = ada, merah = tidak ada/gagal, abu berdenyut = sedang dicek. Badge kecil di kanan (Word synced / Line synced / Plain / ...), centang di sumber yang dipakai.
- Menu titik tiga > Lyrics source tidak lagi membuka bottom sheet: layar lirik dibuka bila masih sampul, lalu dropdown otomatis terbuka.
- Tinggi kotak (pill + daftar) maksimal setengah tinggi layar (`SOURCE_BOX_MAX_SCREEN_FRACTION`); sisanya digulir di dalam kotak, tanpa progress bar (hanya pudar tepi atas/bawah sebagai petunjuk).
- Animasi: kotak tumbuh dari pill dengan pegas, sudut membulat berubah halus, chevron berputar dengan pegas, baris masuk berurutan (geser + pudar), tekan = skala memantul, lirik di belakang diredupkan (scrim), ketuk luar / Back menutup. Ikut "kurangi gerakan".
- Ukuran/warna/jarak ada di bagian "Ukuran / warna" paling atas `LyricsSourceDropdown.kt`.

File: `ui/player/LyricsSourceDropdown.kt` (baru), `LyricsPanel.kt`, `FullPlayer.kt`.
Belum dikompilasi/diuji di perangkat (tidak ada Gradle di sini).

# Stage 10 — Aksen mengikuti karakter warna cover

## Masalah
Cover monokrom/abu-abu sebelumnya ikut dipaksa memiliki saturasi minimal 0.55 oleh `CoverAccent.vivid()`. Karena hue warna abu-abu tidak bermakna (jatuh ke hue default), hasilnya dapat berubah menjadi merah muda/kemerahan. Ini membuat warna kartu Mini Player tidak cocok dengan cover.

## Perubahan
- `CoverAccent.vivid()` sekarang mempertahankan warna netral untuk cover dengan saturasi sangat rendah.
- Warna cover yang memang berwarna tetap dibuat cukup hidup agar terbaca di atas latar gelap.
- Cover low-saturation tidak lagi dipaksa menjadi pink.
- Menambahkan unit test untuk memastikan cover abu-abu tetap abu-abu dan cover berwarna tetap vivid.

## Dampak
Karena Mini Player dan Full Player memakai `CoverAccentSync`, perubahan berlaku pada aksen berbasis cover di kedua area tersebut. Cover warna akan tetap mengambil warna dominannya; cover monokrom akan menghasilkan aksen netral.

## Validasi
ZIP diperiksa integritasnya. Build Gradle dan pengujian otomatis belum dijalankan di lingkungan ini.

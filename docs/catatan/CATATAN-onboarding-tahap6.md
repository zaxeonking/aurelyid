# Onboarding tahap 6: motion dan responsif (BELUM di-build, BELUM dites di perangkat)

## Diubah (semua di welcome/)
- Transisi halaman: masuk geser 24 dp + pudar 320 ms (`standard`), keluar 190 ms easing (0.4, 0, 1, 1). Maju dari kanan, mundur dari kiri.
  Kurangi gerakan: hanya pudar 120 ms.
- `Reveal`: 320 ms `standard`, geser 16 dp. Kurangi gerakan: pudar 120 ms tanpa geser (sebelumnya langsung tampil).
  Jeda antar-kelompok 40 ms di Ready; Hello 200/240/280 ms (sebelumnya 450 sampai 900 ms).
- Lebar isi maksimum 480 dp di tablet (isi dan tombol bawah), terpusat.
- Pager layar 2: tinggi 280 dp dikalikan skala huruf (maks 1,6x) agar teks tidak terpotong.

## Tidak dikerjakan (butuh perangkat)
- Build release, uji HP kelas bawah, uji huruf sangat besar, uji kurangi gerakan: belum.
- `baseline-prof.txt` belum memuat `TourPage` dan `ReadyPage`; profil harus dibuat ulang dari hasil ukur.
- Waktu aktual 40 ms stagger belum diukur; yang diubah hanya angkanya.

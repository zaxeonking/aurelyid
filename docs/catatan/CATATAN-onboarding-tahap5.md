# Onboarding tahap 5: Quick Tour, Preparing, Ready (BELUM di-build, BELUM dites)

## Alur sekarang (pengguna baru)
Boot -> Welcome (Hello ... Profile, **Tour**) -> **Menyiapkan (fase Warm)** -> Welcome lagi di **Ready** -> Beranda.

## Yang berubah
- `welcome/TourPage.kt` (baru): layar 10. Tiga sorotan (Cari, Pustaka, pemutar mini) di atas cuplikan TIRUAN dengan data contoh.
  Cuplikan disusun dari token tema + `ShellIcons` + `CoverImage(url = null)`, BUKAN komposabel asli (bilah nav dan
  pemutar mini asli butuh state aplikasi yang hidup). Ketuk cuplikan atau tombol Lanjut = maju, tidak memutar apa pun.
- `welcome/ReadyPage.kt` (baru): layar 12. Foto profil di tengah piringan (`drawVinyl`, sekarang `internal` dan label
  memakai `accentDeep`), "Siap, [nama]", centang tergambar sekali 320 ms. Ringkasan hanya dari data nyata:
  isi cadangan bila pemulihan onboarding selesai di proses ini, kalau tidak kalimat umum Guest/akun.
  "Playlist menyusul" tampil hanya bila `startup.launch` (impor data lama) belum selesai.
- `welcome/WelcomeScreen.kt`:
  - `WelcomePage` + `Tour`, `Ready`.
  - Preparing TIDAK dibuat halaman baru: memakai ulang `BootLoaderScreen` (spinner AnimatedVectorDrawable di RenderThread)
    lewat fase Warm. Alasan: komposisi pertama isi aplikasi berat dan spinner Compose akan patah.
  - Selesai Tour: simpan langkah "Ready" di `musicverse:onboarding:v2`, lalu `onPrepare()` -> Warm -> kembali ke Welcome di Ready.
  - Penanda selesai (`musicverse:welcome:v1`) + `onboardingSettled()` sekarang ditulis saat tombol di Ready ditekan.
  - Layar onboarding memudar keluar (320 ms, 120 ms bila kurangi gerakan); ketukan tidak tembus ke isi aplikasi di baliknya.
- String `ob_done`, `ob_tour_*`, `ob_ready_*` di `values` dan `values-in`.

## Belum dites / risiko
- Belum ada build. Kode ditulis tanpa kompiler; kemungkinan ada kesalahan impor atau tipe kecil.
- Proses dimatikan di layar Ready lalu dibuka lagi: seharusnya lanjut di Ready lewat spinner sekali lagi sebelum Beranda.
- Mundur dari Ready ke Tour lalu maju lagi: tidak mengulang spinner (sudah dipanaskan).
- TalkBack: isi aplikasi yang sudah dikomposisi di balik Ready mungkin masih bisa difokuskan. Belum ditangani.
- Label piringan di Hello memakai warna ungu tetap (`Violet`) pada ujung gradasi; di Ready sudah diganti `accentDeep`.

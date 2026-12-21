# Splash kombo 123 / 125 (referensi video "App Launch")

BELUM dikompilasi / dicoba di HP (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`, uji di build preview/release.

Gaya di video: 1 Scale + fade, 2 Logo draw, 3 Circular reveal, 4 Liquid fill, 5 Shared element, 6 Curtain.

- Pembuka (sama untuk keduanya) = gaya 1 + 2: garis kotak logo digambar -> garis 4 batang digambar satu per satu -> isi mengalir
  (kotak jadi warna aksen, batang jadi warna latar, seperti ikon aplikasi) -> logo membesar dengan overshoot -> nama "MusicVerse" naik + memudar huruf per huruf.
- Penutup 123 = gaya 3: lingkaran aksen membanjir dari logo (logo + nama berbalik warna), isi memudar, lalu lingkaran terbuka dari pojok kiri atas
  memperlihatkan aplikasi (BlendMode.Clear di lapisan Offscreen).
- Penutup 125 = gaya 5: nama memudar, logo mengecil + terbang ke pojok kiri atas, splash memudar, logo memudar di sana.

Pilih: `SplashSpec.STYLE` di `splash/MvSplash.kt` (`Combo123` bawaan, `Combo125`, atau `Legacy` = splash lama utuh, tidak dihapus).

Berkas: `splash/MvSplashCombo.kt` (baru), `splash/MvSplash.kt` (gate: cabang kombo, `contentUp`, `exitClock`).
Alur gate kombo: intro -> tunggu `MIN_VISIBLE_MS` -> isi aplikasi disusun di balik splash saat layar diam + 2 frame -> penutup -> `done`.
Kurangi gerakan: logo langsung jadi, tanpa penutup.

Catatan: logo di splash sekarang kotak aksen berisi 4 batang (di video: kotak + huruf C); logo lama hanya batang tanpa kotak. Aplikasi belum punya
elemen logo di header Beranda, jadi "terbang" (125) mendarat di pojok kiri atas lalu memudar. Angka waktu di `ComboSpec` tebakan dari video.

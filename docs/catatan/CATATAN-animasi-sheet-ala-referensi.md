# Animasi bottom sheet ala referensi (nomor 2, 3, 5, 6)

Semua sheet lewat `MvOverlayHost`, jadi perubahan di sini berlaku untuk SEMUA sheet (menu lagu, playlist, pemutar, dll).

- **2 Swipe to dismiss**: tarik dari mana saja; scrim memudar mengikuti jari; lepas > 30% tinggi atau lemparan = tutup dengan pegas yang membawa kecepatan jari, selain itu pegas kembali. Halaman di belakang ikut "melebar" lagi mengikuti jari.
- **3 Card stack**: halaman di belakang mengecil 8% dari tepi atas, turun 10 dp, sudut membulat 28 dp. Kini progresif mengikuti posisi sheet + jari (`MvChromeCounters.sheetProgress` -> `mvRecede()`), bukan nyala/mati.
- **5 Nested scroll**: daftar di dalam sheet digulir dulu; saat mentok di atas, tarikan menggeser sheet, menarik ke atas lagi menggulir daftar. Baru: lemparan kencang (> 2500 px/dtk) yang menyisakan kecepatan setelah daftar mentok langsung menutup sheet (`onPostFling`).
- **6 Stacked sheets**: sheet kedua+ tidak lagi menumpuk datar. Sheet di bawah menyusut 5% per tingkat dan naik hingga tepi atasnya mengintip 12 dp di atas sheet yang menimpanya; scrim sheet kedua+ tipis (24%). Saat sheet atas ditutup/ditarik, sheet di bawah kembali membesar mengikuti.
- Kurangi-gerakan mematikan efek card stack dan tumpukan.

Konstanta: `STACK_SCALE_STEP`, `STACK_PEEK`, `FLING_HANDOFF` (MvOverlayHost.kt); skala/geser/radius halaman di `mvRecede()` (MvMochyExtras.kt).
Tidak termasuk: `QueueSheet` di MvAppShell (implementasi sendiri, hanya dapat card stack lama) dan Dialog (Together, crop foto).
Belum dikompilasi/diuji di perangkat.

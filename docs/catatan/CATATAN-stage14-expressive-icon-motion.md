# Stage 14 — Expressive Icon Motion

## Perubahan
- Memperluas `MvIconFx` dengan gerak ikon khusus: `Heartbeat`, `SearchScan`, `Mechanical`, `Sequential`, `Dock`, `LyricsWave`, `Stack`, dan `CheckDraw`.
- `mvAutoFx()` kini memilih animasi berbeda berdasarkan nama ikon; ikon lama tetap mendapat gerak yang sesuai.
- Animasi berjalan saat interaksi/tick, bukan loop idle. Semua gerak tetap mengikuti `MvTheme.motion.ms(...)`, sehingga Kurangi Gerakan menonaktifkannya.
- Transformasi tetap memakai `graphicsLayer` (tanpa relayout).

## Prinsip kelancaran yang diadaptasi dari Mochy
- Kurva cubic-bezier untuk akselerasi dan pendaratan yang lembut, bukan perubahan linear seragam.
- Overshoot kecil dan terkontrol; tidak semua ikon memakai bounce yang sama.
- Durasi disesuaikan dengan karakter gerak; efek tidak terus berjalan saat ikon diam.
- Perubahan state/interaksi dipicu melalui tick yang sudah dipakai komponen tombol.

## Pemetaan otomatis baru
| Ikon | Animasi |
|---|---|
| Heart / Favorite / Like | Heartbeat |
| Search / Zoom | SearchScan |
| Settings / Sliders / Equalizer / Gear | Mechanical |
| MoreVertical / MoreHorizontal / Ellipsis | Sequential |
| Download / Save / ArrowDown | Dock |
| Mic / Lyrics / Wave | LyricsWave |
| Playlist / ListMusic / Queue / Layers | Stack |
| Check / Done / Success | CheckDraw |

## Validasi
Sumber Stage 13 dan Mochy telah dibandingkan langsung. Kompilasi Gradle belum dapat dijalankan di lingkungan ini karena arsip proyek tidak menyertakan `gradlew` dan perintah `gradle` tidak tersedia. Perlu jalankan `:androidApp:compileDebugKotlin` atau `:androidApp:assembleDebug` di lingkungan Android/Gradle, lalu uji interaksi pada perangkat.

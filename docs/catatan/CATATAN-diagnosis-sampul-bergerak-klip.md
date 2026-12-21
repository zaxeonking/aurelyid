# Diagnosis sampul bergerak + klip video (2026-11-23)
DITULIS, TIDAK dikompilasi/dicoba di perangkat (sandbox tanpa jaringan/Gradle).

Penyambungan sudah lengkap: `AppRoot.rememberAnimatedCoverUrl` -> `FullPlayer(canvasUrl)`; `rememberVideoMode` + `MusicVideoFinder`
-> pil Audio | Video. Jadi "tidak muncul" = sumber datanya (Spotify Canvas / Apple Music / YouTube) menjawab kosong atau gagal di
perangkat, dan sebelumnya diam tanpa jejak. Kini setiap langkah menulis satu baris ke Logcat (tag `MusicVerse`):
- `sampul bergerak [...]: ADA (spotify|apple|apple-video) / tidak ada` dan `... sumber#N GAGAL: ...`
- `canvas <id>: ...` (ID lagu tak ketemu / Spotify menjawab tanpa canvas / jalur langsung tak tersedia / pihak ketiga gagal)
- `klip [artis - judul]: N hasil, dipilih <id> / tak ada yang lolos` atau `pencarian YouTube GAGAL`
Berkas: `AnimatedCover.kt`, `SpotifyCanvasSource.kt`, `MusicVideoFinder.kt`, `MusicVerseApp.kt` (parameter `trace`).
Penyebab tersering di perangkat: Canvas langsung hanya jalan bila masuk Spotify lewat sesi web; pihak ketiga
(`spotify-canva.vercel.app`) tidak dijamin hidup; klip YouTube sengaja ketat; "Kurangi gerakan"/animasi sistem mati mematikan fitur.

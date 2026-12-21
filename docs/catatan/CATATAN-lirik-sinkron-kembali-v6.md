# Catatan: waktu lirik dikembalikan ke versi lama v6 (18 Des 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :androidApp:assembleDebug`.

Keluhan: lirik ada yang telat, ada yang cepat, kadang tersangkut ~0,5 dtk.

Dikembalikan persis ke `MusicVerse-gabungan-v6`:
- `shared/.../domain/lyrics/LyricSync.kt`: tanpa penguncian mode waktu (`lockedTiming`/`settleTiming`); dihitung seperti v6.
- `shared/.../domain/lyrics/LyricTiming.kt`: `LEAD_S` 0,3 -> 0,45.
- `shared/.../commonTest/.../LyricTimingTest.kt`: patokan uji ikut 0,45.
- `ui/player/MiniLyricLine.kt`: `SweepClock` memakai `+ LEAD_S` lagi.
- `ui/player/LyricsPanel.kt`: `nowLyric` memakai `+ LEAD_S` lagi (hanya 2 baris; fitur baru panel tidak disentuh).

Tidak dikembalikan (bukan soal waktu, tetap versi sekarang): romanisasi, perbaikan teks lirik (LyricRepair), pilihan bahasa asli,
aturan suara utama duet (`lyricSides`), dropdown sumber, terjemahan.
Bila masih telat/cepat: kemungkinan penyebab lain = pemilihan sumber/versi (`LyricBestPick`, `LyricLanguagePick`, `LyricPriority`);
kirim lagu contoh + sumber yang dipakai, atau minta saya kembalikan ketiganya juga ke v6.

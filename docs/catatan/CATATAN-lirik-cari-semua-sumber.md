# Lirik: cari di semua sumber dulu, pilih yang persis, utamakan per kata

Status: Kotlin BELUM dikompilasi / dites di sini (tidak ada Gradle/kotlinc). Jalankan CI (`:shared:allTests`,
`:androidApp:assembleDebug`) sebelum dipakai.

## Cara kerja (mode baru, bawaan)
1. Semua sumber aktif dicari BERSAMAAN: provider per kata (LyricsPlus, BetterLyrics, SimpMusic, Kugou) masing-masing
   sendiri, lalu YouTube Music, LRCLIB, NetEase, lyrics.ovh.
2. Tiap hasil dinilai: **Persis** = judul (setelah dibersihkan) sama, artis saling memuat, kedua durasi diketahui dan
   selisih <= 3 dtk (`EXACT_DURATION_DIFF_S`). Selain itu **Mirip**. Hasil provider kata yang lolos `plausibleFor`
   dihitung Persis (jawabannya tidak memuat judul untuk dinilai ulang).
3. Pilihan (`LyricPicker`), per tingkat (kecil menang):
   0 = per kata asli DAN waktunya sama (bila "Utamakan per kata" menyala); 1 = berwaktu dan waktunya sama (per baris
   dari sumber mana pun yang durasinya terbukti cocok); 2 = berwaktu tapi waktunya beda/belum pasti; 3 = polos.
   Dalam satu tingkat: waktu terbukti sama dulu, lalu urutan prioritas pengguna, lalu selisih durasi terkecil.
   "Waktu sama" lirik per kata (tanpa durasi) dibuktikan dengan membandingkan mulai baris dengan SEMUA sumber per
   baris yang durasinya persis (`medianStartOffset` <= 1,2 dtk, baris bersinonim teks dicocokkan ke teks yang sama);
   menyimpang = turun ke tingkat 2. Tanpa pembanding: `wordTimeCheck` (akhir lirik tidak melewati durasi +3 dtk dan
   tidak berakhir sebelum 50% lagu); lolos = tetap dipakai. Subtitle video lagu sendiri dianggap pasti sama.
4. Henti dini: bila hasil terbaik yang sudah masuk tidak mungkin dikalahkan sumber yang masih ditunggu
   (`LyricPicker.canStop`), sisanya dibatalkan. Hasil per kata yang waktunya belum terbukti menunggu dulu sumber per
   baris (YT Music / LRCLIB / NetEase / ovh) yang bisa jadi pembanding. Batas total 9 dtk (`BEST_MATCH_BUDGET_MS`).
5. Pilihan sumber per lagu (tombol Sumber di panel lirik / pin) tetap mengalahkan semuanya.

## Pengaturan > Pemutaran > Lirik
- "Cari di semua sumber dulu" (mati = cara lama: sumber utama dulu, lainnya cadangan, chip prioritas lama muncul).
- "Utamakan per kata".
- "Prioritas sumber": SEMUA sumber dalam satu daftar, bisa dinyalakan/dimatikan dan digeser naik/turun.
- "Lirik per kata" (saklar utama provider kata) tetap ada; mati = provider kata tidak ikut dicari.

## Penyimpanan
Kunci `musicverse:lyricProviders` yang sama; kunci baru di dalam JSON: `bestMatch`, `wordFirst`, `sourceOrder`,
`legacyDisabled`. Data lama tanpa kunci itu: mode baru menyala, urutan awal diturunkan dari `order` lama.
`signature()` mode lama tidak berubah; mode baru menambah `+best:<w|o>:<urutan sumber aktif>` (cache lama dianggap basi).

## File
Baru: `domain/lyrics/LyricSourceOrder.kt`, `domain/lyrics/LyricBestPick.kt`, tes `LyricBestPickTest.kt`.
Diubah (pembaruan "waktu sama"): `LyricBestPick.kt` (TimeMatch, wordTimeCheck, medianStartOffset, LyricPicker), `LyricsFetcher.kt` (wordOffer), tes `LyricBestPickTest.kt`.
Diubah: `LyricPriority.kt`, `LyricsFetcher.kt` (`fetchBest`), `LyricPrefsEdit.kt`, `StoredLyricSettings.kt`,
`KvLyricSettings.kt`, `LyricProviderModel.kt`, `LyricProviderSection.kt`, `strings.xml` (en + in),
tes `KvLyricSettingsTest.kt` (bawaan kini bestMatch = true).

## Sumber dari Mochy
Lima provider bawaan Mochy (LrcLib, Kugou, BetterLyrics, SimpMusic, YouLyPlus) SUDAH ada di MusicVerse. Sumber lain
(Unison, QQMusic, Apple Music, caption YouTube, dll.) hidup di paket `.mochypck` yang TIDAK ada di zip
(`modules/essentials.json` -> `"packs": []`), jadi alamat/format datanya tidak bisa diport dari sini.
Yang ada kodenya dan belum ada di MusicVerse: pembaca lirik tertanam di tag file (`EmbeddedLyrics.kt`: ID3 / FLAC /
Ogg / M4A) dan penyelaras caption YouTube (`CaptionAligner.kt`). Belum dikerjakan.

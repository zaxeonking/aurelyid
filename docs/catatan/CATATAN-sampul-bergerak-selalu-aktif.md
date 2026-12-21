# Sampul bergerak selalu aktif (23 Nov 2026)
Belum dikompilasi. Saklar "Sampul bergerak" dihapus dari Pengaturan > Pemutaran; fitur kini SELALU menyala (tetap mati bila
"kurangi gerakan" aktif: `MvTheme.motion.reduce`). Dihapus: `AnimatedCoverPref`, `MusicVerseApp.animatedCoverPref`,
`LocalAnimatedCoversEnabled`, baris pengaturan, dua string. Kunci lama `mv.animatedCovers` di kv dibiarkan (tidak dipakai).
Catatan: fitur memakai data seluler dan sumber tidak resmi (Spotify Canvas / Apple Music / klip YouTube) yang bisa berhenti berfungsi.

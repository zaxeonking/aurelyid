package com.musicverse.shared.update

/**
 * Jadwal cek pembaruan otomatis (angka dari `hooks/useAppUpdate.ts` legacy). Murni: tidak tahu Android.
 * Cek berkala hanya selama aplikasi terlihat (foreground).
 */
object UpdatePolling {
    /** Cek pertama sesudah aplikasi dibuka. */
    const val FIRST_CHECK_MS: Long = 4_000

    /** Selang cek berkala selama aplikasi terbuka. */
    const val POLL_MS: Long = 5 * 60_000

    /** Jarak minimum antar cek otomatis. */
    const val MIN_GAP_MS: Long = 4 * 60_000

    /** Kembali dari aplikasi lain: cek lagi bila sudah lebih dari ini sejak cek terakhir. */
    const val RESUME_GAP_MS: Long = 60_000

    /** Cek boleh jalan bila tidak sibuk dan sudah lewat [gapMs] sejak [lastCheckMs] (0 = belum pernah). */
    fun shouldCheck(
        nowMs: Long,
        lastCheckMs: Long,
        gapMs: Long,
        busy: Boolean,
    ): Boolean = !busy && (lastCheckMs == 0L || nowMs - lastCheckMs >= gapMs)
}

private val LEADING_MARKS = Regex("^[\\s#>*\\-+\u2022]+")
private val INLINE_MARKS = Regex("[*_`]")
private val MD_LINK = Regex("\\[([^\\]]+)]\\([^)]*\\)")

/**
 * Baris pertama catatan rilis (tanpa tanda markdown) sebagai ringkasan "yang baru" (`whatsNew` di `UpdateBanner.tsx`
 * legacy); null bila tidak ada baris yang cukup panjang (minimal 4 huruf).
 */
fun releaseHighlight(notes: String): String? {
    for (raw in notes.split('\n')) {
        val line =
            raw
                .replace(LEADING_MARKS, "")
                .replace(INLINE_MARKS, "")
                .replace(MD_LINK, "$1")
                .trim()
        if (line.length >= 4) return line
    }
    return null
}

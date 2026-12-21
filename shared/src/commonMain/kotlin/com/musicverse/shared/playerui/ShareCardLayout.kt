package com.musicverse.shared.playerui

/*
 * Kartu "Sedang diputar" (PAR-FULL-?, `shareCard.ts`): PNG 9:16. Penggambaran = Android Canvas; di sini hanya ukuran,
 * pemecahan teks (pengukur disuntikkan, jadi bisa dites) dan susunan vertikal.
 */
const val CARD_W: Int = 1080
const val CARD_H: Int = 1920

/** Panel kaca di tengah: sampul + teks. Latar kartu = sampul diperbesar lalu diburamkan (digambar di `ShareCard.kt`). */
const val CARD_PANEL_X: Int = 90
const val CARD_PANEL_Y: Int = 320
const val CARD_PANEL_W: Int = 900
const val CARD_PANEL_RADIUS: Int = 84
const val CARD_PANEL_PAD: Int = 60
const val CARD_COVER: Int = 780
const val CARD_COVER_X: Int = CARD_PANEL_X + CARD_PANEL_PAD
const val CARD_COVER_Y: Int = CARD_PANEL_Y + CARD_PANEL_PAD
const val CARD_COVER_RADIUS: Int = 56
const val CARD_TITLE_Y: Int = CARD_COVER_Y + CARD_COVER + 130
const val CARD_TITLE_LINE_H: Int = 96
const val CARD_PANEL_BOTTOM_PAD: Int = 90
const val CARD_BG_ZOOM: Float = 1.15f
const val CARD_BG_BLUR_RADIUS: Int = 7
const val CARD_TITLE_MAX_LINES: Int = 2
const val CARD_COVER_TIMEOUT_MS: Int = 8_000
const val CARD_FILE_PREFIX: String = "now-playing"

/** Pengukur lebar teks (px) untuk gaya yang sedang dipakai. */
fun interface TextMeasure {
    fun width(text: String): Float
}

/**
 * Memecah [text] menjadi paling banyak [maxLines] baris selebar [maxWidth]; sisa dipotong dengan "…". Sama dengan `wrap`
 * legacy: kata terlalu panjang tetap di barisnya sendiri lalu dipotong.
 */
fun wrapCardText(
    measure: TextMeasure,
    text: String,
    maxWidth: Float,
    maxLines: Int,
): List<String> {
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val lines = ArrayList<String>()
    var current = ""
    var i = 0
    while (i < words.size) {
        val test = if (current.isNotEmpty()) "$current ${words[i]}" else words[i]
        if (measure.width(test) <= maxWidth || current.isEmpty()) {
            current = test
            i++
            continue
        }
        lines.add(current)
        current = words[i]
        if (lines.size == maxLines - 1) {
            current = words.drop(i).joinToString(" ")
            break
        }
        i++
    }
    if (current.isNotEmpty()) lines.add(current)
    val last = lines.size - 1
    if (last >= 0) {
        var s = lines[last]
        while (measure.width(s) > maxWidth && s.length > 1) {
            s = s.dropLast(2).trimEnd() + "…"
            if (measure.width(s) <= maxWidth) break
        }
        lines[last] = s
    }
    return lines.take(maxLines)
}

/** Posisi vertikal blok teks: baris judul, baris artis (huruf kapital), dan tepi bawah panel kaca (ikut jumlah baris). */
data class CardTextLayout(
    val titleLines: List<String>,
    val titleBaselines: List<Int>,
    val artistBaseline: Int,
    val artist: String,
    val panelBottom: Int,
)

fun layoutCardText(
    titleMeasure: TextMeasure,
    artistMeasure: TextMeasure,
    title: String,
    artists: String,
): CardTextLayout {
    val lines = wrapCardText(titleMeasure, title, CARD_COVER.toFloat(), CARD_TITLE_MAX_LINES)
    val baselines = lines.indices.map { CARD_TITLE_Y + it * CARD_TITLE_LINE_H }
    val y = CARD_TITLE_Y + lines.size * CARD_TITLE_LINE_H
    val artist = wrapCardText(artistMeasure, artists.uppercase(), CARD_COVER.toFloat(), 1).firstOrNull().orEmpty()
    val artistBase = y + 4
    return CardTextLayout(lines, baselines, artistBase, artist, artistBase + CARD_PANEL_BOTTOM_PAD)
}

/** Nama berkas unik tiap kali: nama tetap membuat aplikasi tujuan menampilkan gambar lama dari cache URI. */
fun cardFileName(nowMs: Long): String = "$CARD_FILE_PREFIX-$nowMs.png"

/** Hanya sampul http(s) yang dimuat (`isSafeHttpUrl`). */
fun isSafeCoverUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val u = url.trim().lowercase()
    return u.startsWith("https://") || u.startsWith("http://")
}

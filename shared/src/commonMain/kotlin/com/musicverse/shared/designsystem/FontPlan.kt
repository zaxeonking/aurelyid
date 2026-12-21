package com.musicverse.shared.designsystem

/**
 * Rencana font diunduh runtime (Fase 19, keputusan K2). Murni Kotlin, tanpa Compose, jadi bisa dites di JVM.
 *
 * Padanan legacy `index.html` (03 §13.7): Bricolage Grotesque bobot 600/700/800 (display) dan DM Sans bobot
 * 400/500/600 (isi). Legacy TIDAK memuat DM Sans 800, jadi judul non-`font-display` jatuh ke bobot terdekat
 * (600). Itu dipertahankan sebagai bawaan; [bodyWeights] dengan `includeHeavyBody = true` memuat 800 sungguhan
 * (butir K2 yang masih menunggu keputusan pemilik, satu saklar).
 *
 * Beda yang diketahui: legacy meminta sumbu optical-size `opsz 12..96` untuk Bricolage; di sini hanya sumbu bobot
 * (instans opsz bawaan font). **[?]** dampak visualnya belum dilihat.
 */
object MvFontPlan {
    const val DISPLAY_FAMILY = "Bricolage Grotesque"
    const val BODY_FAMILY = "DM Sans"

    /** Penyedia CSS Google Fonts. Berkas font sendiri hanya dipercaya dari [TRUSTED_FONT_HOST]. */
    const val CSS_ENDPOINT = "https://fonts.googleapis.com/css2"
    const val TRUSTED_FONT_HOST = "fonts.gstatic.com"

    /**
     * UA yang bukan peramban: Google Fonts menjawab dengan `.ttf` (peramban modern dijawab `.woff2` terpecah
     * per `unicode-range`, yang tidak bisa dimuat Compose). **[I]** perilaku ini tidak dicoba dari sandbox.
     */
    const val FETCH_USER_AGENT = "MusicVerse-FontLoader/1"

    /** Naikkan bila rencana berubah, supaya cache lama tidak dipakai. */
    const val CACHE_VERSION = 1

    val displayWeights: List<Int> = listOf(600, 700, 800)

    fun bodyWeights(includeHeavyBody: Boolean): List<Int> =
        if (includeHeavyBody) listOf(400, 500, 600, 800) else listOf(400, 500, 600)

    fun cssUrl(includeHeavyBody: Boolean): String =
        CSS_ENDPOINT +
            "?family=" + displayWeights.joinToString(";", prefix = "Bricolage+Grotesque:wght@") +
            "&family=" + bodyWeights(includeHeavyBody).joinToString(";", prefix = "DM+Sans:wght@") +
            "&display=swap"

    /** Nama berkas cache, mis. `dm-sans-600.ttf`. */
    fun cacheFileName(
        family: String,
        weight: Int,
    ): String = family.lowercase().replace(' ', '-') + "-" + weight + ".ttf"
}

/** Satu blok `@font-face` yang sudah dibaca. [variable] = `font-weight` berupa rentang (mis. `100 900`). */
data class FontFaceSource(
    val family: String,
    val weight: Int,
    val variable: Boolean,
    val url: String,
)

object FontCss {
    private val block = Regex("""@font-face\s*\{([^}]*)\}""")
    private val familyRe = Regex("""font-family\s*:\s*['"]?([^;'"]+)['"]?\s*;""")
    private val weightRe = Regex("""font-weight\s*:\s*(\d{1,4})(?:\s+(\d{1,4}))?\s*;""")
    private val styleRe = Regex("""font-style\s*:\s*([a-z]+)\s*;""")
    private val urlRe = Regex("""url\(\s*['"]?([^)'"\s]+)['"]?\s*\)""")

    /**
     * Membaca blok `@font-face` bergaya normal. Blok tanpa keluarga/bobot/url, bergaya miring, atau dengan URL
     * yang tidak dipercaya ([isTrustedFontUrl]) dibuang. Pasangan (keluarga, bobot) ganda: yang pertama menang.
     */
    fun parse(css: String): List<FontFaceSource> {
        val seen = HashSet<String>()
        val out = ArrayList<FontFaceSource>()
        for (match in block.findAll(css)) {
            val body = match.groupValues[1]
            val family = familyRe.find(body)?.groupValues?.get(1)?.trim() ?: continue
            val weightMatch = weightRe.find(body) ?: continue
            val style = styleRe.find(body)?.groupValues?.get(1) ?: "normal"
            val url = urlRe.find(body)?.groupValues?.get(1) ?: continue
            if (style != "normal" || !isTrustedFontUrl(url)) continue
            val weight = weightMatch.groupValues[1].toInt()
            if (seen.add("$family|$weight")) {
                out += FontFaceSource(family, weight, weightMatch.groupValues[2].isNotEmpty(), url)
            }
        }
        return out
    }

    /** Hanya `https://fonts.gstatic.com/…` tanpa userinfo, port, spasi, atau tanda kutip. */
    fun isTrustedFontUrl(url: String): Boolean {
        val prefix = "https://${MvFontPlan.TRUSTED_FONT_HOST}/"
        if (!url.startsWith(prefix) || url.length == prefix.length) return false
        return url.none { it.isWhitespace() || it == '"' || it == '\'' || it == '\\' || it == '@' }
    }

    /** Berkas yang dikenali Compose/Skia di Android: TrueType (`00 01 00 00`, `true`) atau OpenType CFF (`OTTO`). */
    fun looksLikeSfnt(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val b = IntArray(4) { head[it].toInt() and 0xFF }
        val trueType = b[0] == 0 && b[1] == 1 && b[2] == 0 && b[3] == 0
        val ascii = String(CharArray(4) { b[it].toChar() })
        return trueType || ascii == "true" || ascii == "OTTO"
    }
}

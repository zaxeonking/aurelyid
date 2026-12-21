package com.musicverse.shared.designsystem

/** Alasan sebuah berkas ditolak sebagai font (font kustom pilihan pengguna). */
enum class SfntProblem {
    /** Terlalu kecil untuk berisi tajuk SFNT. */
    TooShort,

    /** Bukan TrueType/OpenType (magic tidak dikenal). */
    NotSfnt,

    /** Koleksi `.ttc`: berisi beberapa font, Compose tidak bisa memilih salah satunya dari berkas. */
    Collection,

    /** WOFF/WOFF2: terkompresi, tidak bisa dimuat langsung oleh Android. */
    WebFont,

    /** Direktori tabel keluar dari batas berkas (terpotong/rusak). */
    Truncated,

    /** Tabel wajib tidak ada (`head`, `cmap`, dan satu tabel kontur). */
    MissingTables,
}

/**
 * Hasil membaca tajuk font. [family] = nama keluarga dari tabel `name` (null bila tak terbaca; pemanggil memakai nama
 * berkas). [weights] = bobot yang akan didaftarkan: font variabel (ada sumbu `wght`) = bobot 400..800 yang masuk
 * rentang sumbu, font statis = satu bobot dari `OS/2.usWeightClass`.
 */
class SfntInfo(
    val family: String?,
    val weights: List<Int>,
    val variable: Boolean,
    /** `true` = kontur CFF (`.otf`), `false` = TrueType (`.ttf`). Menentukan ekstensi berkas salinan. */
    val cff: Boolean,
)

sealed interface SfntResult {
    class Ok(val info: SfntInfo) : SfntResult

    class Bad(val problem: SfntProblem) : SfntResult
}

/**
 * Pembaca tajuk SFNT yang hanya membaca apa yang dibutuhkan (murni, tanpa Compose/Android, jadi diuji di JVM).
 * Bukan validator penuh: tujuannya menolak berkas yang jelas bukan font atau rusak SEBELUM disalin ke penyimpanan
 * privat dan diberikan ke mesin teks; kegagalan muat yang tersisa ditangkap lapisan Android.
 *
 * Ditulis dari spesifikasi OpenType (tabel direktori, `name`, `OS/2`, `fvar`), bukan dari kode lain.
 */
object SfntReader {
    private const val MIN_BYTES = 12
    private const val MAX_TABLES = 512
    private const val MAX_FAMILY_CHARS = 80
    private val CANDIDATE_WEIGHTS = listOf(400, 500, 600, 700, 800)

    fun read(bytes: ByteArray): SfntResult {
        if (bytes.size < MIN_BYTES) return SfntResult.Bad(SfntProblem.TooShort)
        when (tag(bytes, 0)) {
            "ttcf" -> return SfntResult.Bad(SfntProblem.Collection)
            "wOFF", "wOF2" -> return SfntResult.Bad(SfntProblem.WebFont)
        }
        val magic = u32(bytes, 0)
        val cffMagic = tag(bytes, 0) == "OTTO"
        if (!(magic == 0x00010000L || tag(bytes, 0) == "true" || cffMagic)) return SfntResult.Bad(SfntProblem.NotSfnt)

        val count = u16(bytes, 4)
        if (count < 1 || count > MAX_TABLES) return SfntResult.Bad(SfntProblem.Truncated)
        val dirEnd = 12L + 16L * count
        if (dirEnd > bytes.size) return SfntResult.Bad(SfntProblem.Truncated)

        val tables = HashMap<String, LongArray>() // tag -> [offset, length]
        for (i in 0 until count) {
            val at = 12 + 16 * i
            val offset = u32(bytes, at + 8)
            val length = u32(bytes, at + 12)
            if (offset + length > bytes.size) return SfntResult.Bad(SfntProblem.Truncated)
            tables[tag(bytes, at)] = longArrayOf(offset, length)
        }

        val hasOutlines = "glyf" in tables || "CFF " in tables || "CFF2" in tables
        if ("head" !in tables || "cmap" !in tables || !hasOutlines) return SfntResult.Bad(SfntProblem.MissingTables)

        val axis = tables["fvar"]?.let { weightAxis(bytes, it) }
        val weights =
            if (axis != null) {
                val inRange = CANDIDATE_WEIGHTS.filter { it >= axis.first && it <= axis.second }
                inRange.ifEmpty { listOf(400.coerceIn(axis.first, axis.second)) }
            } else {
                listOf(tables["OS/2"]?.let { weightClass(bytes, it) } ?: 400)
            }
        val family = tables["name"]?.let { familyName(bytes, it) }
        return SfntResult.Ok(SfntInfo(family = family, weights = weights, variable = axis != null, cff = cffMagic || "CFF " in tables))
    }

    /** Rentang sumbu `wght` (min, maks) dibulatkan, atau null bila tidak ada sumbu bobot. */
    private fun weightAxis(
        b: ByteArray,
        table: LongArray,
    ): Pair<Int, Int>? {
        val start = table[0]
        val length = table[1]
        if (length < 16) return null
        val axesOffset = u16(b, (start + 4).toInt())
        val axisCount = u16(b, (start + 8).toInt())
        val axisSize = u16(b, (start + 10).toInt())
        if (axisSize < 20 || axisCount == 0) return null
        for (i in 0 until axisCount) {
            val at = start + axesOffset + i.toLong() * axisSize
            if (at + 20 > start + length) return null
            val ai = at.toInt()
            if (tag(b, ai) == "wght") {
                val min = fixedToInt(i32(b, ai + 4))
                val max = fixedToInt(i32(b, ai + 12))
                return if (min <= max) min to max else null
            }
        }
        return null
    }

    /** 16.16 titik tetap -> bilangan bulat terdekat (cukup untuk bobot). */
    private fun fixedToInt(raw: Int): Int = ((raw.toLong() + 0x8000L) shr 16).toInt()

    private fun weightClass(
        b: ByteArray,
        table: LongArray,
    ): Int {
        if (table[1] < 6) return 400
        val w = u16(b, (table[0] + 4).toInt())
        return if (w in 100..900) w else 400
    }

    /**
     * Nama keluarga: ID 16 (tipografis) lebih diutamakan daripada ID 1; platform Windows (UTF-16BE, bahasa Inggris AS
     * didahulukan) lalu Unicode lalu Macintosh (Latin-1 kasar).
     */
    private fun familyName(
        b: ByteArray,
        table: LongArray,
    ): String? {
        val start = table[0]
        val length = table[1]
        if (length < 6) return null
        val count = u16(b, (start + 2).toInt())
        val stringsAt = start + u16(b, (start + 4).toInt())
        var best: String? = null
        var bestScore = -1
        for (i in 0 until count) {
            val at = start + 6 + 12L * i
            if (at + 12 > start + length) break
            val ai = at.toInt()
            val platform = u16(b, ai)
            val language = u16(b, ai + 4)
            val nameId = u16(b, ai + 6)
            if (nameId != 1 && nameId != 16) continue
            val len = u16(b, ai + 8)
            val off = stringsAt + u16(b, ai + 10)
            if (off + len > start + length) continue
            val text = decode(b, off.toInt(), len, utf16 = platform != 1)
            if (text.isEmpty()) continue
            val score =
                (if (nameId == 16) 100 else 0) +
                    when (platform) {
                        3 -> if (language == 0x0409) 30 else 20
                        0 -> 10
                        else -> 0
                    }
            if (score > bestScore) {
                bestScore = score
                best = text
            }
        }
        return best
    }

    private fun decode(
        b: ByteArray,
        offset: Int,
        length: Int,
        utf16: Boolean,
    ): String {
        val sb = StringBuilder()
        if (utf16) {
            var i = 0
            while (i + 1 < length) {
                sb.append(u16(b, offset + i).toChar())
                i += 2
            }
        } else {
            for (i in 0 until length) sb.append((b[offset + i].toInt() and 0xFF).toChar())
        }
        val clean = sb.toString().filter { it.code >= 0x20 && it.code != 0x7F }.trim()
        return if (clean.length > MAX_FAMILY_CHARS) clean.substring(0, MAX_FAMILY_CHARS).trim() else clean
    }

    private fun u16(
        b: ByteArray,
        at: Int,
    ): Int = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    private fun u32(
        b: ByteArray,
        at: Int,
    ): Long = (u16(b, at).toLong() shl 16) or u16(b, at + 2).toLong()

    private fun i32(
        b: ByteArray,
        at: Int,
    ): Int = (u16(b, at) shl 16) or u16(b, at + 2)

    private fun tag(
        b: ByteArray,
        at: Int,
    ): String = String(CharArray(4) { (b[at + it].toInt() and 0xFF).toChar() })
}

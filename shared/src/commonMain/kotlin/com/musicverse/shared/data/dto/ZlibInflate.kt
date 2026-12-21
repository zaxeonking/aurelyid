package com.musicverse.shared.data.dto

/**
 * Dekompresi zlib (RFC 1950 + DEFLATE RFC 1951) murni Kotlin, supaya `commonMain` tetap bebas tipe platform.
 * Dipakai membuka KRC Kugou. Mengembalikan `null` bila data rusak/terpotong; tidak pernah melempar.
 * Checksum Adler-32 tidak diperiksa (data berasal dari server yang sudah kita percaya bentuknya, hasil rusak
 * akan gagal di parser KRC).
 */
internal fun zlibInflateOrNull(input: ByteArray): ByteArray? {
    if (input.size < 3) return null
    return try {
        // Dua byte pertama = header zlib (CMF, FLG).
        InflateRun(input, 2).run()
    } catch (e: IllegalStateException) {
        null
    } catch (e: IndexOutOfBoundsException) {
        null
    }
}

private class Huffman(
    val count: IntArray,
    val symbol: IntArray,
)

private fun buildHuffman(
    lengths: IntArray,
    n: Int,
): Huffman {
    val count = IntArray(16)
    for (i in 0 until n) count[lengths[i]]++
    val offs = IntArray(16)
    for (len in 1 until 15) offs[len + 1] = offs[len] + count[len]
    val symbol = IntArray(n)
    for (sym in 0 until n) {
        val len = lengths[sym]
        if (len != 0) {
            symbol[offs[len]] = sym
            offs[len]++
        }
    }
    return Huffman(count, symbol)
}

private val LEN_BASE =
    intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
private val LEN_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
private val DIST_BASE =
    intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097,
        6145, 8193, 12289, 16385, 24577,
    )
private val DIST_EXTRA =
    intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
private val CODE_LENGTH_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

private val FIXED_LIT: Huffman by lazy {
    val lengths = IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 }
    buildHuffman(lengths, 288)
}
private val FIXED_DIST: Huffman by lazy { buildHuffman(IntArray(30) { 5 }, 30) }

private class InflateRun(
    private val src: ByteArray,
    private var pos: Int,
) {
    private var bitBuf = 0
    private var bitCnt = 0
    private var out = ByteArray(maxOf(1024, src.size * 4))
    private var outLen = 0

    fun run(): ByteArray {
        do {
            val last = bits(1)
            when (bits(2)) {
                0 -> stored()
                1 -> codes(FIXED_LIT, FIXED_DIST)
                2 -> dynamic()
                else -> error("bad block type")
            }
        } while (last == 0)
        return out.copyOf(outLen)
    }

    private fun bits(need: Int): Int {
        while (bitCnt < need) {
            check(pos < src.size) { "eof" }
            bitBuf = bitBuf or ((src[pos++].toInt() and 0xFF) shl bitCnt)
            bitCnt += 8
        }
        val value = bitBuf and ((1 shl need) - 1)
        bitBuf = bitBuf ushr need
        bitCnt -= need
        return value
    }

    private fun decode(h: Huffman): Int {
        var code = 0
        var first = 0
        var index = 0
        for (len in 1..15) {
            code = code or bits(1)
            val count = h.count[len]
            if (code - count < first) return h.symbol[index + (code - first)]
            index += count
            first += count
            first = first shl 1
            code = code shl 1
        }
        error("bad code")
    }

    private fun put(b: Int) {
        if (outLen == out.size) out = out.copyOf(out.size * 2)
        out[outLen++] = b.toByte()
    }

    private fun stored() {
        bitBuf = 0
        bitCnt = 0
        check(pos + 4 <= src.size) { "eof" }
        val len = (src[pos].toInt() and 0xFF) or ((src[pos + 1].toInt() and 0xFF) shl 8)
        val nlen = (src[pos + 2].toInt() and 0xFF) or ((src[pos + 3].toInt() and 0xFF) shl 8)
        check(len == (nlen.inv() and 0xFFFF)) { "bad stored length" }
        pos += 4
        check(pos + len <= src.size) { "eof" }
        for (i in 0 until len) put(src[pos + i].toInt() and 0xFF)
        pos += len
    }

    private fun codes(
        lit: Huffman,
        dist: Huffman,
    ) {
        while (true) {
            var sym = decode(lit)
            if (sym < 256) {
                put(sym)
            } else if (sym == 256) {
                return
            } else {
                sym -= 257
                check(sym < 29) { "bad length symbol" }
                val len = LEN_BASE[sym] + bits(LEN_EXTRA[sym])
                val ds = decode(dist)
                check(ds < 30) { "bad distance symbol" }
                val d = DIST_BASE[ds] + bits(DIST_EXTRA[ds])
                check(d <= outLen) { "distance too far" }
                for (i in 0 until len) put(out[outLen - d].toInt() and 0xFF)
            }
        }
    }

    private fun dynamic() {
        val nlen = bits(5) + 257
        val ndist = bits(5) + 1
        val ncode = bits(4) + 4
        check(nlen <= 286 && ndist <= 30) { "bad counts" }
        val lengths = IntArray(320)
        for (i in 0 until ncode) lengths[CODE_LENGTH_ORDER[i]] = bits(3)
        val codeLen = buildHuffman(lengths.copyOf(19), 19)
        val all = IntArray(320)
        var index = 0
        while (index < nlen + ndist) {
            val sym = decode(codeLen)
            if (sym < 16) {
                all[index++] = sym
            } else {
                var prev = 0
                val count: Int
                when (sym) {
                    16 -> {
                        check(index > 0) { "no previous length" }
                        prev = all[index - 1]
                        count = 3 + bits(2)
                    }
                    17 -> count = 3 + bits(3)
                    else -> count = 11 + bits(7)
                }
                check(index + count <= nlen + ndist) { "too many lengths" }
                repeat(count) { all[index++] = prev }
            }
        }
        val lit = buildHuffman(all.copyOfRange(0, nlen), nlen)
        val dist = buildHuffman(all.copyOfRange(nlen, nlen + ndist), ndist)
        codes(lit, dist)
    }
}

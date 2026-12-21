package com.musicverse.shared.scrobble

import kotlin.math.abs
import kotlin.math.sin

/**
 * MD5 murni Kotlin (tanpa API platform) untuk tanda tangan permintaan Last.fm. Bukan untuk keamanan: Last.fm
 * mewajibkan MD5 pada `api_sig`.
 */
private val SHIFTS =
    intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    )

private val CONSTANTS = IntArray(64) { (abs(sin((it + 1).toDouble())) * 4294967296.0).toLong().toInt() }

/** Hex huruf kecil 32 karakter dari MD5 teks UTF-8 [input]. */
fun md5Hex(input: String): String {
    val message = input.encodeToByteArray()
    val padded = ((message.size + 8) / 64 + 1) * 64
    val buffer = ByteArray(padded)
    message.copyInto(buffer)
    buffer[message.size] = 0x80.toByte()
    val bitLength = message.size.toLong() * 8
    for (i in 0 until 8) buffer[padded - 8 + i] = (bitLength ushr (8 * i)).toByte()

    var a0 = 0x67452301
    var b0 = 0xefcdab89L.toInt()
    var c0 = 0x98badcfeL.toInt()
    var d0 = 0x10325476

    val words = IntArray(16)
    var offset = 0
    while (offset < padded) {
        for (j in 0 until 16) {
            val p = offset + j * 4
            words[j] =
                (buffer[p].toInt() and 0xff) or
                ((buffer[p + 1].toInt() and 0xff) shl 8) or
                ((buffer[p + 2].toInt() and 0xff) shl 16) or
                ((buffer[p + 3].toInt() and 0xff) shl 24)
        }
        var a = a0
        var b = b0
        var c = c0
        var d = d0
        for (i in 0 until 64) {
            val f: Int
            val g: Int
            when {
                i < 16 -> {
                    f = (b and c) or (b.inv() and d)
                    g = i
                }
                i < 32 -> {
                    f = (d and b) or (d.inv() and c)
                    g = (5 * i + 1) % 16
                }
                i < 48 -> {
                    f = b xor c xor d
                    g = (3 * i + 5) % 16
                }
                else -> {
                    f = c xor (b or d.inv())
                    g = (7 * i) % 16
                }
            }
            val mixed = f + a + CONSTANTS[i] + words[g]
            a = d
            d = c
            c = b
            b += mixed.rotateLeft(SHIFTS[i])
        }
        a0 += a
        b0 += b
        c0 += c
        d0 += d
        offset += 64
    }

    val out = StringBuilder(32)
    for (value in intArrayOf(a0, b0, c0, d0)) {
        for (i in 0 until 4) {
            val byte = (value ushr (8 * i)) and 0xff
            out.append("0123456789abcdef"[byte ushr 4]).append("0123456789abcdef"[byte and 0x0f])
        }
    }
    return out.toString()
}

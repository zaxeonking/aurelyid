package com.musicverse.shared.domain.lyrics.embedded

/**
 * Pembaca lirik yang dibawa berkas audio di tag-nya sendiri: ID3v2 (MP3, juga FLAC berawalan ID3), komentar Vorbis
 * (FLAC, Opus, Ogg Vorbis), dan atom `©lyr` (M4A/MP4). Hanya tag yang dibaca, tidak pernah audionya; sampul (sering
 * berukuran megabita) dilewati, bukan dibaca.
 *
 * Diport dari `EmbeddedLyrics.kt` Mochy. Beda dari aslinya: bebas `java.*` dan `Charset` (commonMain wajib bebas tipe
 * platform), dan pembacaan yang rusak (panjang negatif, tag terpotong) dianggap "tidak ada lirik", tidak melempar.
 *
 * Hasilnya teks mentah: LRC bila bertanda waktu, kalau tidak teks biasa. Pemetaan ke `LyricsResult` ada di
 * [embeddedLyricsResult].
 */
object EmbeddedLyrics {
    /** Akses acak ke byte sebuah berkas. */
    interface Source {
        val size: Long

        /** Sampai [length] byte mulai [position]: lebih sedikit di ujung berkas, kosong bila di luar berkas. */
        fun read(
            position: Long,
            length: Int,
        ): ByteArray
    }

    /** [Source] di atas array byte (untuk tes dan berkas yang sudah di memori). */
    fun sourceOf(bytes: ByteArray): Source = BytesSource(bytes)

    /** Lirik di [source]: yang bertanda waktu didahulukan dari teks biasa. `null` bila tidak ada atau berkas rusak. */
    fun find(source: Source): String? =
        try {
            findUnsafe(source)
        } catch (failure: IndexOutOfBoundsException) {
            null // tag terpotong atau panjang tidak masuk akal
        } catch (failure: NegativeArraySizeException) {
            null
        }

    private fun findUnsafe(source: Source): String? {
        val head = source.read(0, 12)
        return when {
            head.startsWith("ID3") ->
                id3(source) ?: id3TagEnd(source)?.let { end ->
                    // FLAC boleh membawa tag ID3 di depan tag-nya sendiri
                    if (source.read(end, 4).startsWith("fLaC")) flac(source, end) else null
                }
            head.startsWith("fLaC") -> flac(source, 0)
            head.startsWith("OggS") -> ogg(source)
            head.size >= 8 && latin1(head, 4, 8) == "ftyp" -> mp4(source)
            else -> null
        }
    }

    // ---- ID3v2 (MP3) --------------------------------------------------------------------------

    private fun id3TagEnd(source: Source): Long? {
        val header = source.read(0, 10)
        if (header.size < 10) return null
        val footer = header[3].toInt() == 4 && header[5].toInt() and 0x10 != 0
        return 10L + syncsafe(header, 6) + if (footer) 10 else 0
    }

    private fun id3(source: Source): String? {
        val header = source.read(0, 10)
        if (header.size < 10) return null
        val major = header[3].toInt()
        if (major != 3 && major != 4) return null
        val flags = header[5].toInt()
        val tagSize = syncsafe(header, 6)
        if (tagSize <= 0) return null
        // Frame dibaca langsung dari berkas supaya sampul dilewati. Pengecualian: tag v2.3 yang ditulis tanpa sinkronisasi
        // harus dikembalikan utuh dulu sebelum frame-nya ketemu.
        val tag: Source =
            if (major == 3 && flags and 0x80 != 0) {
                if (tagSize > MAX_TAG_BYTES) return null
                BytesSource(deUnsync(source.read(10, tagSize)))
            } else {
                SliceSource(source, 10, tagSize.toLong())
            }

        var pos = 0L
        if (flags and 0x40 != 0) {
            // Header tambahan: v2.4 menghitung dirinya dalam ukurannya, v2.3 tidak.
            val extended = tag.read(0, 4)
            if (extended.size < 4) return null
            pos = if (major == 4) syncsafe(extended, 0).toLong() else int32(extended, 0).toLong() + 4
        }
        val found = ArrayList<String>()
        while (pos + 10 <= tag.size) {
            val frameHeader = tag.read(pos, 10)
            if (frameHeader.size < 10 || frameHeader[0].toInt() == 0) break // padding
            val id = latin1(frameHeader, 0, 4)
            val frameSize = if (major == 4) syncsafe(frameHeader, 4) else int32(frameHeader, 4)
            val frameFlags = (frameHeader[8].toInt() and 0xFF shl 8) or (frameHeader[9].toInt() and 0xFF)
            val start = pos + 10
            if (frameSize <= 0 || start + frameSize > tag.size) break
            pos = start + frameSize

            val compressedOrEncrypted =
                if (major == 4) frameFlags and 0x000C != 0 else frameFlags and 0x00C0 != 0
            if (compressedOrEncrypted || id !in LYRIC_FRAMES || frameSize > MAX_TAG_BYTES) continue
            var skip = 0
            if (major == 4 && frameFlags and 0x0040 != 0 || major == 3 && frameFlags and 0x0020 != 0) skip += 1 // id grup
            if (major == 4 && frameFlags and 0x0001 != 0) skip += 4 // indikator panjang data
            if (skip >= frameSize) continue
            var body = tag.read(start + skip, frameSize - skip)
            if (major == 4 && frameFlags and 0x0002 != 0) body = deUnsync(body)

            when (id) {
                "SYLT" -> sylt(body)
                "USLT" -> uslt(body)
                else -> txxx(body)
            }?.let(found::add)
        }
        return pick(found)
    }

    private class BytesSource(
        private val bytes: ByteArray,
    ) : Source {
        override val size: Long = bytes.size.toLong()

        override fun read(
            position: Long,
            length: Int,
        ): ByteArray {
            if (position < 0 || position >= size || length <= 0) return ByteArray(0)
            return bytes.copyOfRange(position.toInt(), minOf(size, position + length).toInt())
        }
    }

    /** [length] byte [base] mulai [offset], dibaca seolah berkas tersendiri. */
    private class SliceSource(
        private val base: Source,
        private val offset: Long,
        length: Long,
    ) : Source {
        override val size: Long = minOf(length, (base.size - offset).coerceAtLeast(0))

        override fun read(
            position: Long,
            length: Int,
        ): ByteArray {
            if (position < 0 || position >= size || length <= 0) return ByteArray(0)
            return base.read(offset + position, minOf(length.toLong(), size - position).toInt())
        }
    }

    /** Lirik tanpa waktu: pengkodean, bahasa, deskripsi, lalu teks. */
    private fun uslt(body: ByteArray): String? {
        if (body.size < 5) return null
        val encoding = body[0].toInt()
        if (!isKnownEncoding(encoding)) return null
        val textStart = terminatorEnd(body, 4, encoding)
        return decode(body, textStart, body.size, encoding)
    }

    /** Frame teks pengguna; lirik bila deskripsinya menyebut begitu. */
    private fun txxx(body: ByteArray): String? {
        if (body.size < 2) return null
        val encoding = body[0].toInt()
        if (!isKnownEncoding(encoding)) return null
        val descriptionEnd = terminatorEnd(body, 1, encoding)
        val description = decode(body, 1, descriptionEnd, encoding)?.trim()?.uppercase() ?: return null
        if (description !in LYRIC_KEYS) return null
        return decode(body, descriptionEnd, body.size, encoding)
    }

    // Lirik bersinkron jadi LRC. Hanya yang berwaktu milidetik dibaca: yang berwaktu bingkai jarang dan tak bisa jadi
    // waktu tanpa audionya. Entri yang diawali pemisah baris digabung jadi baris; tanpa pemisah, tiap entri = satu baris.
    private fun sylt(body: ByteArray): String? {
        if (body.size < 7) return null
        val encoding = body[0].toInt()
        if (!isKnownEncoding(encoding)) return null
        if (body[4].toInt() != 2) return null
        var pos = terminatorEnd(body, 6, encoding)
        val entries = ArrayList<Pair<Long, String>>()
        while (pos < body.size) {
            val textEnd = terminatorEnd(body, pos, encoding)
            if (textEnd + 4 > body.size) break
            val text = decode(body, pos, textEnd, encoding) ?: ""
            entries += (int32(body, textEnd).toLong() and 0xFFFFFFFFL) to text
            pos = textEnd + 4
        }
        if (entries.isEmpty()) return null
        val breaksMarkLines = entries.any { (_, text) -> text.startsWith('\n') || text.startsWith('\r') }
        val lines = ArrayList<Pair<Long, StringBuilder>>()
        for ((time, text) in entries) {
            val startsLine = !breaksMarkLines || lines.isEmpty() || text.startsWith('\n') || text.startsWith('\r')
            if (startsLine) lines += time to StringBuilder(text.trim()) else lines.last().second.append(text)
        }
        return lines
            .filter { (_, text) -> text.isNotBlank() }
            .joinToString("\n") { (time, text) -> "${lrcTime(time)}${text.toString().trim()}" }
            .takeIf { it.isNotBlank() }
    }

    // ---- FLAC ---------------------------------------------------------------------------------

    private fun flac(
        source: Source,
        start: Long,
    ): String? {
        var pos = start + 4
        repeat(MAX_FLAC_BLOCKS) {
            val header = source.read(pos, 4)
            if (header.size < 4) return null
            val last = header[0].toInt() and 0x80 != 0
            val type = header[0].toInt() and 0x7F
            val length =
                (header[1].toInt() and 0xFF shl 16) or (header[2].toInt() and 0xFF shl 8) or (header[3].toInt() and 0xFF)
            if (type == VORBIS_COMMENT_BLOCK) {
                return if (length in 1..MAX_TAG_BYTES) vorbisComments(source.read(pos + 4, length)) else null
            }
            if (last) return null
            pos += 4 + length
        }
        return null
    }

    private fun vorbisComments(block: ByteArray): String? {
        var pos = 0
        if (pos + 4 > block.size) return null
        val vendor = le32(block, pos)
        if (vendor < 0) return null
        pos += 4 + vendor // string vendor
        if (pos < 0 || pos + 4 > block.size) return null
        val count = le32(block, pos)
        pos += 4
        val found = ArrayList<String>()
        for (i in 0 until count) {
            if (pos + 4 > block.size) break
            val length = le32(block, pos)
            pos += 4
            if (length < 0 || pos + length > block.size) break
            val comment = block.decodeToString(pos, pos + length)
            pos += length
            val eq = comment.indexOf('=')
            if (eq > 0 && comment.substring(0, eq).trim().uppercase() in LYRIC_KEYS) found += comment.substring(eq + 1)
        }
        return pick(found)
    }

    // ---- Ogg (Opus, Vorbis) -------------------------------------------------------------------

    // Paket kedua aliran Ogg memuat komentar Vorbis yang sama dengan FLAC, sesudah "OpusTags" atau "\u0003vorbis".
    private fun ogg(source: Source): String? {
        val packet = oggPacket(source, index = 1) ?: return null
        val start =
            when {
                packet.startsWith("OpusTags") -> 8
                packet.size > 7 && packet[0].toInt() == 3 && latin1(packet, 1, 7) == "vorbis" -> 7
                else -> return null
            }
        return vorbisComments(packet.copyOfRange(start, packet.size))
    }

    // Satu paket utuh, dibaca halaman demi halaman: paket komentar bersampul membentang banyak halaman.
    private fun oggPacket(
        source: Source,
        index: Int,
    ): ByteArray? {
        var pos = 0L
        var packetIndex = 0
        val packet = ByteSink()
        repeat(MAX_OGG_PAGES) {
            val header = source.read(pos, 27)
            if (header.size < 27 || !header.startsWith("OggS")) return null
            val segments = header[26].toInt() and 0xFF
            val lacing = source.read(pos + 27, segments)
            if (lacing.size < segments) return null
            var body = pos + 27 + segments
            for (value in lacing) {
                val length = value.toInt() and 0xFF
                if (packetIndex == index) {
                    if (packet.size + length > MAX_TAG_BYTES) return null
                    packet.write(source.read(body, length))
                }
                body += length
                // Segmen di bawah 255 byte menutup paketnya.
                if (length < 255) {
                    if (packetIndex == index) return packet.toByteArray()
                    packetIndex++
                }
            }
            pos = body
        }
        return null
    }

    // ---- MP4 / M4A ----------------------------------------------------------------------------

    private fun mp4(source: Source): String? {
        val moov = atom(source, 0, source.size, "moov") ?: return null
        val udta = atom(source, moov.first, moov.second, "udta") ?: return null
        val meta = atom(source, udta.first, udta.second, "meta") ?: return null
        // meta adalah kotak penuh (versi dan flag sebelum anaknya), kecuali di berkas QuickTime.
        val ilst =
            atom(source, meta.first + 4, meta.second, "ilst")
                ?: atom(source, meta.first, meta.second, "ilst")
                ?: return null
        val lyrics = atom(source, ilst.first, ilst.second, "\u00A9lyr") ?: return null
        val data = atom(source, lyrics.first, lyrics.second, "data") ?: return null
        // data: tipe dan locale, lalu teks.
        val length = data.second - data.first - 8
        if (length <= 0 || length > MAX_TAG_BYTES) return null
        return pick(listOf(source.read(data.first + 8, length.toInt()).decodeToString()))
    }

    /** Isi atom [type] pertama di antara [from] dan [to]: awal dan akhirnya. */
    private fun atom(
        source: Source,
        from: Long,
        to: Long,
        type: String,
    ): Pair<Long, Long>? {
        var pos = from
        while (pos + 8 <= to) {
            val header = source.read(pos, 16)
            if (header.size < 8) return null
            var size = int32(header, 0).toLong() and 0xFFFFFFFFL
            var headerSize = 8
            when (size) {
                1L -> {
                    if (header.size < 16) return null
                    size = (int32(header, 8).toLong() and 0xFFFFFFFFL shl 32) or (int32(header, 12).toLong() and 0xFFFFFFFFL)
                    headerSize = 16
                }
                0L -> size = to - pos
            }
            if (size < headerSize) return null
            if (latin1(header, 4, 8) == type) return (pos + headerSize) to minOf(pos + size, to)
            pos += size
        }
        return null
    }

    // ---- bersama ------------------------------------------------------------------------------

    /** Yang bertanda waktu didahulukan dari teks biasa; yang hanya spasi dibuang. */
    private fun pick(found: List<String>): String? {
        val texts =
            found
                .map { it.replace("\r\n", "\n").replace('\r', '\n').trim('\u0000', ' ', '\n') }
                .filter { it.isNotBlank() }
        return texts.firstOrNull { LRC_TIMESTAMP.containsMatchIn(it) } ?: texts.firstOrNull()
    }

    private fun pad2(n: Long): String = n.toString().padStart(2, '0')

    private fun lrcTime(ms: Long): String = "[${pad2(ms / 60_000)}:${pad2(ms / 1000 % 60)}.${pad2(ms % 1000 / 10)}]"

    private fun isKnownEncoding(encoding: Int): Boolean = encoding in 0..3

    /** Tepat sesudah string yang mulai di [from]: terminator null-nya dua byte di UTF-16. */
    private fun terminatorEnd(
        bytes: ByteArray,
        from: Int,
        encoding: Int,
    ): Int {
        if (encoding == 1 || encoding == 2) {
            var i = from
            while (i + 1 < bytes.size) {
                if (bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0) return i + 2
                i += 2
            }
        } else {
            for (i in from until bytes.size) if (bytes[i].toInt() == 0) return i + 1
        }
        return bytes.size
    }

    private fun decode(
        bytes: ByteArray,
        from: Int,
        to: Int,
        encoding: Int,
    ): String? {
        if (from >= to) return null
        val text =
            when (encoding) {
                0 -> latin1(bytes, from, to)
                1 -> utf16(bytes, from, to, bigEndianDefault = true)
                2 -> utf16(bytes, from, to, bigEndianDefault = true, honorBom = false)
                else -> bytes.decodeToString(from, to)
            }
        return text.trimEnd('\u0000')
    }

    private fun latin1(
        bytes: ByteArray,
        from: Int,
        to: Int,
    ): String {
        val chars = CharArray((to - from).coerceAtLeast(0)) { (bytes[from + it].toInt() and 0xFF).toChar() }
        return chars.concatToString()
    }

    /** UTF-16 dengan BOM (FF FE = little endian, FE FF = big endian); tanpa BOM big endian, seperti `Charsets.UTF_16`. */
    private fun utf16(
        bytes: ByteArray,
        from: Int,
        to: Int,
        bigEndianDefault: Boolean,
        honorBom: Boolean = true,
    ): String {
        var start = from
        var bigEndian = bigEndianDefault
        if (honorBom && to - from >= 2) {
            val a = bytes[from].toInt() and 0xFF
            val b = bytes[from + 1].toInt() and 0xFF
            if (a == 0xFF && b == 0xFE) {
                bigEndian = false
                start += 2
            } else if (a == 0xFE && b == 0xFF) {
                bigEndian = true
                start += 2
            }
        }
        val units = (to - start) / 2 // byte ganjil di ujung dibuang
        val chars =
            CharArray(units) {
                val hi = bytes[start + it * 2 + if (bigEndian) 0 else 1].toInt() and 0xFF
                val lo = bytes[start + it * 2 + if (bigEndian) 1 else 0].toInt() and 0xFF
                ((hi shl 8) or lo).toChar()
            }
        return chars.concatToString()
    }

    /** Unsinkronisasi ID3: tiap 0xFF 0x00 ditulis untuk sebuah 0xFF. */
    private fun deUnsync(bytes: ByteArray): ByteArray {
        val out = ByteSink(bytes.size)
        var i = 0
        while (i < bytes.size) {
            out.write(bytes[i])
            if (bytes[i].toInt() and 0xFF == 0xFF && i + 1 < bytes.size && bytes[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    /** Penampung byte yang tumbuh berlipat (paket Ogg bersampul bisa belasan megabita dalam ribuan potongan kecil). */
    private class ByteSink(
        initial: Int = 256,
    ) {
        private var buffer = ByteArray(initial.coerceAtLeast(16))
        var size = 0
            private set

        private fun ensure(extra: Int) {
            if (size + extra <= buffer.size) return
            var capacity = buffer.size
            while (capacity < size + extra) capacity *= 2
            buffer = buffer.copyOf(capacity)
        }

        fun write(byte: Byte) {
            ensure(1)
            buffer[size++] = byte
        }

        fun write(bytes: ByteArray) {
            ensure(bytes.size)
            bytes.copyInto(buffer, size)
            size += bytes.size
        }

        fun toByteArray(): ByteArray = buffer.copyOf(size)
    }

    private fun syncsafe(
        b: ByteArray,
        at: Int,
    ): Int =
        (b[at].toInt() and 0x7F shl 21) or (b[at + 1].toInt() and 0x7F shl 14) or
            (b[at + 2].toInt() and 0x7F shl 7) or (b[at + 3].toInt() and 0x7F)

    private fun int32(
        b: ByteArray,
        at: Int,
    ): Int =
        (b[at].toInt() and 0xFF shl 24) or (b[at + 1].toInt() and 0xFF shl 16) or
            (b[at + 2].toInt() and 0xFF shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun le32(
        b: ByteArray,
        at: Int,
    ): Int =
        (b[at].toInt() and 0xFF) or (b[at + 1].toInt() and 0xFF shl 8) or
            (b[at + 2].toInt() and 0xFF shl 16) or (b[at + 3].toInt() and 0xFF shl 24)

    private fun ByteArray.startsWith(text: String): Boolean =
        size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }

    private val LYRIC_FRAMES = setOf("USLT", "SYLT", "TXXX")
    private val LYRIC_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")

    // Kurung tutup di-escape: mesin regex Android lebih ketat daripada Java desktop.
    private val LRC_TIMESTAMP = Regex("""\[\d{1,2}:\d{2}([.:]\d{1,3})?\]""")
    private const val VORBIS_COMMENT_BLOCK = 4
    private const val MAX_FLAC_BLOCKS = 64

    // Paket komentar bersampul besar membentang paling banyak beberapa ratus halaman.
    private const val MAX_OGG_PAGES = 1024

    /** Tag membawa sampul yang bisa megabita; di atas ini ada yang salah. */
    private const val MAX_TAG_BYTES = 16 * 1024 * 1024
}

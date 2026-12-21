package com.musicverse.shared.domain.download.finish

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Ganti nama menimpa tujuan (`moveReplace`): `renameTo` atomik di folder yang sama, cadangan hapus lalu ganti nama. */
internal fun moveReplace(
    from: File,
    to: File,
) {
    if (from.renameTo(to)) return
    if (to.exists() && !to.delete()) throw IOException("cannot overwrite ${to.name}")
    if (!from.renameTo(to)) throw IOException("cannot rename ${from.name}")
}

/**
 * Penyemat tag (`AudioFinalizer.tag`): judul, artis, album, sampul ke MP4/M4A (`moov/udta/meta/ilst`) dan MP3
 * (ID3v2.4). Wadah lain dibiarkan (false). Berkas ditulis ke `<berkas>.tagging` lalu diganti atomik, jadi berkas asal
 * selalu sah. Murni `java.io`, tanpa API Android, supaya bisa dites di JVM (`androidHostTest`).
 */
internal object AudioTagWriter {
    /** true = berkas ditulis ulang dengan tag; false = tidak ada tag untuk ditulis / wadah tak didukung / tak aman. */
    fun tag(
        file: File,
        container: AudioContainer,
        tags: AudioTags,
    ): Boolean {
        if (tags.isEmpty) return false
        val tmp = File(file.path + ".tagging")
        try {
            val ok =
                when (container.ext) {
                    "m4a" -> tagMp4(file, tmp, tags)
                    "mp3" -> tagMp3(file, tmp, tags)
                    else -> false
                }
            if (!ok) return false
            moveReplace(tmp, file)
            return true
        } finally {
            if (tmp.exists() && !tmp.delete()) tmp.deleteOnExit()
        }
    }

    /* ----------------------------------------------------------- MP3 */

    private fun synchsafe(v: Int): ByteArray =
        byteArrayOf(
            ((v shr 21) and 0x7F).toByte(),
            ((v shr 14) and 0x7F).toByte(),
            ((v shr 7) and 0x7F).toByte(),
            (v and 0x7F).toByte(),
        )

    private fun id3Frame(
        id: String,
        body: ByteArray,
    ): ByteArray {
        val f = ByteArrayOutputStream()
        f.write(id.toByteArray(Charsets.ISO_8859_1))
        f.write(synchsafe(body.size)) // ID3v2.4: ukuran frame synchsafe
        f.write(0)
        f.write(0)
        f.write(body)
        return f.toByteArray()
    }

    private fun id3Text(
        id: String,
        value: String,
    ): ByteArray {
        val b = ByteArrayOutputStream()
        b.write(3) // UTF-8
        b.write(value.toByteArray(Charsets.UTF_8))
        return id3Frame(id, b.toByteArray())
    }

    /** Isi tag ID3v2.4 tanpa header 10 byte, atau null bila tidak ada frame. Dipisah supaya bisa dites. */
    internal fun id3Frames(t: AudioTags): ByteArray? {
        val frames = ByteArrayOutputStream()
        if (t.title.isNotEmpty()) frames.write(id3Text("TIT2", t.title))
        if (t.artist.isNotEmpty()) frames.write(id3Text("TPE1", t.artist))
        if (t.album.isNotEmpty()) frames.write(id3Text("TALB", t.album))
        val cover = t.cover
        val mime = sniffImageMime(cover)
        if (cover != null && mime != null) {
            val b = ByteArrayOutputStream()
            b.write(0) // ISO-8859-1 untuk MIME + deskripsi
            b.write(mime.toByteArray(Charsets.ISO_8859_1))
            b.write(0)
            b.write(3) // sampul depan
            b.write(0) // deskripsi kosong
            b.write(cover)
            frames.write(id3Frame("APIC", b.toByteArray()))
        }
        return if (frames.size() == 0) null else frames.toByteArray()
    }

    private fun tagMp3(
        src: File,
        dst: File,
        t: AudioTags,
    ): Boolean {
        val frames = id3Frames(t) ?: return false
        RandomAccessFile(src, "r").use { input ->
            FileOutputStream(dst).use { out ->
                // Lewati tag ID3v2 lama (diganti).
                var audioStart = 0L
                val head = ByteArray(10)
                if (input.length() >= 10) {
                    input.readFully(head)
                    if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                        val size =
                            ((head[6].toInt() and 0x7F) shl 21) or ((head[7].toInt() and 0x7F) shl 14) or
                                ((head[8].toInt() and 0x7F) shl 7) or (head[9].toInt() and 0x7F)
                        val footer = (head[5].toInt() and 0x10) != 0
                        audioStart = 10L + size + (if (footer) 10 else 0)
                    }
                }
                out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0))
                out.write(synchsafe(frames.size))
                out.write(frames)
                input.seek(audioStart)
                val buf = ByteArray(COPY_BUF)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
        }
        return true
    }

    /* ----------------------------------------------------------- MP4 */

    private class Box(
        val type: String,
        val start: Long,
        val size: Long,
        val header: Int,
    ) {
        fun end(): Long = start + size
    }

    private fun readBoxes(
        f: RandomAccessFile,
        from: Long,
        to: Long,
    ): List<Box> {
        val list = ArrayList<Box>()
        var pos = from
        val h = ByteArray(16)
        while (pos + 8 <= to) {
            f.seek(pos)
            f.readFully(h, 0, 8)
            var size = ByteBuffer.wrap(h, 0, 4).int.toLong() and 0xFFFFFFFFL
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) {
                if (pos + 16 > to) throw IOException("kotak MP4 rusak")
                f.readFully(h, 8, 8)
                size = ByteBuffer.wrap(h, 8, 8).long
                header = 16
            } else if (size == 0L) {
                size = to - pos
            }
            if (size < header || pos + size > to) throw IOException("kotak MP4 rusak: $type")
            list.add(Box(type, pos, size, header))
            pos += size
        }
        return list
    }

    private fun box(
        type: String,
        vararg parts: ByteArray,
    ): ByteArray {
        val len = 8 + parts.sumOf { it.size }
        val b = ByteArrayOutputStream(len)
        b.write(ByteBuffer.allocate(4).putInt(len).array())
        b.write(type.toByteArray(Charsets.ISO_8859_1))
        for (p in parts) b.write(p)
        return b.toByteArray()
    }

    private fun mp4Item(
        name4: ByteArray,
        dataType: Int,
        payload: ByteArray,
    ): ByteArray {
        val d = ByteArrayOutputStream()
        d.write(ByteBuffer.allocate(4).putInt(dataType).array()) // versi/flag: 0,0,0,<jenis>
        d.write(ByteArray(4)) // locale
        d.write(payload)
        return box(String(name4, Charsets.ISO_8859_1), box("data", d.toByteArray()))
    }

    private fun b(vararg v: Int): ByteArray = ByteArray(v.size) { v[it].toByte() }

    /** Kotak `udta` berisi `meta/hdlr/ilst`. Dipisah supaya bisa dites. */
    internal fun buildUdta(t: AudioTags): ByteArray {
        val ilst = ByteArrayOutputStream()
        if (t.title.isNotEmpty()) {
            ilst.write(mp4Item(b(0xA9, 'n'.code, 'a'.code, 'm'.code), 1, t.title.toByteArray(Charsets.UTF_8)))
        }
        if (t.artist.isNotEmpty()) {
            val artist = t.artist.toByteArray(Charsets.UTF_8)
            ilst.write(mp4Item(b(0xA9, 'A'.code, 'R'.code, 'T'.code), 1, artist))
            ilst.write(mp4Item(b('a'.code, 'A'.code, 'R'.code, 'T'.code), 1, artist))
        }
        if (t.album.isNotEmpty()) {
            ilst.write(mp4Item(b(0xA9, 'a'.code, 'l'.code, 'b'.code), 1, t.album.toByteArray(Charsets.UTF_8)))
        }
        val cover = t.cover
        val mime = sniffImageMime(cover)
        if (cover != null && mime != null) {
            ilst.write(mp4Item(b('c'.code, 'o'.code, 'v'.code, 'r'.code), if (mime == "image/png") 14 else 13, cover))
        }
        val hdlrBody = ByteArrayOutputStream()
        hdlrBody.write(ByteArray(4)) // versi/flag
        hdlrBody.write(ByteArray(4)) // pre_defined
        hdlrBody.write("mdir".toByteArray(Charsets.ISO_8859_1))
        hdlrBody.write(ByteArray(13)) // reserved (12) + nama kosong (1)
        val hdlr = box("hdlr", hdlrBody.toByteArray())
        val metaBody = ByteArrayOutputStream()
        metaBody.write(ByteArray(4)) // meta adalah full box
        metaBody.write(hdlr)
        metaBody.write(box("ilst", ilst.toByteArray()))
        return box("udta", box("meta", metaBody.toByteArray()))
    }

    /** Geser semua offset chunk (stco/co64) di dalam moov yang menunjuk ke sesudah [threshold]. */
    internal fun shiftChunkOffsets(
        moov: ByteArray,
        from: Int,
        to: Int,
        threshold: Long,
        delta: Long,
    ) {
        var pos = from
        while (pos + 8 <= to) {
            val size = ByteBuffer.wrap(moov, pos, 4).int.toLong() and 0xFFFFFFFFL
            val type = String(moov, pos + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || pos + size > to) throw IOException("moov rusak")
            val end = (pos + size).toInt()
            when (type) {
                "trak", "mdia", "minf", "stbl" -> shiftChunkOffsets(moov, pos + 8, end, threshold, delta)
                "stco" -> {
                    val count = ByteBuffer.wrap(moov, pos + 12, 4).int
                    for (i in 0 until count) {
                        val at = pos + 16 + 4 * i
                        val v = ByteBuffer.wrap(moov, at, 4).int.toLong() and 0xFFFFFFFFL
                        if (v >= threshold) ByteBuffer.wrap(moov, at, 4).putInt((v + delta).toInt())
                    }
                }
                "co64" -> {
                    val count = ByteBuffer.wrap(moov, pos + 12, 4).int
                    for (i in 0 until count) {
                        val at = pos + 16 + 8 * i
                        val v = ByteBuffer.wrap(moov, at, 8).long
                        if (v >= threshold) ByteBuffer.wrap(moov, at, 8).putLong(v + delta)
                    }
                }
                else -> Unit
            }
            pos = end
        }
    }

    /** True bila ada `tfhd` dengan base-data-offset absolut: offset itu ikut bergeser, jadi tag tidak aman ditulis. */
    private fun hasAbsoluteFragmentOffsets(
        f: RandomAccessFile,
        top: List<Box>,
    ): Boolean {
        for (moof in top.filter { it.type == "moof" }) {
            for (traf in readBoxes(f, moof.start + moof.header, moof.end()).filter { it.type == "traf" }) {
                for (c in readBoxes(f, traf.start + traf.header, traf.end()).filter { it.type == "tfhd" }) {
                    f.seek(c.start + c.header)
                    val flags = f.readInt() and 0x00FFFFFF
                    if ((flags and 0x000001) != 0) return true
                }
            }
        }
        return false
    }

    private fun copyRange(
        input: RandomAccessFile,
        out: OutputStream,
        from: Long,
        to: Long,
    ) {
        input.seek(from)
        var left = to - from
        val buf = ByteArray(COPY_BUF)
        while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException("file truncated")
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun tagMp4(
        src: File,
        dst: File,
        t: AudioTags,
    ): Boolean {
        val udta = buildUdta(t)
        RandomAccessFile(src, "r").use { input ->
            val top = readBoxes(input, 0, input.length())
            var moov: Box? = null
            var sidxBeforeMoov = false
            for (item in top) {
                if (item.type == "moov" && moov == null) {
                    moov = item
                } else if (item.type == "sidx" && moov == null) {
                    sidxBeforeMoov = true
                }
            }
            if (moov == null || sidxBeforeMoov) return false
            if (hasAbsoluteFragmentOffsets(input, top)) return false

            // moov baru = isi lama tanpa udta lama + udta baru.
            val body = ByteArrayOutputStream()
            for (k in readBoxes(input, moov.start + moov.header, moov.end())) {
                if (k.type == "udta") continue
                val raw = ByteArray(k.size.toInt())
                input.seek(k.start)
                input.readFully(raw)
                body.write(raw)
            }
            body.write(udta)
            val newMoov = box("moov", body.toByteArray())
            val delta = newMoov.size - moov.size
            if (delta != 0L) shiftChunkOffsets(newMoov, 8, newMoov.size, moov.end(), delta)

            FileOutputStream(dst).use { out ->
                copyRange(input, out, 0L, moov.start)
                out.write(newMoov)
                // `mfra` (indeks akses acak di ujung) memuat offset absolut moof yang ikut bergeser: dibuang.
                var restEnd = input.length()
                for (item in top) {
                    if (item.type == "mfra" && item.start >= moov.end()) restEnd = minOf(restEnd, item.start)
                }
                copyRange(input, out, moov.end(), restEnd)
            }
        }
        return true
    }

    private const val COPY_BUF = 64 * 1024
}

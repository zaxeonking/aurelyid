package com.musicverse.shared.domain.player.proxy

/** Perilaku satu panggilan `open` pada [FakeUpstream]. */
sealed interface Behavior {
    /** Respons sukses; setelah [cutAfter] byte terkirim, bacaan berikutnya putus (null = tidak putus). */
    data class Ok(
        val cutAfter: Int? = null,
    ) : Behavior

    data class Status(
        val code: Int,
    ) : Behavior

    data object IoFail : Behavior
}

/**
 * Sumber palsu di atas [data]. [honorRange] false = selalu 200 dengan berkas utuh (sumber mengabaikan Range);
 * [knownLength] false = tanpa Content-Length. [calls] mencatat (from, to) tiap panggilan.
 */
class FakeUpstream(
    val data: ByteArray,
    private val honorRange: Boolean = true,
    private val knownLength: Boolean = true,
    private val behavior: (index: Int, from: Long, to: Long) -> Behavior = { _, _, _ -> Behavior.Ok() },
) : UpstreamPort {
    val calls = mutableListOf<Pair<Long, Long>>()

    private class Body(
        private val bytes: ByteArray,
        private val cutAfter: Int?,
    ) : UpstreamBody {
        var pos = 0

        override suspend fun read(
            buffer: ByteArray,
            max: Int,
        ): Int {
            if (cutAfter != null && pos >= cutAfter) throw UpstreamIoException("putus")
            if (pos >= bytes.size) return -1
            var n = minOf(max, bytes.size - pos)
            if (cutAfter != null) n = minOf(n, cutAfter - pos)
            bytes.copyInto(buffer, 0, pos, pos + n)
            pos += n
            return n
        }

        override suspend fun skip(count: Long): Long {
            val n = minOf(count, (bytes.size - pos).toLong()).toInt()
            pos += n
            return n.toLong()
        }
    }

    private object NoBody : UpstreamBody {
        override suspend fun read(
            buffer: ByteArray,
            max: Int,
        ): Int = -1

        override suspend fun skip(count: Long): Long = 0L
    }

    override suspend fun open(
        from: Long,
        to: Long,
    ): UpstreamOpened {
        val index = calls.size
        calls += from to to
        return when (val b = behavior(index, from, to)) {
            Behavior.IoFail -> throw UpstreamIoException("gagal")
            is Behavior.Status -> UpstreamOpened(b.code, null, null, -1L, NoBody) {}
            is Behavior.Ok -> {
                if (honorRange) {
                    val end = minOf(to, data.size - 1L).toInt()
                    val bytes = data.copyOfRange(from.toInt(), end + 1)
                    val range = "bytes $from-$end/${data.size}"
                    UpstreamOpened(206, null, range, bytes.size.toLong(), Body(bytes, b.cutAfter)) {}
                } else {
                    val length = if (knownLength) data.size.toLong() else -1L
                    UpstreamOpened(200, null, null, length, Body(data, b.cutAfter)) {}
                }
            }
        }
    }
}

/** Penampung byte tanpa tipe JVM (commonTest tetap bebas `java.*`). */
class ByteSink {
    private val parts = ArrayList<ByteArray>()
    private var total = 0

    fun write(bytes: ByteArray) {
        parts += bytes
        total += bytes.size
    }

    fun size(): Int = total

    fun toByteArray(): ByteArray {
        val out = ByteArray(total)
        var at = 0
        for (p in parts) {
            p.copyInto(out, at)
            at += p.size
        }
        return out
    }
}

class RecordingWriter : ProxyResponseWriter {
    var head: ProxyHead? = null
    val body = ByteSink()

    override suspend fun writeHead(head: ProxyHead) {
        this.head = head
    }

    override suspend fun write(bytes: ByteArray) = body.write(bytes)

    override suspend fun flush() = Unit
}

package id.my.aurely.shared.domain.download

fun formatBytes(bytes: Long): String {
    if (bytes < MIB) {
        val kb = kotlin.math.floor(bytes / 1024.0 + 0.5).toLong()
        return "${maxOf(1L, kb)} KB"
    }
    val tenths = (bytes * 10 + MIB / 2) / MIB
    return "${tenths / 10}.${tenths % 10} MB"
}

private const val MIB = 1024L * 1024L

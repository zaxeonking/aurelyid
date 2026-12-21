package com.musicverse.shared.domain.player.service

/** Tombol tambahan notifikasi yang bisa dipilih di Pengaturan > Pemutaran. */
enum class NotificationExtra(
    /** Nama tersimpan (jangan diubah: sudah tertulis di penyimpanan pengguna). */
    val storedName: String,
) {
    /** Ganti mode ulang: mati -> 1x -> selamanya -> mati. */
    Repeat("repeat"),

    /** Suka / batal suka lagu aktif (Lagu Disukai). */
    Like("like"),

    /** Acak hidup / mati. */
    Shuffle("shuffle"),
}

/** Kunci penyimpanan pilihan tombol tambahan (teks JSON `{"extras":["repeat","like"]}`). */
const val NOTIFICATION_EXTRAS_KEY: String = "musicverse:notification-extras:v1"

/** Bawaan untuk pengguna yang belum pernah mengatur tombol notifikasi: Suka dan Acak. */
val DEFAULT_NOTIFICATION_EXTRAS: List<NotificationExtra> = listOf(NotificationExtra.Like, NotificationExtra.Shuffle)

/** Batas tombol tambahan: Android hanya menampilkan 5 tombol (Sebelumnya, Putar/Jeda, Berikutnya + 2). */
const val MAX_NOTIFICATION_EXTRAS: Int = 2

/**
 * Rapikan pilihan: buang duplikat, pertahankan urutan, potong ke [MAX_NOTIFICATION_EXTRAS]
 * (data rusak atau terlalu banyak tidak pernah menghasilkan lebih dari batas).
 */
fun normalizeExtras(extras: Iterable<NotificationExtra>): List<NotificationExtra> =
    extras.distinct().take(MAX_NOTIFICATION_EXTRAS)

/** Nyalakan / matikan satu tombol. Menyalakan saat sudah penuh ditolak (null); pemanggil menampilkan pesan batas. */
fun toggledExtras(
    current: List<NotificationExtra>,
    extra: NotificationExtra,
    enabled: Boolean,
): List<NotificationExtra>? {
    val base = normalizeExtras(current)
    return when {
        !enabled -> base - extra
        extra in base -> base
        base.size >= MAX_NOTIFICATION_EXTRAS -> null
        else -> base + extra
    }
}

/** Teks tersimpan dari pilihan. */
fun extrasText(extras: List<NotificationExtra>): String =
    normalizeExtras(extras).joinToString(separator = ",", prefix = "{\"extras\":[", postfix = "]}") { "\"${it.storedName}\"" }

/** Baca teks tersimpan; kosong / rusak / nama asing = diabaikan. Bawaan (belum pernah diatur, data null) = [DEFAULT_NOTIFICATION_EXTRAS]; teks kosong = tanpa tombol. */
fun readExtras(raw: String?): List<NotificationExtra> {
    if (raw == null) return DEFAULT_NOTIFICATION_EXTRAS
    if (raw.isBlank()) return emptyList()
    val body = raw.substringAfter('[', "").substringBefore(']', "")
    val names = Regex("\"([a-z]+)\"").findAll(body).map { it.groupValues[1] }
    return normalizeExtras(names.mapNotNull { n -> NotificationExtra.entries.firstOrNull { it.storedName == n } }.toList())
}

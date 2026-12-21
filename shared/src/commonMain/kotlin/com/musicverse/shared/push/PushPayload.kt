package com.musicverse.shared.push

import com.musicverse.shared.navigation.RouteCodec
import com.musicverse.shared.share.parseShareLink
import com.musicverse.shared.together.parseTogetherLink

/** Jenis push. [wire] = nilai bidang `type` di pesan FCM (data-only). */
enum class PushType(val wire: String) {
    Announcement("announcement"),
    TogetherInvite("together_invite"),
    TogetherChat("together_chat"),
    ShareUpdated("share_updated"),
    ArtistRelease("artist_release"),
    ;

    companion object {
        fun fromWire(raw: String?): PushType? = entries.firstOrNull { it.wire == raw }
    }
}

/** Isi push yang sudah divalidasi. [uid] != null = hanya untuk akun itu (klien membuang bila akun aktif berbeda). */
data class PushPayload(
    val type: PushType,
    val title: String,
    val body: String,
    val route: String?,
    val uid: String?,
)

/**
 * Pembaca pesan FCM (data-only). Pesan server tidak dipercaya begitu saja: jenis harus dikenal, teks dibatasi, dan
 * [PushPayload.route] hanya diterima bila berupa tautan dalam MusicVerse (`musicverse://...`, tautan bagikan, atau tautan
 * Listen Together). Rute hanya MEMILIH layar; tidak ada push yang memicu aksi (impor, unduh, putar).
 */
object PushPayloadParser {
    const val MAX_TITLE = 80
    const val MAX_BODY = 240
    const val MAX_UID = 128

    fun parse(data: Map<String, String>): PushPayload? {
        val type = PushType.fromWire(data["type"]) ?: return null
        val title = data["title"]?.trim().orEmpty().take(MAX_TITLE)
        if (title.isEmpty()) return null
        val body = data["body"]?.trim().orEmpty().take(MAX_BODY)
        val route = data["route"]?.trim()?.takeIf { it.isNotEmpty() && isSafeRoute(it) }
        val uid = data["uid"]?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_UID)
        return PushPayload(type, title, body, route, uid)
    }

    fun isSafeRoute(raw: String): Boolean {
        if (raw.length > 512) return false
        return RouteCodec.parse(raw) != null && listOf(RouteCodec.SCHEME, RouteCodec.LEGACY_SCHEME).any { raw.startsWith("$it://", ignoreCase = true) } ||
            parseShareLink(raw) != null ||
            parseTogetherLink(raw) != null
    }
}

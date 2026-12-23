package id.my.aurely.app.roles

import id.my.aurely.shared.together.PublicProfile
import org.json.JSONObject
import java.text.NumberFormat

internal const val INFINITE = Int.MAX_VALUE

internal fun statText(value: Int): String = if (value == INFINITE) "\u221E" else NumberFormat.getIntegerInstance().format(value)

/** Angka tambahan dari admin. Hanya untuk tampilan: data asli pengguna tidak diubah. */
internal data class Boosts(val all: Map<String, Int> = emptyMap(), val users: Map<String, Map<String, Int>> = emptyMap()) {
    fun extra(fid: String?, key: String): Int = (all[key] ?: 0) + (fid?.let { users[it]?.get(key) } ?: 0)

    private fun infinite(fid: String?, key: String): Boolean = all[key] == INFINITE || (fid != null && users[fid]?.get(key) == INFINITE)

    fun add(fid: String?, key: String, base: Int): Int =
        if (infinite(fid, key)) INFINITE else (base.toLong() + extra(fid, key)).coerceIn(0L, INFINITE.toLong()).toInt()

    fun apply(fid: String?, p: PublicProfile): PublicProfile =
        p.copy(
            libSongs = add(fid, "songs", p.libSongs),
            libLists = add(fid, "playlists", p.libLists),
            libLikes = add(fid, "likes", p.libLikes),
            minutes = add(fid, "minutes", p.minutes),
            plays = add(fid, "plays", p.plays),
            totalPlays = add(fid, "plays", p.totalPlays),
            uniqueTracks = add(fid, "uniqueTracks", p.uniqueTracks),
            uniqueArtists = add(fid, "uniqueArtists", p.uniqueArtists),
            activeDays = add(fid, "activeDays", p.activeDays).let { if (infinite(fid, "activeDays")) it else it.coerceAtMost(30) },
        )

    companion object {
        private fun values(o: JSONObject?): Map<String, Int> =
            o?.keys()?.asSequence()?.associateWith { o.optInt(it) }.orEmpty()

        fun parse(o: JSONObject?): Boosts {
            val users = o?.optJSONObject("users")
            return Boosts(
                values(o?.optJSONObject("all")),
                users?.keys()?.asSequence()?.associateWith { values(users.optJSONObject(it)) }.orEmpty(),
            )
        }
    }
}

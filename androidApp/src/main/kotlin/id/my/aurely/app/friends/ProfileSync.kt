package id.my.aurely.app.friends

import android.util.Log
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.history.listenerScore
import id.my.aurely.shared.together.PublicProfile
import id.my.aurely.shared.together.PublicProfileArtist
import id.my.aurely.shared.together.PublicProfileSong
import id.my.aurely.shared.together.buildProfileSummary
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * Ringkasan profil tiap akun di `profiles/{ID}`: dikirim otomatis saat app dibuka dan tiap datanya berubah, tanpa perlu membuka
 * chat apa pun. Isinya nama, foto, poin gelar, dan ringkasan dengar (angka + lagu/artis teratas), bukan riwayat lengkap.
 */
private const val TAG = "ProfileSync"
private const val RESEND_DELAY_MS = 60_000L

private fun profileDoc(fid: String) = AurelyFirebase.firestore.collection("profiles").document(fid)

internal suspend fun syncOwnProfile(app: AurelyApp) {
    val installedAt = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime }.getOrDefault(0L)
    var sent: String? = null
    combine(Friends.me, app.playLogRepository.entries(), app.userPlaylistRepository.playlistsShared) { fid, log, lists ->
        Triple(fid, log, lists)
    }.collectLatest { (fid, log, lists) ->
        if (fid == null) return@collectLatest
        // Kiriman pertama cepat; perubahan berikutnya dikumpulkan supaya tidak menulis terus-menerus.
        delay(if (sent == null) 2_000L else RESEND_DELAY_MS)
        val name = Friends.myName()
        val photo = Friends.myPhoto()
        val (points, data) =
            withContext(Dispatchers.Default) {
                val zone = TimeZone.getDefault()
                val s =
                    buildProfileSummary(
                        log,
                        name,
                        System.currentTimeMillis(),
                        librarySongs = lists.flatMap { it.tracks }.distinctBy { it.id }.size,
                        libraryPlaylists = lists.count { it.id != LIKED_ID },
                        libraryLikes = lists.firstOrNull { it.id == LIKED_ID }?.tracks?.size ?: 0,
                    ) { t -> zone.getOffset(t).toLong() }
                val json =
                    JSONObject()
                        .put("since", installedAt)
                        .put("libSongs", s.libSongs)
                        .put("libLists", s.libLists)
                        .put("libLikes", s.libLikes)
                        .put("totalPlays", s.totalPlays)
                        .put("topArtist", s.topArtist)
                        .put("persona", s.persona)
                        .put("hourly", JSONArray(s.hourly))
                        .put("weekly", JSONArray(s.weekly))
                        .put("uniqueTracks", s.uniqueTracks)
                        .put("uniqueArtists", s.uniqueArtists)
                        .put("activeDays", s.activeDays)
                        .put("newTracks", s.newTracks)
                        .put("minutes", s.minutes)
                        .put("plays", s.plays)
                        .put("songs", JSONArray(s.songs.map { JSONObject().put("title", it.title).put("artist", it.artist).put("cover", it.cover).put("count", it.count) }))
                        .put("artists", JSONArray(s.artists.map { JSONObject().put("name", it.name).put("count", it.count).put("img", it.img) }))
                listenerScore(s.libSongs, s.totalPlays) to json.toString()
            }
        val signature = "$fid|$name|$photo|$data"
        if (signature == sent) return@collectLatest
        profileDoc(fid)
            .set(mapOf("name" to name, "photo" to photo, "points" to points, "data" to data))
            .addOnSuccessListener { sent = signature }
            .addOnFailureListener { Log.w(TAG, "Publish profile failed", it) }
        Friends.publishPoints(points)
    }
}

/** Data profil [fid] yang sudah dikirim HP-nya. Null = belum pernah terkirim atau gagal dibaca. */
internal data class StoredProfile(val name: String, val photo: String?, val points: Int, val profile: PublicProfile)

internal fun loadProfile(fid: String, done: (StoredProfile?) -> Unit) {
    profileDoc(fid).get()
        .addOnSuccessListener { d ->
            done(
                runCatching {
                    val o = JSONObject(d.getString("data")!!)
                    val name = d.getString("name").orEmpty()
                    val photo = d.getString("photo")?.takeIf { it.startsWith("https://") }
                    StoredProfile(name, photo, d.getLong("points")?.toInt() ?: 0, parseProfile(fid, name, photo, o))
                }.getOrNull(),
            )
        }
        .addOnFailureListener {
            Log.w(TAG, "Read profile failed", it)
            done(null)
        }
}

private fun parseProfile(fid: String, name: String, photo: String?, o: JSONObject): PublicProfile {
    fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    fun JSONObject.link(key: String): String? = text(key)?.takeIf { it.startsWith("https://") }
    fun ints(key: String): List<Int> = o.optJSONArray(key)?.let { a -> List(a.length()) { a.optInt(it) } }.orEmpty()
    fun objects(key: String): List<JSONObject> = o.optJSONArray(key)?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() }.orEmpty()
    return PublicProfile(
        id = fid,
        name = name,
        handle = null,
        avatar = photo,
        sinceMs = o.optLong("since"),
        libSongs = o.optInt("libSongs"),
        libLists = o.optInt("libLists"),
        libLikes = o.optInt("libLikes"),
        totalPlays = o.optInt("totalPlays"),
        topArtist = o.text("topArtist"),
        persona = o.text("persona"),
        hourly = ints("hourly"),
        weekly = ints("weekly"),
        uniqueTracks = o.optInt("uniqueTracks"),
        uniqueArtists = o.optInt("uniqueArtists"),
        activeDays = o.optInt("activeDays"),
        newTracks = o.optInt("newTracks"),
        minutes = o.optInt("minutes"),
        plays = o.optInt("plays"),
        songs = objects("songs").map { PublicProfileSong(it.optString("title"), it.optString("artist"), it.link("cover"), it.optInt("count")) },
        artists = objects("artists").map { PublicProfileArtist(it.optString("name"), it.optInt("count"), it.link("img")) },
    )
}

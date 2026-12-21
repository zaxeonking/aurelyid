package com.musicverse.shared.library

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.ManualPinLookup
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.SourcePlugin
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.search.MAX_QUERY_LENGTH
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Penyimpanan pilihan manual (`mv:manualPins:v1`, PAR-LIB-08). Pembacaan memakai [ManualPinLookup]. */
interface ManualPinStore : ManualPinLookup {
    /** False bila penyimpanan gagal. */
    suspend fun pin(
        wanted: WantedTrack,
        pick: ManualPick,
    ): Boolean

    suspend fun forget(wanted: WantedTrack)
}

/** Batas hasil per penyedia di daftar Cari manual (**[?]** D22-20: legacy belum dibaca). */
const val MANUAL_RESULTS_PER_PLUGIN = 8

/** Kata kunci awal: `judul artis`, spasi dirapikan, dipotong ke [MAX_QUERY_LENGTH]. */
fun defaultManualQuery(track: Track): String {
    val raw = "${track.title} ${track.artistText}"
    val sb = StringBuilder(raw.length)
    var space = false
    for (c in raw.trimJs()) {
        if (c.isWhitespace()) {
            space = true
        } else {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(c)
            space = false
        }
    }
    return sb.toString().take(MAX_QUERY_LENGTH)
}

/** Hasil pencarian manual: [failedPlugins] = nama penyedia yang gagal (tidak menggagalkan penyedia lain). */
data class ManualSearchResult(
    val picks: List<ManualPick>,
    val failedPlugins: List<String>,
) {
    /** Tidak ada hasil sama sekali DAN ada yang gagal = kemungkinan masalah jaringan, bukan "tidak ada lagu". */
    val looksOffline: Boolean get() = picks.isEmpty() && failedPlugins.isNotEmpty()
}

/**
 * Mencari sumber audio di semua penyedia sekaligus untuk dipilih pengguna (PAR-LIB-08). Hasil diurutkan per penyedia
 * (urutan [plugins]) lalu urutan hasil penyedia itu; hit tanpa id dan hit ganda (penyedia + id sama) dibuang.
 */
class ManualSearcher(
    private val plugins: List<SourcePlugin>,
    private val perPlugin: Int = MANUAL_RESULTS_PER_PLUGIN,
) {
    suspend fun search(query: String): ManualSearchResult {
        val text = query.trimJs().take(MAX_QUERY_LENGTH)
        if (text.isEmpty() || plugins.isEmpty()) return ManualSearchResult(emptyList(), emptyList())
        val perSource =
            coroutineScope {
                plugins
                    .map { plugin ->
                        async<Pair<SourcePlugin, List<SourceHit>?>> {
                            try {
                                plugin to plugin.search(text)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                plugin to null
                            }
                        }
                    }.awaitAll()
            }
        val picks = ArrayList<ManualPick>()
        val failed = ArrayList<String>()
        val seen = HashSet<String>()
        for ((plugin, hits) in perSource) {
            if (hits == null) {
                failed.add(plugin.displayName)
                continue
            }
            var taken = 0
            for (hit in hits) {
                if (taken >= perPlugin) break
                if (hit.id.isBlank() || !seen.add("${plugin.id}\u0000${hit.id}")) continue
                picks.add(ManualPick(plugin.id, plugin.displayName, hit))
                taken++
            }
        }
        return ManualSearchResult(picks, failed)
    }
}

/** Membungkus [ManualPinStore] untuk satu lagu di playlist. */
class ManualPinner(
    private val store: ManualPinStore,
) {
    suspend fun current(track: Track): ManualPick? = store.pinFor(track.toWanted())

    suspend fun pin(
        track: Track,
        pick: ManualPick,
    ): LibraryNotice = if (store.pin(track.toWanted(), pick)) LibraryNotice.ManualPinned(pick.hit.title) else LibraryNotice.ManualPinFailed

    suspend fun clear(track: Track): LibraryNotice {
        store.forget(track.toWanted())
        return LibraryNotice.ManualPinCleared(track.title)
    }
}

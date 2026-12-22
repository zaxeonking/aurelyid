package id.my.aurely.shared.library

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.source.ManualPick
import id.my.aurely.shared.domain.source.ManualPinLookup
import id.my.aurely.shared.domain.source.SourceHit
import id.my.aurely.shared.domain.source.SourcePlugin
import id.my.aurely.shared.domain.source.WantedTrack
import id.my.aurely.shared.domain.source.toWanted
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.MAX_QUERY_LENGTH
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

interface ManualPinStore : ManualPinLookup {
    suspend fun pin(
        wanted: WantedTrack,
        pick: ManualPick,
    ): Boolean

    suspend fun forget(wanted: WantedTrack)
}

const val MANUAL_RESULTS_PER_PLUGIN = 8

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

data class ManualSearchResult(
    val picks: List<ManualPick>,
    val failedPlugins: List<String>,
) {
    val looksOffline: Boolean get() = picks.isEmpty() && failedPlugins.isNotEmpty()
}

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

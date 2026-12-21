package com.musicverse.shared.data.source

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.ItunesRowDto
import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.domain.lyrics.stripArtistPrefix
import com.musicverse.shared.domain.source.AliasProvider
import com.musicverse.shared.domain.source.TrackAlias
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.domain.source.sameSpelling
import com.musicverse.shared.domain.source.scriptGap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

private val ARTIST_SEPARATOR = Regex("$JS_SPACE*[,&;]$JS_SPACE*")

private const val DURATION_TOLERANCE_S = 2.5
private const val MAX_ALIASES = 6

/** Batas cache sesi (legacy tanpa batas); saat penuh cache dikosongkan, bukan satu per satu. */
private const val MAX_CACHED = 500

/**
 * Nama lain lagu yang SAMA dalam bahasa/aksara lain (judul Spotify "Yuzutsu" = "夕星-ゆうづつ-" di YouTube Music),
 * dari katalog iTunes di storefront us/jp/kr. Padanan `fetchTitleAliases`/`peekAliases` (`titleAliases.ts`).
 * Hasil hanya dipakai bila durasinya sama (selisih <= 2,5 dtk) dan artisnya cocok atau beda aksara.
 *
 * Tidak melempar kecuali pembatalan. Hasil di-cache selama sesi; kegagalan jaringan (semua storefront gagal) TIDAK
 * di-cache supaya dicoba lagi lain kali.
 */
class ItunesAliasProvider(
    private val api: ItunesApi,
    private val storefronts: List<String> = listOf("us", "jp", "kr"),
) : AliasProvider {
    private val cache = MutableStateFlow<Map<String, List<TrackAlias>>>(emptyMap())

    override fun peek(wanted: WantedTrack): List<TrackAlias> = cache.value[aliasKey(wanted)].orEmpty()

    override suspend fun fetch(wanted: WantedTrack): List<TrackAlias> {
        val key = aliasKey(wanted)
        cache.value[key]?.let { return it }
        // Tanpa durasi acuan tidak ada cara memastikan itu lagu yang sama.
        val expected = wanted.durationSeconds?.toDouble() ?: return emptyList()
        val title = stripArtistPrefix(wanted.title, wanted.artists)
        val artist = wanted.artists.split(ARTIST_SEPARATOR).firstOrNull()?.trimJs().orEmpty()
        val term = "$title $artist".trimJs()
        if (term.isEmpty()) return emptyList()

        val settled: List<List<ItunesRowDto>?> =
            coroutineScope { storefronts.map { country -> async { rowsOrNull(term, country) } }.awaitAll() }

        val found = ArrayList<TrackAlias>()
        // Kunci = judul + artis: nama lain bisa berupa judul yang sama dengan artis beda aksara.
        val seen = hashSetOf("${normalizeSearchText(title)}|${normalizeSearchText(artist)}")
        val wantArtist = normalizeSearchText(artist)
        loop@ for (rows in settled) {
            if (rows == null) continue
            for (song in rows) {
                val trackName = song.trackName ?: continue
                val artistName = song.artistName ?: continue
                val millis = song.trackTimeMillis ?: continue
                if (abs(millis / 1000.0 - expected) > DURATION_TOLERANCE_S) continue
                val gotArtist = normalizeSearchText(artistName)
                val artistOk =
                    gotArtist.contains(wantArtist) ||
                        wantArtist.contains(gotArtist) ||
                        sameSpelling(artist, artistName) ||
                        scriptGap(artist, artistName)
                if (!artistOk) continue
                val name = trackName.trimJs()
                val id = "${normalizeSearchText(name)}|$gotArtist"
                if (name.isEmpty() || !seen.add(id)) continue
                found.add(TrackAlias(name, artistName.trimJs()))
                if (found.size >= MAX_ALIASES) break@loop
            }
        }
        // Hanya hasil nyata yang di-cache.
        if (settled.any { it != null }) {
            val result = found.toList()
            cache.update { current -> (if (current.size >= MAX_CACHED) emptyMap() else current) + (key to result) }
        }
        return found
    }

    /** Baris satu storefront, atau null bila gagal (jaringan, respons rusak). Pembatalan merambat. */
    private suspend fun rowsOrNull(
        term: String,
        country: String,
    ): List<ItunesRowDto>? =
        try {
            (api.searchSongRows(term, country) as? Outcome.Ok)?.value
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
            null
        }

    private fun aliasKey(wanted: WantedTrack): String =
        normalizeSearchText("${wanted.title}|${wanted.artists}|${wanted.durationSeconds ?: ""}")
}

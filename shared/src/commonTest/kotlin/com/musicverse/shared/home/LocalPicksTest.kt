package com.musicverse.shared.home

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val NOW = 100L * DAY_MS

private fun play(
    id: String,
    daysAgo: Double,
) = PlayLogEntry(homeTrack(id, "Artis $id"), NOW - (daysAgo * DAY_MS).toLong(), false)

private fun ids(tracks: List<Track>) = tracks.map { it.id.value }

/** Putaran yang lama dengarnya tercatat: log + [PlayTimeEntry] (default 3 menit). */
private fun timedOf(
    log: List<PlayLogEntry>,
    ms: (PlayLogEntry) -> Long = { 180_000L },
) = log.map { PlayTimeEntry(it.at, recentKey(it.track), ms(it)) }

class LocalPicksTest {
    @Test
    fun seedsAreRecentThenWeekTopThenAllTimeTopWithoutDuplicates() {
        val log =
            buildList {
                repeat(6) { add(play("lama", 60.0 + it)) } // terbanyak sepanjang masa, tapi sudah lama
                repeat(3) { add(play("pekan", 2.0 + it / 10.0)) } // terbanyak 7 hari
                add(play("r1", 0.01))
                add(play("r2", 0.02))
            }
        val seeds = ids(quickPickSeeds(log, timedOf(log), NOW))
        assertEquals(listOf("r1", "r2", "pekan"), seeds.take(3)) // 5 putaran terakhir: r1, r2, lalu pekan x3 (satu kunci)
        assertTrue("lama" in seeds)
        assertEquals(seeds.toSet().size, seeds.size) // tanpa kembar
    }

    @Test
    fun seedsEmptyForEmptyLog() {
        assertTrue(quickPickSeeds(emptyList(), emptyList(), NOW).isEmpty())
    }

    @Test
    fun seedsCapAllTimeAtTen() {
        val log = (1..30).map { play("s$it", 40.0 + it) }
        // tak ada putaran 7 hari terakhir; 5 terbaru + 10 terbanyak (seri -> terbaru dulu), saling tumpang tindih
        val seeds = quickPickSeeds(log, timedOf(log), NOW)
        assertTrue(seeds.size <= QUICK_PICK_RECENT_SEEDS + QUICK_PICK_ALL_TIME_SEEDS)
        assertEquals(seeds.map { recentKey(it) }.toSet().size, seeds.size)
    }

    @Test
    fun votesCountOnePerSeedAndOrderByVotes() {
        val a = homeTrack("a")
        val b = homeTrack("b", "Lain")
        val c = homeTrack("c", "Lain")
        val result = voteQuickPicks(listOf(listOf(a, b, b), listOf(c, b), listOf(c, a)))
        // b: 2 suara (ganda dalam satu benih dihitung sekali); a: 2; c: 2 -> seri = yang pertama muncul
        assertEquals(listOf("a", "b", "c"), ids(result))
        val strong = voteQuickPicks(listOf(listOf(a), listOf(a, b), listOf(a, b, c)))
        assertEquals(listOf("a", "b", "c"), ids(strong))
    }

    @Test
    fun votesHonourExclusions() {
        val a = homeTrack("a")
        val b = homeTrack("b", "Lain")
        val result =
            voteQuickPicks(
                listOf(listOf(a, b), listOf(a, b)),
                exclude = { it.id.value == "a" },
            )
        assertEquals(listOf("b"), ids(result))
        assertTrue(voteQuickPicks(listOf(listOf(a)), excludeKeys = setOf(recentKey(a))).isEmpty())
    }

    @Test
    fun votesRespectLimit() {
        val many = (1..150).map { homeTrack("t$it", "A$it") }
        assertEquals(QUICK_PICK_MAX, voteQuickPicks(listOf(many)).size)
        assertEquals(3, voteQuickPicks(listOf(many), limit = 3).size)
    }

    @Test
    fun forgottenNeedsOldPlaysAndAFivefoldDropRecently() {
        val log =
            buildList {
                repeat(10) { add(play("lupa", 50.0 + it)) } // 10 lama, 0 baru -> terlupakan
                repeat(10) { add(play("masihSuka", 50.0 + it)) } // 10 lama
                repeat(3) { add(play("masihSuka", 1.0 + it)) } // 3 baru: 0,2 x 10 = 2 < 3 -> tidak
                repeat(10) { add(play("hampir", 50.0 + it)) }
                add(play("hampir", 1.0)) // 1 baru: 2 > 1 -> terlupakan
                add(play("baruSaja", 1.0)) // tanpa putaran lama -> tidak
            }
        val result = ids(forgottenFavorites(log, timedOf(log), NOW))
        assertEquals(setOf("lupa", "hampir"), result.toSet())
        assertEquals(listOf("lupa", "hampir").sorted(), result.sorted())
        assertTrue("masihSuka" !in result && "baruSaja" !in result)
    }

    @Test
    fun forgottenOrdersByOldListeningTimeAscendingLikeMetrolist() {
        val log =
            buildList {
                repeat(5) { add(play("lima", 60.0 + it)) }
                repeat(8) { add(play("delapan", 40.0 + it)) }
                repeat(5) { add(play("limaLebihLama", 90.0 + it)) }
            }
        val order = ids(forgottenFavorites(log, timedOf(log), NOW))
        assertEquals("delapan", order.last()) // lama dengar lama terbesar di belakang
        assertEquals(setOf("lima", "limaLebihLama"), order.take(2).toSet())
    }

    @Test
    fun classicMixesFiltersBeforeSamplingAndCaps() {
        val quick = (1..30).map { homeTrack("q$it", "Q$it") }
        val forgotten = (1..20).map { homeTrack("f$it", "F$it") }
        val picks = classicQuickPicks(quick, forgotten, Random(1))
        assertEquals(CLASSIC_PICK_COUNT, picks.size)
        assertEquals(picks.map { recentKey(it) }.toSet().size, picks.size)
        assertTrue(picks.none { it.id.value.startsWith("f") && it.id.value.removePrefix("f").toInt() > CLASSIC_FORGOTTEN_TAKE })

        // yang ditolak tidak memakan jatah: hanya 3 lolos -> 3 hasil, bukan 3 dari 20
        val few = classicQuickPicks(quick, forgotten, Random(2), exclude = { it.id.value !in setOf("q1", "q2", "f1") })
        assertEquals(setOf("q1", "q2", "f1"), ids(few).toSet())
    }

    @Test
    fun loaderVotesAcrossSeedsAndSkipsFailingSeeds() =
        runTest {
            val shared = homeTrack("x", "X")
            val onlyA = homeTrack("a", "A")
            val source =
                SimilarTrackSource { seed ->
                    when (seed.id.value) {
                        "s1" -> listOf(shared, onlyA)
                        "s2" -> listOf(shared)
                        else -> error("sumber gagal")
                    }
                }
            val seeds = listOf(homeTrack("s1"), homeTrack("s2"), homeTrack("s3"))
            assertEquals(listOf("x", "a"), ids(loadQuickPicks(seeds, source)))
            assertTrue(loadQuickPicks(emptyList(), source).isEmpty())
        }

    @Test
    fun loaderLimitsSeedsAndPropagatesCancellation() =
        runTest {
            var calls = 0
            val source =
                SimilarTrackSource {
                    calls += 1
                    emptyList()
                }
            loadQuickPicks((1..40).map { homeTrack("s$it", "A$it") }, source)
            assertEquals(QUICK_PICK_MAX_SEEDS, calls)

            val cancelling = SimilarTrackSource { throw kotlin.coroutines.cancellation.CancellationException("batal") }
            assertFailsWith<kotlin.coroutines.cancellation.CancellationException> {
                loadQuickPicks(listOf(homeTrack("s1")), cancelling)
            }
        }

    @Test
    fun listeningTimeNotPlayCountDecidesSeedsAndForgotten() {
        val log =
            buildList {
                repeat(5) { add(play("sering", 60.0 + it)) } // 5 putaran tapi cuma 10 dtk tiap putaran
                add(play("lama", 61.5)) // 1 putaran tapi 4 menit
                repeat(5) { add(play("baru$it", 0.1 + it / 100.0)) } // mengisi 5 benih "putaran terakhir"
            }
        val short = { e: PlayLogEntry -> if (e.track.id.value == "sering") 10_000L else 240_000L }
        val seeds = ids(quickPickSeeds(log, timedOf(log, short), NOW))
        assertTrue(seeds.indexOf("lama") < seeds.indexOf("sering")) // lama dengar menang atas jumlah putaran
        val forgotten = ids(forgottenFavorites(log, timedOf(log, short), NOW))
        assertEquals(listOf("sering", "lama"), forgotten) // menaik menurut lama dengar lama: 50 dtk < 240 dtk
    }

    @Test
    fun rowsWithoutRecordedTimeCountAsZeroOnceAnyTimeIsRecorded() {
        val log = (0..5).map { play("a", 50.0 + it) } + (0..5).map { play("b", 50.0 + it) }
        val onlyA = timedOf(log.filter { it.track.id.value == "a" })
        assertEquals(listOf("a"), ids(forgottenFavorites(log, onlyA, NOW)))
        // tanpa catatan sama sekali: cadangan hitung putaran, jadi keduanya muncul
        assertEquals(setOf("a", "b"), ids(forgottenFavorites(log, emptyList(), NOW)).toSet())
    }
}

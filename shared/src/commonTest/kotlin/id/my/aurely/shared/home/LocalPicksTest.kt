package id.my.aurely.shared.home

import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.player.SimilarTrackSource
import id.my.aurely.shared.domain.track.Track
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

private fun timedOf(
    log: List<PlayLogEntry>,
    ms: (PlayLogEntry) -> Long = { 180_000L },
) = log.map { PlayTimeEntry(it.at, recentKey(it.track), ms(it)) }

class LocalPicksTest {
    @Test
    fun seedsAreRecentThenWeekTopThenAllTimeTopWithoutDuplicates() {
        val log =
            buildList {
                repeat(6) { add(play("lama", 60.0 + it)) }
                repeat(3) { add(play("pekan", 2.0 + it / 10.0)) }
                add(play("r1", 0.01))
                add(play("r2", 0.02))
            }
        val seeds = ids(quickPickSeeds(log, timedOf(log), NOW))
        assertEquals(listOf("r1", "r2", "pekan"), seeds.take(3))
        assertTrue("lama" in seeds)
        assertEquals(seeds.toSet().size, seeds.size)
    }

    @Test
    fun seedsEmptyForEmptyLog() {
        assertTrue(quickPickSeeds(emptyList(), emptyList(), NOW).isEmpty())
    }

    @Test
    fun seedsCapAllTimeAtTen() {
        val log = (1..30).map { play("s$it", 40.0 + it) }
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
                repeat(10) { add(play("lupa", 50.0 + it)) }
                repeat(10) { add(play("masihSuka", 50.0 + it)) }
                repeat(3) { add(play("masihSuka", 1.0 + it)) }
                repeat(10) { add(play("hampir", 50.0 + it)) }
                add(play("hampir", 1.0))
                add(play("baruSaja", 1.0))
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
        assertEquals("delapan", order.last())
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
                repeat(5) { add(play("sering", 60.0 + it)) }
                add(play("lama", 61.5))
                repeat(5) { add(play("baru$it", 0.1 + it / 100.0)) }
            }
        val short = { e: PlayLogEntry -> if (e.track.id.value == "sering") 10_000L else 240_000L }
        val seeds = ids(quickPickSeeds(log, timedOf(log, short), NOW))
        assertTrue(seeds.indexOf("lama") < seeds.indexOf("sering"))
        val forgotten = ids(forgottenFavorites(log, timedOf(log, short), NOW))
        assertEquals(listOf("sering", "lama"), forgotten)
    }

    @Test
    fun rowsWithoutRecordedTimeCountAsZeroOnceAnyTimeIsRecorded() {
        val log = (0..5).map { play("a", 50.0 + it) } + (0..5).map { play("b", 50.0 + it) }
        val onlyA = timedOf(log.filter { it.track.id.value == "a" })
        assertEquals(listOf("a"), ids(forgottenFavorites(log, onlyA, NOW)))
        assertEquals(setOf("a", "b"), ids(forgottenFavorites(log, emptyList(), NOW)).toSet())
    }
}

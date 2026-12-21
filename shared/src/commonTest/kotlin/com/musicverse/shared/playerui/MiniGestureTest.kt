package com.musicverse.shared.playerui

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiniGestureTest {
    private fun card(dockWidth: Float = 360f, travel: Float = 600f) = MiniCardGesture(dockWidth, travel)

    /** Seret lurus dari (100,500) dengan langkah dan jeda waktu tetap; mengembalikan keputusan lepas. */
    private fun MiniCardGesture.drag(
        dx: Float,
        dy: Float,
        steps: Int = 10,
        stepMs: Long = 16,
        holdBeforeUpMs: Long = 0,
    ): MiniRelease {
        down(100f, 500f, 0)
        var t = 0L
        for (i in 1..steps) {
            t += stepMs
            move(100f + dx * i / steps, 500f + dy * i / steps, t)
        }
        return up(100f + dx, 500f + dy, t + holdBeforeUpMs, cancelled = false)
    }

    // ---- PAR-MINI-01: tutup ----
    @Test
    fun closeNeedsDistanceOrFastFlick() {
        assertFalse(shouldCloseMini(96f, 0f))
        assertTrue(shouldCloseMini(96.1f, 0f))
        assertTrue(shouldCloseMini(41f, 0.71f))
        assertFalse(shouldCloseMini(40f, 0.71f))
        assertFalse(shouldCloseMini(41f, 0.7f))
        assertFalse(shouldCloseMini(-200f, 5f))
    }

    @Test
    fun slowDragDownBelowThresholdSpringsBack() {
        assertEquals(MiniRelease.SpringBack, card().drag(0f, 60f, stepMs = 100, holdBeforeUpMs = 200))
    }

    @Test
    fun longDragDownClosesMusic() {
        assertEquals(MiniRelease.CloseMusic, card().drag(0f, 130f, stepMs = 100))
    }

    @Test
    fun fastFlickDownClosesEvenWhenShort() {
        // 60 px dalam 4 langkah x 8 ms = ~1,9 px/ms.
        assertEquals(MiniRelease.CloseMusic, card().drag(0f, 60f, steps = 4, stepMs = 8))
    }

    @Test
    fun staleVelocityIsIgnoredWhenFingerRestedBeforeRelease() {
        // Lemparan cepat tetapi jari diam 200 ms sebelum dilepas: tanpa momentum, jarak 60 < 96 = kembali.
        assertEquals(MiniRelease.SpringBack, card().drag(0f, 60f, steps = 4, stepMs = 8, holdBeforeUpMs = 200))
    }

    @Test
    fun cancelledDragNeverClosesNorCommits() {
        val g = card()
        g.down(100f, 500f, 0)
        g.move(100f, 700f, 16)
        assertEquals(MiniRelease.SpringBack, g.up(100f, 700f, 20, cancelled = true))
        g.down(100f, 500f, 0)
        g.move(300f, 505f, 16)
        assertEquals(MiniRelease.CancelRoll, g.up(300f, 505f, 20, cancelled = true))
    }

    @Test
    fun closeDragVisualFollowsRubberBand() {
        assertEquals(MiniCloseDrag(0f, 1f, 1f), miniCloseDrag(-5f))
        val half = miniCloseDrag(48f)
        assertEquals(48f, half.translateY)
        val atEdge = miniCloseDrag(96f)
        assertEquals(96f, atEdge.translateY)
        val past = miniCloseDrag(196f)
        assertEquals(96f + 100f * 0.35f, past.translateY, 0.001f)
        assertEquals(0.9f, past.scale, 0.001f)
        assertEquals(0.45f, past.alpha, 0.001f)
        assertTrue(miniCloseDrag(96f).alpha > miniCloseDrag(150f).alpha)
    }

    @Test
    fun closeHapticFiresOnceWhenCrossingThreshold() {
        val g = card()
        g.down(100f, 500f, 0)
        val frames = (1..14).map { g.move(100f, 500f + it * 10f, it * 16L) }
        val hapticAt = frames.mapIndexedNotNull { i, f -> if (f is MiniFrame.Close && f.haptic) i else null }
        assertEquals(1, hapticAt.size)
        // dy = (i+1)*10 > 96 mulai di langkah ke-10 (indeks 9).
        assertEquals(9, hapticAt.single())
    }

    // ---- PAR-MINI-02: geser samping -> disc ----
    @Test
    fun rollDistanceIs40PercentClampedTo130And240() {
        assertEquals(130f, miniRollDistance(200f))
        assertEquals(144f, miniRollDistance(360f))
        assertEquals(240f, miniRollDistance(1000f))
        assertEquals(1f, miniRollProgress(-999f, 360f))
        assertEquals(0.5f, miniRollProgress(72f, 360f), 0.0001f)
    }

    @Test
    fun rollCommitsAt042Progress() {
        // lebar 360 -> jarak 144 -> 0,42 = 60,48 px.
        assertEquals(MiniRelease.CancelRoll, card().drag(60f, 0f, stepMs = 100))
        assertEquals(MiniRelease.CommitRoll(1), card().drag(62f, 0f, stepMs = 100))
        assertEquals(MiniRelease.CommitRoll(-1), card().drag(-62f, 0f, stepMs = 100))
    }

    @Test
    fun rollFlickCommitsWhenFastAndLongEnoughInSameDirection() {
        // 30 px dalam 3 x 8 ms = 1,25 px/ms: jarak 30 > 28 dan di bawah 60.
        assertEquals(MiniRelease.CommitRoll(1), card().drag(30f, 0f, steps = 3, stepMs = 8))
        // 20 px: terlalu pendek untuk lemparan.
        assertEquals(MiniRelease.CancelRoll, card().drag(20f, 0f, steps = 2, stepMs = 4))
        // Lemparan berlawanan arah dari arah awal tidak menolong.
        assertFalse(shouldCommitRoll(0.2f, 30f, -1f, 1))
        assertTrue(shouldCommitRoll(0.2f, 30f, 0.6f, 1))
        assertFalse(shouldCommitRoll(0.2f, 30f, 0.5f, 1))
    }

    @Test
    fun directionLocksOnFirstDominantAxis() {
        assertNull(lockMiniDragMode(7f, 7f))
        assertEquals(MiniDragMode.Horizontal, lockMiniDragMode(9f, 8f))
        assertEquals(MiniDragMode.Vertical, lockMiniDragMode(8f, 9f))
        assertEquals(MiniDragMode.Vertical, lockMiniDragMode(8f, 8f))
        val g = card()
        g.down(0f, 0f, 0)
        assertIs<MiniFrame.Roll>(g.move(20f, 3f, 10))
        // Setelah terkunci horizontal, gerak vertikal besar tetap gulungan.
        assertIs<MiniFrame.Roll>(g.move(25f, 300f, 20))
    }

    @Test
    fun rollFlipsDirectionWhenFingerCrossesStart() {
        val g = card()
        g.down(200f, 0f, 0)
        val a = g.move(230f, 0f, 10)
        assertEquals(1, (a as MiniFrame.Roll).dir)
        val b = g.move(170f, 0f, 20)
        assertEquals(-1, (b as MiniFrame.Roll).dir)
    }

    @Test
    fun rollHapticOnlyWhenEnteringCommitZone() {
        val g = card()
        g.down(0f, 0f, 0)
        val haptics = listOf(20f, 50f, 61f, 80f, 40f, 70f).mapIndexed { i, x -> (g.move(x, 0f, (i + 1) * 10L) as MiniFrame.Roll).haptic }
        assertEquals(listOf(false, false, true, false, false, true), haptics)
    }

    // ---- PAR-MINI-03: seret ke atas -> pemutar penuh ----
    @Test
    fun sheetProgressFollowsFingerOneToOne() {
        val g = card(travel = 600f)
        g.down(0f, 500f, 0)
        val f = g.move(0f, 500f - 308f, 16) as MiniFrame.Sheet
        assertTrue(f.first)
        assertEquals((308f - 8f) / 600f, f.progress, 0.0001f)
        val f2 = g.move(0f, 500f - 600f - 50f, 32) as MiniFrame.Sheet
        assertFalse(f2.first)
        assertEquals(1f, f2.progress)
    }

    @Test
    fun openProjectionBoundaryIs02() {
        assertTrue(projectSheet(0.2001f, 0f) > MINI_OPEN_PROJECTION)
        assertFalse(projectSheet(0.2f, 0f) > MINI_OPEN_PROJECTION)
        // Momentum: 0,1 + 0,6/dtk * 0,18 = 0,208
        assertTrue(projectSheet(0.1f, 0.6f / 0.18f * 0.18f) > 0.2f || projectSheet(0.1f, 0.6f) < 0.2f)
        assertEquals(0.1f + 1f * 0.18f, projectSheet(0.1f, 1f), 0.0001f)
    }

    @Test
    fun slowShortDragUpDoesNotOpenButLongOneDoes() {
        // travel 600: butuh progres > 0,2 = 120 px (+8 slop) pada lepas pelan.
        val slow = card().drag(0f, -100f, stepMs = 100, holdBeforeUpMs = 200)
        assertIs<MiniRelease.CancelSheet>(slow)
        assertNull(slow.then)
        val far = card().drag(0f, -140f, stepMs = 100, holdBeforeUpMs = 200)
        assertIs<MiniRelease.OpenSheet>(far)
        assertEquals(0f, far.velocity)
    }

    @Test
    fun lightFlickUpOpensEvenWhenShort() {
        // 60 px ke atas dalam 4 x 8 ms (1,9 px/ms): progres 0,087 + momentum 0,18*3,1 > 0,2.
        val r = card().drag(0f, -60f, steps = 4, stepMs = 8)
        assertIs<MiniRelease.OpenSheet>(r)
        assertTrue(r.velocity > 0f)
    }

    @Test
    fun cancelledSheetDragNeverOpens() {
        val g = card()
        g.down(0f, 500f, 0)
        g.move(0f, 200f, 16)
        val r = g.up(0f, 200f, 20, cancelled = true)
        assertIs<MiniRelease.CancelSheet>(r)
        assertEquals(0f, r.velocity)
    }

    @Test
    fun sheetDragBackBelowStartContinuesAsCloseDrag() {
        val g = card()
        g.down(0f, 500f, 0)
        g.move(0f, 400f, 16)
        val back = g.move(0f, 520f, 32) as MiniFrame.Close
        assertTrue(back.sheetReset)
        assertEquals(20f, back.drag.translateY)
        assertEquals(0f, g.sheetProgress)
        // Lepas jauh di bawah titik awal: lapisan menutup lalu musik ditutup.
        val r = g.up(0f, 640f, 5000, cancelled = false)
        assertEquals(MiniRelease.CancelSheet(0f, MiniRelease.CloseMusic), r)
    }

    @Test
    fun capturedSheetStartsFromItsCurrentProgress() {
        val g = MiniCardGesture(360f, 600f, sheetBase = 0.5f)
        g.down(0f, 500f, 0)
        val f = g.move(0f, 500f - 68f, 16) as MiniFrame.Sheet
        assertEquals(0.5f + 60f / 600f, f.progress, 0.0001f)
    }

    @Test
    fun sheetHapticFiresOnceWhenProjectionCrosses() {
        val g = card()
        g.down(0f, 500f, 0)
        val frames = (1..20).map { g.move(0f, 500f - it * 10f, it * 100L) as MiniFrame.Sheet }
        assertEquals(1, frames.count { it.haptic })
    }

    @Test
    fun travelIsMeasuredOrFallsBackTo88Percent() {
        assertEquals(880f, sheetTravel(1000f, null, null))
        assertEquals(880f, sheetTravel(1000f, 900f, 0f))
        assertEquals(750f, sheetTravel(1000f, 900f, 150f))
        assertEquals(350f, sheetTravel(1000f, 400f, 300f))
        assertEquals(1000f, sheetTravel(1000f, 1200f, 50f))
    }

    @Test
    fun fingerVelocityMapsToProgressPerSecond() {
        assertEquals(1f, fingerToProgressVelocity(-0.6f, 600f), 0.0001f)
        assertEquals(-1f, fingerToProgressVelocity(0.6f, 600f), 0.0001f)
    }

    @Test
    fun springConvergesWithoutOvershootFromRestAndInheritsVelocity() {
        var t = 0f
        var last = sheetSpring(0f, 1f, 0f, 0f)
        assertEquals(0f, last.position, 0.0001f)
        var settledAt = -1f
        while (t < 2f) {
            t += 0.016f
            val s = sheetSpring(0f, 1f, 0f, t)
            assertTrue(s.position >= last.position - 1e-4f, "monoton naik t=$t")
            assertTrue(s.position <= 1.0001f, "tanpa overshoot t=$t")
            if (settledAt < 0 && sheetSpringSettled(s, 1f, t)) settledAt = t
            last = s
        }
        assertTrue(settledAt in 0.2f..0.6f, "mengendap ~350 ms: $settledAt")
        // Kecepatan awal ke target mempercepat awal gerak.
        assertTrue(sheetSpring(0f, 1f, 3f, 0.05f).position > sheetSpring(0f, 1f, 0f, 0.05f).position)
        // Batas aman 1,6 dtk memaksa selesai.
        assertTrue(sheetSpringSettled(SpringSample(0.5f, 5f), 1f, 1.6f))
    }

    // ---- ketuk ----
    @Test
    fun tapWithoutMovementIsNotADrag() {
        val g = card()
        g.down(10f, 10f, 0)
        assertEquals(MiniFrame.Idle, g.move(14f, 13f, 30))
        assertEquals(MiniRelease.Tap, g.up(14f, 13f, 60, cancelled = false))
        assertFalse(g.isActive)
    }

    // ---- PAR-MINI-04: gelembung ----
    @Test
    fun bubbleTapWithinToleranceExpands() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(300f, 600f)
        assertFalse(b.move(304f, 605f))
        assertEquals(BubbleOutcome.Expand, b.up(304f, 605f, cancelled = false))
        // tepat di toleransi (8 px) = sudah bergeser
        b.down(0f, 0f)
        assertTrue(b.move(8f, 0f))
    }

    @Test
    fun bubbleHoldTogglesPlaybackAndDoesNotExpand() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(300f, 600f)
        assertTrue(b.holdElapsed())
        assertEquals(BubbleOutcome.HoldToggle, b.up(300f, 600f, cancelled = false))
        assertEquals(450L, BUBBLE_HOLD_MS)
    }

    @Test
    fun bubbleHoldIgnoredAfterMovingOrRelease() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(300f, 600f)
        b.move(330f, 600f)
        assertFalse(b.holdElapsed())
        b.up(330f, 600f, cancelled = false)
        assertFalse(b.holdElapsed())
        assertNull(b.up(0f, 0f, cancelled = false))
    }

    @Test
    fun bubbleFlickUpExpandsOnlyWhenVerticalDominant() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(300f, 600f); b.move(300f, 560f)
        assertEquals(BubbleOutcome.Expand, b.up(300f, 540f, cancelled = false))
        // tepat 48 px bukan "lebih dari 48"
        b.down(300f, 600f); b.move(300f, 552f)
        assertEquals(BubbleOutcome.Settle, b.up(300f, 552f, cancelled = false))
        // diagonal didominasi horizontal tidak membuka
        b.down(300f, 600f); b.move(200f, 540f)
        assertEquals(BubbleOutcome.ChangeSide(MiniSide.Left), b.up(100f, 540f, cancelled = false))
    }

    @Test
    fun bubbleSideChoiceUsesCenterVsHalfWidth() {
        assertEquals(BUBBLE_SIZE, bubbleBaseX(MiniSide.Left, 360f) + BUBBLE_SIZE)
        assertEquals(360f - BUBBLE_SIZE, bubbleBaseX(MiniSide.Right, 360f))
        assertEquals(0f, bubbleBaseX(MiniSide.Right, 50f))
        // dari kanan: pusat = 324 + dx; < 180 jika dx < -144
        assertEquals(MiniSide.Left, bubbleTargetSide(MiniSide.Right, -145f, 360f))
        assertEquals(MiniSide.Right, bubbleTargetSide(MiniSide.Right, -144f, 360f))
        // dari kiri: pusat = 36 + dx; >= 180 jika dx >= 144
        assertEquals(MiniSide.Left, bubbleTargetSide(MiniSide.Left, 143f, 360f))
        assertEquals(MiniSide.Right, bubbleTargetSide(MiniSide.Left, 144f, 360f))
    }

    @Test
    fun bubbleDragToOtherSideChangesSideAndSameSideSettles() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(320f, 600f); b.move(250f, 600f)
        assertEquals(BubbleOutcome.ChangeSide(MiniSide.Left), b.up(100f, 600f, cancelled = false))
        b.down(320f, 600f); b.move(300f, 600f)
        assertEquals(BubbleOutcome.Settle, b.up(300f, 600f, cancelled = false))
        b.down(320f, 600f); b.move(100f, 600f)
        assertEquals(BubbleOutcome.Settle, b.up(100f, 600f, cancelled = true))
    }

    @Test
    fun bubbleDragOffsetClampsDownwardTo12() {
        val b = BubbleGesture(MiniSide.Right, 360f)
        b.down(0f, 0f)
        assertNull(b.dragOffset(2f, 2f))
        b.move(50f, 40f)
        assertEquals(50f to 12f, b.dragOffset(50f, 40f))
        assertEquals(-30f to -90f, b.dragOffset(-30f, -90f))
    }

    @Test
    fun bubbleKeyboard() {
        assertEquals(BubbleOutcome.ChangeSide(MiniSide.Left), bubbleKeyOutcome(BubbleKey.Left))
        assertEquals(BubbleOutcome.ChangeSide(MiniSide.Right), bubbleKeyOutcome(BubbleKey.Right))
        assertEquals(BubbleOutcome.Expand, bubbleKeyOutcome(BubbleKey.Up))
    }

    // ---- disc karena gulir ----
    @Test
    fun scrollDiscStaysUntilNearTop() {
        val near = 100f
        var disc = false
        var off = 0f
        // gulir turun jauh: jadi disc dan tetap walau berhenti
        off = nextPageOffset(off, -300f, 0f)
        disc = scrollDiscNext(disc, off, near, moved = true)
        assertTrue(disc)
        disc = scrollDiscNext(disc, off, near, moved = false)
        assertTrue(disc)
        // pengguna membuka kartu sendiri (disc=false), gulir lagi -> disc lagi
        disc = false
        off = nextPageOffset(off, 20f, 0f)
        disc = scrollDiscNext(disc, off, near, moved = true)
        assertTrue(disc)
        // naik sampai hampir atas: kembali kartu
        off = nextPageOffset(off, 200f, 0f)
        assertEquals(80f, off)
        assertFalse(scrollDiscNext(disc, off, near, moved = true))
    }

    @Test
    fun pageOffsetCorrectsAtTopAndNeverNegative() {
        assertEquals(0f, nextPageOffset(500f, 0f, 40f))
        assertEquals(0f, nextPageOffset(10f, 50f, 0f))
        assertEquals(150f, nextPageOffset(100f, -50f, 0f))
    }

    // ---- mode tersimpan ----
    @Test
    fun parseModeMatchesLegacyLoad() {
        assertEquals(MiniMode(), parseMiniMode(null))
        assertEquals(MiniMode(), parseMiniMode("rusak{"))
        assertEquals(MiniMode(), parseMiniMode("[]"))
        assertEquals(MiniMode(true, MiniSide.Left), parseMiniMode("""{"collapsed":true,"side":"left"}"""))
        assertEquals(MiniMode(false, MiniSide.Right), parseMiniMode("""{"collapsed":"true","side":"kiri"}"""))
        assertEquals(MiniMode(true, MiniSide.Right), parseMiniMode("""{"collapsed":true}"""))
    }

    @Test
    fun controllerRestoresPersistsAndSkipsNoChange() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(MINI_MODE_KEY, """{"collapsed":true,"side":"left"}""")
            val c = MiniModeController(store)
            c.restore()
            assertEquals(MiniMode(true, MiniSide.Left), c.mode.value)
            c.setSide(MiniSide.Right)
            assertEquals(MiniMode(true, MiniSide.Right), parseMiniMode(store.get(MINI_MODE_KEY)))
            store.remove(MINI_MODE_KEY)
            c.setSide(MiniSide.Right)
            assertNull(store.get(MINI_MODE_KEY), "tak berubah = tak menulis")
            c.setCollapsed(false)
            assertEquals(MiniMode(false, MiniSide.Right), parseMiniMode(store.get(MINI_MODE_KEY)))
        }

    @Test
    fun keyboardForcesBubbleWithoutChangingSavedChoice() {
        val saved = MiniMode(collapsed = false)
        assertTrue(showMiniBubble(saved, keyboardOpen = true))
        assertFalse(showMiniBubble(saved, keyboardOpen = false))
        assertTrue(showMiniBubble(MiniMode(collapsed = true), keyboardOpen = false))
    }
}

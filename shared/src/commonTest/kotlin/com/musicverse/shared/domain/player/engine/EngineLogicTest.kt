package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import kotlin.test.Test
import kotlin.test.assertEquals

class EngineLogicTest {
    @Test
    fun errorCodesMapLikeLegacy() {
        assertEquals(PlayerErrorCode.Network, EngineLogic.mapErrorCode(2001))
        assertEquals(PlayerErrorCode.Network, EngineLogic.mapErrorCode(2000))
        assertEquals(PlayerErrorCode.Network, EngineLogic.mapErrorCode(2999))
        assertEquals(PlayerErrorCode.Decode, EngineLogic.mapErrorCode(3000))
        assertEquals(PlayerErrorCode.Decode, EngineLogic.mapErrorCode(4003))
        assertEquals(PlayerErrorCode.Decode, EngineLogic.mapErrorCode(5001))
        assertEquals(PlayerErrorCode.Decode, EngineLogic.mapErrorCode(5999))
        assertEquals(PlayerErrorCode.Unsupported, EngineLogic.mapErrorCode(3003))
        assertEquals(PlayerErrorCode.Unsupported, EngineLogic.mapErrorCode(4005))
        assertEquals(PlayerErrorCode.Unknown, EngineLogic.mapErrorCode(1000))
        assertEquals(PlayerErrorCode.Unknown, EngineLogic.mapErrorCode(1003))
        assertEquals(PlayerErrorCode.Unknown, EngineLogic.mapErrorCode(6000))
    }

    @Test
    fun httpRetryRules() {
        assertEquals(false, EngineLogic.isRetryableHttpStatus(403))
        assertEquals(false, EngineLogic.isRetryableHttpStatus(404))
        assertEquals(false, EngineLogic.isRetryableHttpStatus(410))
        assertEquals(true, EngineLogic.isRetryableHttpStatus(408))
        assertEquals(true, EngineLogic.isRetryableHttpStatus(429))
        assertEquals(true, EngineLogic.isRetryableHttpStatus(500))
        assertEquals(true, EngineLogic.isRetryableHttpStatus(503))
        assertEquals(true, EngineLogic.isRejectedStatus(401))
        assertEquals(true, EngineLogic.isRejectedStatus(410))
        assertEquals(false, EngineLogic.isRejectedStatus(429))
        assertEquals(false, EngineLogic.isRejectedStatus(500))
    }

    @Test
    fun resumePositionDistrustsBogusZero() {
        assertEquals(60_000L, EngineLogic.resumePositionMs(300, 60_000))
        assertEquals(300L, EngineLogic.resumePositionMs(300, 4_000))
        assertEquals(10_000L, EngineLogic.resumePositionMs(10_000, 60_000))
        assertEquals(0L, EngineLogic.resumePositionMs(-5, 0))
    }

    @Test
    fun domainKeyKeepsLastTwoLabels() {
        assertEquals("googlevideo.com", EngineLogic.domainKey("https://rr1---sn-abc.googlevideo.com/videoplayback?x=1"))
        assertEquals("localhost", EngineLogic.domainKey("http://localhost:8080/x"))
        assertEquals("b.c", EngineLogic.domainKey("http://u:p@a.b.c:99/x"))
        assertEquals("example.com", EngineLogic.domainKey("https://example.com"))
        assertEquals("", EngineLogic.domainKey("nonsense"))
        assertEquals("", EngineLogic.domainKey("https:///path"))
    }

    // ------------------------------------------------------------ tangga stall

    private val step = StallLadder.STEP_MS

    @Test
    fun ladderClimbsEveryTenSecondsOfContinuousBuffering() {
        val l = StallLadder()
        var t = 1_000L
        fun tick(
            pos: Long = 30_000,
            dur: Long? = 200_000,
        ) = l.onTick(t, true, pos, dur)

        assertEquals(StallAction.None, tick())
        t += step
        assertEquals(StallAction.None, tick()) // tepat 10 dtk belum cukup
        t += 1
        assertEquals(StallAction.Reopen, tick())
        t += step + 1
        assertEquals(StallAction.ProxyOrReopen, tick())
        t += step + 1
        assertEquals(StallAction.FailNetwork, tick())
        // setelah gagal, tangga mulai dari awal
        t += step + 1
        assertEquals(StallAction.Reopen, tick())
    }

    @Test
    fun leavingBufferingResetsTheLadder() {
        val l = StallLadder()
        l.onTick(1_000, true, 0, 200_000)
        assertEquals(StallAction.Reopen, l.onTick(11_001, true, 0, 200_000))
        assertEquals(StallAction.None, l.onTick(12_000, false, 0, 200_000))
        // buffering lagi: hitungan dari nol, bukan lanjut ke anak tangga 2
        assertEquals(StallAction.None, l.onTick(13_000, true, 0, 200_000))
        assertEquals(StallAction.Reopen, l.onTick(23_001, true, 0, 200_000))
    }

    @Test
    fun stallNearEndMeansEnded() {
        val l = StallLadder()
        l.onTick(1_000, true, 197_000, 200_000)
        assertEquals(StallAction.Ended, l.onTick(11_001, true, 197_000, 200_000))
        // tangga di-reset: tick berikutnya memulai hitungan baru
        assertEquals(StallAction.None, l.onTick(11_002, true, 197_000, 200_000))
    }

    @Test
    fun unknownDurationNeverCountsAsEnded() {
        val l = StallLadder()
        l.onTick(1_000, true, 500_000, null)
        assertEquals(StallAction.Reopen, l.onTick(11_001, true, 500_000, null))
    }

    // ------------------------------------------------------------ pengawas kemajuan

    @Test
    fun watchdogFlagsFlappingThatLadderMisses() {
        val w = ProgressWatchdog()
        assertEquals(StallAction.None, w.onTick(1_000, true, 30_000, 200_000))
        // 15 dtk berlalu, posisi hanya maju 2 dtk (berkedip buffering/ready): anak tangga 1.
        assertEquals(StallAction.Reopen, w.onTick(16_000, true, 32_000, 200_000))
        assertEquals(StallAction.ProxyOrReopen, w.onTick(31_000, true, 33_000, 200_000))
        assertEquals(StallAction.FailNetwork, w.onTick(46_000, true, 34_000, 200_000))
    }

    @Test
    fun watchdogHealthyWindowResetsAndPauseIsIgnored() {
        val w = ProgressWatchdog()
        w.onTick(1_000, true, 0, 200_000)
        assertEquals(StallAction.Reopen, w.onTick(16_000, true, 1_000, 200_000))
        // jendela sehat berikutnya menghapus anak tangga
        assertEquals(StallAction.None, w.onTick(31_000, true, 16_000, 200_000))
        assertEquals(StallAction.Reopen, w.onTick(46_000, true, 16_500, 200_000))
        // jeda pengguna: tidak dihitung
        assertEquals(StallAction.None, w.onTick(60_000, false, 16_500, 200_000))
        assertEquals(StallAction.None, w.onTick(61_000, true, 16_500, 200_000))
    }

    @Test
    fun watchdogSeekDoesNotCountAndStuckAtEndMeansEnded() {
        val w = ProgressWatchdog()
        w.onTick(1_000, true, 10_000, 200_000)
        assertEquals(StallAction.None, w.onTick(20_000, true, 150_000, 200_000)) // seek maju jauh
        assertEquals(StallAction.None, w.onTick(21_000, true, 197_000, 200_000)) // seek lagi
        assertEquals(StallAction.Ended, w.onTick(36_500, true, 197_100, 200_000))
    }
}

package com.musicverse.shared.share

import com.musicverse.shared.core.error.MvError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShareFailureTest {
    @Test
    fun jaringanTerputusDanWaktuHabisDibedakan() {
        assertEquals(ShareFailure.Offline, MvError.Network(timedOut = false).toShareFailure())
        assertEquals(ShareFailure.Timeout, MvError.Network(timedOut = true).toShareFailure())
    }

    @Test
    fun statusHttpDipilahPerPenyebab() {
        assertEquals(ShareFailure.ServerNotReady, MvError.BadResponse("http_404").toShareFailure())
        assertEquals(ShareFailure.KeyRejected, MvError.BadResponse("http_401").toShareFailure())
        assertEquals(ShareFailure.KeyRejected, MvError.BadResponse("http_403").toShareFailure())
        assertEquals(ShareFailure.ServerDown, MvError.BadResponse("http_500").toShareFailure())
        assertEquals(ShareFailure.ServerDown, MvError.BadResponse("http_503").toShareFailure())
        assertEquals(ShareFailure.Unknown, MvError.BadResponse("http_418").toShareFailure())
    }

    @Test
    fun jawabanTakTerbacaBukanGalatJaringan() {
        assertEquals(ShareFailure.BadReply, MvError.BadResponse("share_response").toShareFailure())
    }

    @Test
    fun statusHttpHanyaDariKodeHttp() {
        assertEquals(404, ShareErrors.httpStatusOf(MvError.BadResponse("http_404")))
        assertNull(ShareErrors.httpStatusOf(MvError.BadResponse("share_response")))
        assertNull(ShareErrors.httpStatusOf(MvError.BadResponse("rate_limited")))
        assertNull(ShareErrors.httpStatusOf(MvError.Network(timedOut = false)))
    }
}

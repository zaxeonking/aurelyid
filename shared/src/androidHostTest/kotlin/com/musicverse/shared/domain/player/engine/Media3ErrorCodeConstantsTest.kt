package com.musicverse.shared.domain.player.engine

import androidx.media3.common.PlaybackException
import com.musicverse.shared.core.error.PlayerErrorCode
import kotlin.test.Test
import kotlin.test.assertEquals

/** Mengunci angka di [EngineLogic] ke konstanta Media3 sungguhan (versi di `libs.versions.toml`). */
class Media3ErrorCodeConstantsTest {
    @Test
    fun hardCodedCodesMatchMedia3() {
        assertEquals(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, EngineLogic.ERROR_PARSING_CONTAINER_UNSUPPORTED)
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, EngineLogic.ERROR_DECODING_FORMAT_UNSUPPORTED)
    }

    @Test
    fun representativeMedia3CodesMapAsLegacy() {
        val m = EngineLogic::mapErrorCode
        assertEquals(PlayerErrorCode.Network, m(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(PlayerErrorCode.Network, m(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertEquals(PlayerErrorCode.Network, m(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals(PlayerErrorCode.Decode, m(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertEquals(PlayerErrorCode.Decode, m(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertEquals(PlayerErrorCode.Decode, m(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertEquals(PlayerErrorCode.Unsupported, m(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertEquals(PlayerErrorCode.Unknown, m(PlaybackException.ERROR_CODE_UNSPECIFIED))
        assertEquals(PlayerErrorCode.Unknown, m(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
    }
}

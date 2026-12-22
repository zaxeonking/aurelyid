package id.my.aurely.shared.domain.player.focus

import android.media.AudioManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AudioFocusConstantsTest {
    @Test
    fun focusCallbacksMapToFocusChanges() {
        assertEquals(FocusChange.Gain, focusChangeFromAndroid(AudioManager.AUDIOFOCUS_GAIN))
        assertEquals(FocusChange.Loss, focusChangeFromAndroid(AudioManager.AUDIOFOCUS_LOSS))
        assertEquals(FocusChange.LossTransient, focusChangeFromAndroid(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
        assertEquals(
            FocusChange.LossTransientCanDuck,
            focusChangeFromAndroid(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK),
        )
    }

    @Test
    fun codesThatAreNotFocusCallbacksAreIgnored() {
        assertNull(focusChangeFromAndroid(AudioManager.AUDIOFOCUS_NONE))
        assertNull(focusChangeFromAndroid(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT))
        assertNull(focusChangeFromAndroid(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK))
    }

    @Test
    fun platformConstantsHaveDocumentedValues() {
        assertEquals(1, AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(-1, AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(-2, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(-3, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(1, AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }
}

package id.my.aurely.app.playback

import android.content.Context
import android.os.PowerManager
import id.my.aurely.shared.domain.player.service.WakeLockPort

internal class PowerManagerWakeLockPort(
    context: Context,
) : WakeLockPort {
    private val lock: PowerManager.WakeLock? =
        (context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Aurely:playback")
            ?.also { it.setReferenceCounted(false) }

    override val isHeld: Boolean get() = lock?.isHeld == true

    override fun acquire(timeoutMs: Long) {
        lock?.acquire(timeoutMs)
    }

    override fun release() {
        val l = lock ?: return
        if (l.isHeld) l.release()
    }
}

package id.my.aurely.app.notify

import android.app.Notification
import android.os.Build

object LiveUpdate {
    const val MIN_SDK: Int = 36

    const val ENABLED: Boolean = false

    private val apiPresent: Boolean by lazy {
        try {
            Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            Notification.Builder::class.java.getMethod("setShortCriticalText", CharSequence::class.java)
            Class.forName("android.app.Notification\$ProgressStyle")
            true
        } catch (e: Throwable) {
            android.util.Log.w("LiveUpdate", "Live Update API unavailable; disabled", e)
            false
        }
    }

    val supported: Boolean get() = ENABLED && Build.VERSION.SDK_INT >= MIN_SDK && apiPresent

    fun applyProgress(
        builder: Notification.Builder,
        percent: Int?,
        chip: String?,
    ) {
        if (!supported || broken) return
        try {
            val style = Notification.ProgressStyle().setProgressSegments(listOf(Notification.ProgressStyle.Segment(100)))
            if (percent == null) style.setProgressIndeterminate(true) else style.setProgress(percent.coerceIn(0, 100))
            builder.setStyle(style)
            builder.setRequestPromotedOngoing(true)
            if (!chip.isNullOrEmpty()) builder.setShortCriticalText(chip)
        } catch (e: Throwable) {
            broken = true
            android.util.Log.w("LiveUpdate", "Live Update unsupported; disabled", e)
        }
    }

    @Volatile private var broken: Boolean = false

    fun markBroken() {
        broken = true
    }

    val usable: Boolean get() = supported && !broken
}

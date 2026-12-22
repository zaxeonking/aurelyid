package id.my.aurely.shared.update

object UpdateNotifyPolicy {
    const val INTERVAL_HOURS: Long = 6

    const val FLEX_MINUTES: Long = 60

    const val INITIAL_DELAY_MINUTES: Long = 15

    fun shouldNotify(
        installed: String?,
        latest: String,
        lastNotified: String?,
    ): Boolean {
        if (installed == null) return false
        val diff = compareVersions(latest, installed) ?: return false
        if (diff <= 0) return false
        if (lastNotified != null && compareVersions(latest, lastNotified) == 0) return false
        return true
    }

    fun isObsolete(
        installed: String?,
        lastNotified: String?,
    ): Boolean {
        if (installed == null || lastNotified == null) return false
        val diff = compareVersions(installed, lastNotified) ?: return false
        return diff >= 0
    }
}

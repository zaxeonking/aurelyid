package id.my.aurely.app

import android.content.Context

/** Saklar di halaman Tentang. Bawaannya nyala. */
internal object AlertPrefs {
    private const val PREFS = "aurely_alerts"
    private const val KEY_UPDATE = "update_notif"
    private const val KEY_CRASH = "crash_report"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun updateNotif(context: Context): Boolean = prefs(context).getBoolean(KEY_UPDATE, true)

    fun setUpdateNotif(
        context: Context,
        on: Boolean,
    ) = prefs(context).edit().putBoolean(KEY_UPDATE, on).apply()

    fun crashReport(context: Context): Boolean = prefs(context).getBoolean(KEY_CRASH, true)

    fun setCrashReport(
        context: Context,
        on: Boolean,
    ) = prefs(context).edit().putBoolean(KEY_CRASH, on).apply()
}

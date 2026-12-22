package id.my.aurely.app.appearance

import android.app.AlarmManager
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import id.my.aurely.app.MainActivity
import id.my.aurely.shared.theme.ICON_DEFAULT_ID
import id.my.aurely.shared.theme.LauncherIconIds

class LauncherIcons(context: Context) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    fun current(): String = AppearancePrefs.of(context).getString(AppearancePrefs.ICON, null) ?: ICON_DEFAULT_ID

    fun schedule(id: String) {
        if (id !in LauncherIconIds) return
        val prefs = AppearancePrefs.of(context).edit()
        if (id == current()) prefs.remove(AppearancePrefs.ICON_PENDING) else prefs.putString(AppearancePrefs.ICON_PENDING, id)
        prefs.apply()
    }

    fun applyPending(playing: Boolean) {
        if (playing) return
        val prefs = AppearancePrefs.of(context)
        val id = prefs.getString(AppearancePrefs.ICON_PENDING, null) ?: return
        prefs.edit().remove(AppearancePrefs.ICON_PENDING).apply()
        apply(id)
    }

    fun apply(id: String): Boolean {
        if (id !in LauncherIconIds || id == current()) return false
        val visible = MainActivity.resumed
        val alarm = visible && scheduleRelaunch(id)
        val helper = visible && startRelaunchHelper(id)
        val switch = Runnable { switchAlias(id, cancelAlarmOnFail = alarm) }
        if (helper) main.postDelayed(switch, ALIAS_DELAY_MS) else switch.run()
        return true
    }

    private fun alias(id: String) = ComponentName(context, "$ALIAS_PREFIX$id")

    private fun switchAlias(
        id: String,
        cancelAlarmOnFail: Boolean,
    ) {
        val pm = context.packageManager
        try {
            pm.setComponentEnabledSetting(alias(id), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (other in LauncherIconIds) {
                if (other == id) continue
                pm.setComponentEnabledSetting(alias(other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            AppearancePrefs.of(context).edit().putString(AppearancePrefs.ICON, id).apply()
        } catch (_: RuntimeException) {
            if (cancelAlarmOnFail) cancelRelaunch(id)
        }
    }

    private fun startRelaunchHelper(id: String): Boolean =
        try {
            context.startActivity(
                Intent()
                    .setComponent(ComponentName(context, RelaunchActivity::class.java))
                    .putExtra(RelaunchActivity.EXTRA_ICON, id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
            )
            true
        } catch (_: RuntimeException) {
            false
        }

    private fun relaunchIntent(id: String): PendingIntent {
        val intent =
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(alias(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val options =
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else {
                null
            }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            options,
        )
    }

    private fun scheduleRelaunch(id: String): Boolean =
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (am == null) {
                false
            } else {
                val at = System.currentTimeMillis() + RELAUNCH_DELAY_MS
                val pi = relaunchIntent(id)
                try {
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
                } catch (_: RuntimeException) {
                    val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
                    if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
                true
            }
        } catch (_: RuntimeException) {
            false
        }

    private fun cancelRelaunch(id: String) {
        try {
            (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(relaunchIntent(id))
        } catch (_: RuntimeException) {
        }
    }

    companion object {
        const val ALIAS_PREFIX = "id.my.aurely.app.MvIcon_"
        private const val REQUEST_CODE = 5151
        private const val RELAUNCH_DELAY_MS = 600L
        private const val ALIAS_DELAY_MS = 250L
    }
}

package com.musicverse.app.appearance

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
import com.musicverse.app.MainActivity
import com.musicverse.shared.theme.ICON_DEFAULT_ID
import com.musicverse.shared.theme.LauncherIconIds

/**
 * Ikon peluncur ikut tema (legacy `MusicVerseNativePlugin.setAppearance`/`applyLauncherIcon`).
 *
 * Pintu LAUNCHER dipindah dari `MainActivity` ke satu `<activity-alias>` per tema (`MvIcon_<id>`, manifest). Tepat satu
 * alias menyala; mengganti ikon = menyalakan alias baru lalu mematikan sisanya (`DONT_KILL_APP`). Sebagian peluncur/ROM
 * tetap menutup aplikasi saat pintunya berganti, jadi bila aplikasi sedang dilihat, [RelaunchActivity] (proses
 * `:relaunch`) menutupi layar lalu membuka aplikasi lagi lewat ikon baru, dengan alarm sebagai cadangan.
 *
 * Beda dari legacy (disengaja): ikon tersimpan yang kosong dianggap [ICON_DEFAULT_ID] (alias bawaan manifest). Legacy
 * menganggapnya "belum sama" sehingga pada peluncuran pertama (tema belum pernah memicu apa pun) aplikasi membuka
 * dirinya ulang demi mengganti ikon bawaan menjadi ikon bawaan.
 */
class LauncherIcons(context: Context) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** Id ikon yang menyala menurut catatan terakhir; belum ada catatan = ikon bawaan. */
    fun current(): String = AppearancePrefs.of(context).getString(AppearancePrefs.ICON, null) ?: ICON_DEFAULT_ID

    /**
     * Catat ikon yang diinginkan tema, TANPA mengganti alias sekarang. Mengganti pintu peluncur membuat sebagian ROM
     * menutup aplikasi di depan mata pengguna (dan pembuka-ulang tidak selalu selamat). Jadi penggantian ditunda
     * sampai aplikasi meninggalkan layar ([applyPending], dipanggil `MainActivity.onStop`): saat itu penutupan
     * tidak terlihat, dan pembukaan berikutnya langsung memakai ikon baru.
     */
    fun schedule(id: String) {
        if (id !in LauncherIconIds) return
        val prefs = AppearancePrefs.of(context).edit()
        if (id == current()) prefs.remove(AppearancePrefs.ICON_PENDING) else prefs.putString(AppearancePrefs.ICON_PENDING, id)
        prefs.apply()
    }

    /**
     * Pasang ikon yang tertunda. Dilewati bila musik sedang jalan ([playing]): ROM yang mematikan proses saat alias
     * berganti akan menghentikan pemutaran; ditunda ke keluar aplikasi berikutnya.
     */
    fun applyPending(playing: Boolean) {
        if (playing) return
        val prefs = AppearancePrefs.of(context)
        val id = prefs.getString(AppearancePrefs.ICON_PENDING, null) ?: return
        prefs.edit().remove(AppearancePrefs.ICON_PENDING).apply()
        apply(id)
    }

    /**
     * True bila pergantian dimulai. Id tak dikenal (termasuk `verse`: tanpa ikon, K3/D25-6) atau yang sudah aktif diabaikan,
     * jadi ikon tetap dan peluncur tidak dipicu memuat ulang.
     */
    fun apply(id: String): Boolean {
        if (id !in LauncherIconIds || id == current()) return false
        // Alarm dipasang SEBELUM alias diganti supaya tetap hidup bila proses ditutup; hanya bila aplikasi dilihat.
        val visible = MainActivity.resumed
        val alarm = visible && scheduleRelaunch(id)
        // Pembuka-ulang utama: activity berproses sendiri, dibuka SEKARANG selagi aplikasi masih di depan (diizinkan).
        val helper = visible && startRelaunchHelper(id)
        val switch = Runnable { switchAlias(id, cancelAlarmOnFail = alarm) }
        // Alias baru dinyalakan sesaat sesudahnya supaya activity pembuka-ulang sudah tampil lebih dulu.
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
            // Nyalakan yang baru lebih dulu, baru matikan sisanya: selalu ada tepat satu pintu peluncur yang aktif.
            pm.setComponentEnabledSetting(alias(id), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (other in LauncherIconIds) {
                if (other == id) continue
                pm.setComponentEnabledSetting(alias(other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            AppearancePrefs.of(context).edit().putString(AppearancePrefs.ICON, id).apply()
        } catch (_: RuntimeException) {
            // Alias belum ada (manifest lama) atau peluncur menolak: ikon tetap seperti semula.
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
        // Android 14+: izinkan PendingIntent ini membuka activity dari latar belakang (dibuat saat aplikasi masih di depan).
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

    /** False bila alarm gagal dijadwalkan. */
    private fun scheduleRelaunch(id: String): Boolean =
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (am == null) {
                false
            } else {
                val at = System.currentTimeMillis() + RELAUNCH_DELAY_MS
                val pi = relaunchIntent(id)
                // setAlarmClock: tepat waktu, tidak ditunda Doze, tanpa izin alarm tepat. Alarm biasa hanya cadangan.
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
        /** Nama kelas alias di manifest (`.MvIcon_<id>` relatif terhadap namespace `com.musicverse.app`). */
        const val ALIAS_PREFIX = "com.musicverse.app.MvIcon_"
        private const val REQUEST_CODE = 5151
        private const val RELAUNCH_DELAY_MS = 600L
        private const val ALIAS_DELAY_MS = 250L
    }
}

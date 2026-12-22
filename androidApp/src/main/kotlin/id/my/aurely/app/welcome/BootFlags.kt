package id.my.aurely.app.welcome

import android.content.Context

internal object BootFlags {
    private const val PREFS = "aurely_boot"
    private const val KEY_PREPARED_VERSION = "prepared_version"

    @Suppress("DEPRECATION")
    fun installedVersionCode(context: Context): String =
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toString() else info.versionCode.toString()
        }.getOrDefault("0")

    fun needsPreparation(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PREPARED_VERSION, null) !=
            installedVersionCode(context)

    fun markPrepared(
        context: Context,
        version: String,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PREPARED_VERSION, version).apply()
    }
}

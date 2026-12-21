package com.musicverse.app.welcome

import android.content.Context

/**
 * Penanda "persiapan pertama sudah dilakukan untuk versi ini" yang bisa dibaca SINKRON (SharedPreferences kecil), tanpa
 * membuka database. Dibutuhkan sejak `Application.onCreate` dan komposisi pertama: pemasangan baru / habis pembaruan
 * tidak boleh membebani splash, jadi keputusan "tunda semua kerjaan berat sampai splash selesai" harus diambil
 * sebelum database disentuh.
 *
 * Menggantikan kunci `musicverse:prepared-version:v1` di `KeyValueStore`: pengguna lama melihat spinner persiapan
 * sekali lagi (pembaruan ke versi ini memang perlu persiapan), sesudahnya langsung masuk.
 */
internal object BootFlags {
    private const val PREFS = "musicverse_boot"
    private const val KEY_PREPARED_VERSION = "prepared_version"

    /** versionCode terpasang sebagai teks ("0" bila tak terbaca: maka persiapan tampil tiap buka, bukan terlewat). */
    @Suppress("DEPRECATION")
    fun installedVersionCode(context: Context): String =
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toString() else info.versionCode.toString()
        }.getOrDefault("0")

    /** true = pemasangan baru atau versi beda dari yang terakhir disiapkan. */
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

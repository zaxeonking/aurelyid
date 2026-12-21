package com.musicverse.shared.boost

import kotlin.math.roundToInt

/**
 * Volume boost: penguatan tambahan di atas volume sistem (efek `LoudnessEnhancer` di Android). Logika MURNI, tanpa
 * Android. Disimpan sebagai bilangan bulat dB (0 = mati) di kunci [BOOST_KEY].
 */
const val BOOST_KEY: String = "musicverse:boost:v1"

/** Batas atas penguatan (dB). Lebih dari ini hampir selalu pecah/clipping. */
const val BOOST_MAX_DB: Int = 12

/** Mulai dari nilai ini pengguna diberi peringatan bahwa suara bisa pecah dan merusak speaker/pendengaran. */
const val BOOST_HIGH_DB: Int = 8

fun clampBoostDb(db: Int): Int = db.coerceIn(0, BOOST_MAX_DB)

/** Target gain `LoudnessEnhancer` dalam millibel (1 dB = 100 mB). */
fun boostGainMb(db: Int): Int = clampBoostDb(db) * 100

/** Nilai tersimpan -> dB. Bukan angka / kosong = 0; desimal dibulatkan; dijepit 0..[BOOST_MAX_DB]. */
fun readBoostDb(raw: String?): Int {
    val v = raw?.trim()?.toDoubleOrNull() ?: return 0
    if (!v.isFinite()) return 0
    return clampBoostDb(v.roundToInt())
}

fun boostText(db: Int): String = clampBoostDb(db).toString()

/** Posisi penggeser 0..1 -> dB utuh (dibulatkan ke langkah 1 dB). */
fun boostDbFromFraction(fraction: Float): Int = clampBoostDb((fraction.coerceIn(0f, 1f) * BOOST_MAX_DB).roundToInt())

fun boostFractionOf(db: Int): Float = clampBoostDb(db).toFloat() / BOOST_MAX_DB

fun isHighBoost(db: Int): Boolean = db >= BOOST_HIGH_DB

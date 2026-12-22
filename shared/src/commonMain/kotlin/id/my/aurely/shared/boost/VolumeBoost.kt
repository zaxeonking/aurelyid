package id.my.aurely.shared.boost

import kotlin.math.roundToInt

const val BOOST_KEY: String = "aurely:boost:v1"

const val BOOST_MAX_DB: Int = 12

const val BOOST_HIGH_DB: Int = 8

fun clampBoostDb(db: Int): Int = db.coerceIn(0, BOOST_MAX_DB)

fun boostGainMb(db: Int): Int = clampBoostDb(db) * 100

fun readBoostDb(raw: String?): Int {
    val v = raw?.trim()?.toDoubleOrNull() ?: return 0
    if (!v.isFinite()) return 0
    return clampBoostDb(v.roundToInt())
}

fun boostText(db: Int): String = clampBoostDb(db).toString()

fun boostDbFromFraction(fraction: Float): Int = clampBoostDb((fraction.coerceIn(0f, 1f) * BOOST_MAX_DB).roundToInt())

fun boostFractionOf(db: Int): Float = clampBoostDb(db).toFloat() / BOOST_MAX_DB

fun isHighBoost(db: Int): Boolean = db >= BOOST_HIGH_DB

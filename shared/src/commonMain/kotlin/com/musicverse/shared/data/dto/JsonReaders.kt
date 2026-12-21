package com.musicverse.shared.data.dto

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Pembaca JSON defensif. Meniru gaya legacy (`isRecord`, `typeof x === 'string'`): tipe yang salah menjadi
 * nilai bawaan, bukan galat. Karena itu DTO TIDAK memakai `@Serializable` bertipe kaku (lihat `08` §3).
 */
internal fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

/** String hanya bila elemen benar-benar string JSON (angka/boolean/null -> null). */
internal fun JsonElement?.stringOrNull(): String? {
    val p = this as? JsonPrimitive ?: return null
    return if (p is JsonNull || !p.isString) null else p.content
}

internal fun JsonElement?.text(): String = stringOrNull() ?: ""

/** Padanan `timestamp()` legacy: angka hingga, > 0; selain itu 0. */
internal fun JsonElement?.timestamp(): Long {
    val p = this as? JsonPrimitive ?: return 0L
    if (p is JsonNull || p.isString) return 0L
    val d = p.doubleOrNull ?: return 0L
    return if (d.isNaN() || d.isInfinite() || d <= 0.0) 0L else d.toLong()
}

/** JSON `true` sungguhan; string "true" dan angka 1 tidak dihitung (legacy memakai `=== true`). */
internal fun JsonElement?.isJsonTrue(): Boolean {
    val p = this as? JsonPrimitive ?: return false
    return !p.isString && p.booleanOrNull == true
}

/** Angka JSON sebagai Double (padanan `typeof x === 'number'`); string, boolean, null -> null. */
internal fun JsonElement?.numberOrNull(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull || p.isString) return null
    return p.doubleOrNull
}

/** Padanan "truthy" JavaScript: null/false/0/"" tidak; objek dan array (juga kosong) ya. */
internal fun JsonElement?.isJsTruthy(): Boolean {
    if (this == null || this is JsonNull) return false
    if (this !is JsonPrimitive) return true
    if (isString) return content.isNotEmpty()
    booleanOrNull?.let { return it }
    val d = doubleOrNull ?: return false
    return d != 0.0 && !d.isNaN()
}

/** `String(x)` JS untuk bilangan bulat aman; selain itu perwakilan Kotlin (beda mungkin ada di luar ±1e15). */
private fun jsNumberText(d: Double): String =
    if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()

/**
 * Teks ID bila elemen angka atau string (`String(row.id)`); selain itu null. Dipakai di tempat legacy memakai `??`,
 * jadi angka 0 dan string kosong TETAP menjadi ID ("0", "").
 */
internal fun JsonElement?.idTextOrNull(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    if (p.isString) return p.content
    val d = p.doubleOrNull ?: return null
    return if (d.isNaN() || d.isInfinite()) null else jsNumberText(d)
}

/** Seperti [idTextOrNull] tetapi null bila elemen "falsy" JS (legacy: `if (!row.id) continue`). */
internal fun JsonElement?.truthyIdOrNull(): String? = if (isJsTruthy()) idTextOrNull() else null

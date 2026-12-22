package id.my.aurely.shared.data.dto

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

internal fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

internal fun JsonElement?.stringOrNull(): String? {
    val p = this as? JsonPrimitive ?: return null
    return if (p is JsonNull || !p.isString) null else p.content
}

internal fun JsonElement?.text(): String = stringOrNull() ?: ""

internal fun JsonElement?.timestamp(): Long {
    val p = this as? JsonPrimitive ?: return 0L
    if (p is JsonNull || p.isString) return 0L
    val d = p.doubleOrNull ?: return 0L
    return if (d.isNaN() || d.isInfinite() || d <= 0.0) 0L else d.toLong()
}

internal fun JsonElement?.isJsonTrue(): Boolean {
    val p = this as? JsonPrimitive ?: return false
    return !p.isString && p.booleanOrNull == true
}

internal fun JsonElement?.numberOrNull(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull || p.isString) return null
    return p.doubleOrNull
}

internal fun JsonElement?.isJsTruthy(): Boolean {
    if (this == null || this is JsonNull) return false
    if (this !is JsonPrimitive) return true
    if (isString) return content.isNotEmpty()
    booleanOrNull?.let { return it }
    val d = doubleOrNull ?: return false
    return d != 0.0 && !d.isNaN()
}

private fun jsNumberText(d: Double): String =
    if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()

internal fun JsonElement?.idTextOrNull(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    if (p.isString) return p.content
    val d = p.doubleOrNull ?: return null
    return if (d.isNaN() || d.isInfinite()) null else jsNumberText(d)
}

internal fun JsonElement?.truthyIdOrNull(): String? = if (isJsTruthy()) idTextOrNull() else null

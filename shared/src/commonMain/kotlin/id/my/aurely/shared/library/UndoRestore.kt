package id.my.aurely.shared.library

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome

data class RestoreResult(
    val restored: Int,
    val failed: Int,
    val firstError: MvError?,
) {
    val complete: Boolean get() = failed == 0 && restored > 0

    operator fun plus(other: RestoreResult): RestoreResult =
        RestoreResult(restored + other.restored, failed + other.failed, firstError ?: other.firstError)
}

suspend fun <T> restoreDeleted(
    items: List<T>,
    restore: suspend (T) -> AppResult<*>,
): RestoreResult {
    var restored = 0
    var failed = 0
    var firstError: MvError? = null
    for (item in items.asReversed()) {
        when (val r = restore(item)) {
            is Outcome.Ok -> restored++
            is Outcome.Err -> {
                failed++
                if (firstError == null) firstError = r.error
            }
        }
    }
    return RestoreResult(restored, failed, firstError)
}

fun restoreNotice(
    names: List<String>,
    result: RestoreResult,
): LibraryNotice =
    when {
        result.complete && names.size == 1 -> LibraryNotice.PlaylistRestored(names[0])
        result.complete -> LibraryNotice.PlaylistsRestored(result.restored)
        names.size == 1 -> result.firstError?.let(::noticeForError) ?: LibraryNotice.Generic
        else -> LibraryNotice.RestoreIncomplete
    }

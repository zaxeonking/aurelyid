package id.my.aurely.shared.library

import id.my.aurely.shared.core.error.StorageHealth

fun <K> SelectionState<K>.swipeSelect(
    key: K,
    locked: Boolean,
): SelectionState<K> {
    if (locked) return this
    val next = enter().toggle(key)
    return if (next.count == 0) next.exit() else next
}

fun <K> SelectionState<K>.tapSelect(
    key: K,
    locked: Boolean,
): SelectionState<K> = if (active) swipeSelect(key, locked) else this

fun playlistSwipeHint(
    selecting: Boolean,
    selected: Boolean,
    locked: Boolean,
): SwipeHint =
    when {
        locked -> SwipeHint.Builtin
        selecting && selected -> SwipeHint.Unselect
        else -> SwipeHint.Select
    }

fun mergeStorageHealth(
    a: StorageHealth,
    b: StorageHealth,
): StorageHealth =
    when {
        a == StorageHealth.Unavailable || b == StorageHealth.Unavailable -> StorageHealth.Unavailable
        a == StorageHealth.Recovered || b == StorageHealth.Recovered -> StorageHealth.Recovered
        else -> StorageHealth.Ok
    }

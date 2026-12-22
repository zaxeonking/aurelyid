package id.my.aurely.shared.library

data class SelectionState<K>(
    val active: Boolean = false,
    val selected: Set<K> = emptySet(),
) {
    val count: Int get() = selected.size

    fun isSelected(key: K): Boolean = key in selected

    fun enter(): SelectionState<K> = if (active) this else copy(active = true)

    fun exit(): SelectionState<K> = SelectionState()

    fun longPress(key: K): SelectionState<K> = SelectionState(true, selected + key)

    fun toggle(key: K): SelectionState<K> =
        when {
            !active -> this
            key in selected -> copy(selected = selected - key)
            else -> copy(selected = selected + key)
        }

    fun swipeToggle(key: K): SelectionState<K> = toggle(key)

    fun selectAll(keys: Collection<K>): SelectionState<K> = SelectionState(true, LinkedHashSet(keys))

    fun retain(existing: Collection<K>): SelectionState<K> {
        val keep = existing.toSet()
        val next = selected.filterTo(LinkedHashSet()) { it in keep }
        return if (next.size == selected.size) this else copy(selected = next)
    }
}

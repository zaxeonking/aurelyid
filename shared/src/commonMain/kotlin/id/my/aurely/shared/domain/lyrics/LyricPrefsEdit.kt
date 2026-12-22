package id.my.aurely.shared.domain.lyrics

object LyricPrefsEdit {
    val Default = LyricProviderPrefs()

    val AppDefault = LyricProviderPrefs(bestMatch = true)

    fun move(
        prefs: LyricProviderPrefs,
        index: Int,
        delta: Int,
    ): LyricProviderPrefs {
        val to = index + delta
        if (index !in prefs.order.indices || to !in prefs.order.indices) return prefs
        val order = prefs.order.toMutableList()
        val item = order.removeAt(index)
        order.add(to, item)
        return prefs.copy(order = order)
    }

    fun toggle(
        prefs: LyricProviderPrefs,
        id: WordProviderId,
    ): LyricProviderPrefs =
        prefs.copy(disabled = if (id in prefs.disabled) prefs.disabled - id else prefs.disabled + id)

    fun isDefault(prefs: LyricProviderPrefs): Boolean =
        prefs.priority == Default.priority &&
            prefs.wordSync == Default.wordSync &&
            prefs.disabled.isEmpty() &&
            prefs.order == Default.order &&
            prefs.bestMatch == Default.bestMatch &&
            prefs.wordFirst == Default.wordFirst &&
            prefs.sourceOrder == Default.sourceOrder &&
            prefs.legacyDisabled.isEmpty()

    fun isAppDefault(prefs: LyricProviderPrefs): Boolean = isDefault(prefs.copy(bestMatch = Default.bestMatch)) && prefs.bestMatch

    fun setBestMatch(
        prefs: LyricProviderPrefs,
        on: Boolean,
    ): LyricProviderPrefs = prefs.copy(bestMatch = on)

    fun setWordFirst(
        prefs: LyricProviderPrefs,
        on: Boolean,
    ): LyricProviderPrefs = prefs.copy(wordFirst = on)

    fun moveSource(
        prefs: LyricProviderPrefs,
        index: Int,
        delta: Int,
    ): LyricProviderPrefs {
        val list = LyricSourceOrder.normalize(prefs.sourceOrder)
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return prefs
        val next = list.toMutableList()
        val item = next.removeAt(index)
        next.add(to, item)
        return prefs.copy(sourceOrder = next, order = next.mapNotNull { LyricSourceOrder.wordProviderOf(it) })
    }

    fun toggleSource(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): LyricProviderPrefs {
        val word = LyricSourceOrder.wordProviderOf(origin)
        if (word != null) return toggle(prefs, word)
        return prefs.copy(
            legacyDisabled = if (origin in prefs.legacyDisabled) prefs.legacyDisabled - origin else prefs.legacyDisabled + origin,
        )
    }

    fun isSourceOff(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): Boolean = origin !in prefs.activeSources()

    fun sourceRank(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): Int? = prefs.activeSources().indexOf(origin).takeIf { it >= 0 }?.plus(1)

    fun attemptNumber(
        prefs: LyricProviderPrefs,
        id: WordProviderId,
    ): Int? {
        if (id in prefs.disabled) return null
        return prefs.order.filter { it !in prefs.disabled }.indexOf(id).takeIf { it >= 0 }?.plus(1)
    }
}

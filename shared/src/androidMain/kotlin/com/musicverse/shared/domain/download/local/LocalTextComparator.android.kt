package com.musicverse.shared.domain.download.local

import android.icu.text.RuleBasedCollator
import android.os.Build
import java.text.Collator
import java.util.Locale

/**
 * Pembanding urutan folder Lokal: padanan `Intl.Collator('id', { sensitivity: 'base', numeric: true })` legacy
 * (huruf besar/kecil dan aksen diabaikan, angka diurutkan secara numerik: "2" sebelum "10").
 * Android 7+ memakai ICU (`numericCollation`). Android 6 (API 23) hanya punya `java.text.Collator`, TANPA urutan
 * numerik
 * **[I]**: "10" mendahului "2" di sana.
 */
fun localTextComparator(): Comparator<String> {
    val locale = Locale.forLanguageTag("id")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        val collator = android.icu.text.Collator.getInstance(locale)
        collator.strength = android.icu.text.Collator.PRIMARY
        (collator as? RuleBasedCollator)?.numericCollation = true
        return Comparator { a, b -> collator.compare(a, b) }
    }
    val collator = Collator.getInstance(locale)
    collator.strength = Collator.PRIMARY
    return Comparator { a, b -> collator.compare(a, b) }
}

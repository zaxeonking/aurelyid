package id.my.aurely.shared.domain.download.local

import android.icu.text.RuleBasedCollator
import android.os.Build
import java.text.Collator
import java.util.Locale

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

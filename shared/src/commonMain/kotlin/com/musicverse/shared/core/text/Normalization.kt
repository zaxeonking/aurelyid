package com.musicverse.shared.core.text

/**
 * Dekomposisi kanonik Unicode (NFD). `commonMain` Kotlin tidak punya normalizer, jadi tiap platform menyediakan
 * sendiri: Android memakai `java.text.Normalizer` (`Normalization.android.kt`); iOS kelak
 * `decomposedStringWithCanonicalMapping`.
 */
internal expect fun decomposeCanonical(text: String): String

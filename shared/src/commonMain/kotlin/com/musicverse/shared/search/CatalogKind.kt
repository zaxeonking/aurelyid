package com.musicverse.shared.search

/** Bagian hasil di luar lagu; [params] = filter pencarian YouTube Music. */
enum class CatalogKind(val params: String) {
    Video("EgWKAQIQAWoMEA4QChADEAQQCRAF"),
    Album("EgWKAQIYAWoMEA4QChADEAQQCRAF"),
    Artist("EgWKAQIgAWoMEA4QChADEAQQCRAF"),
}

data class CatalogItem(val id: String, val title: String, val subtitle: String, val cover: String?)

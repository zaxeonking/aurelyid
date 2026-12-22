package id.my.aurely.shared.search

enum class CatalogKind(val params: String) {
    Video("EgWKAQIQAWoMEA4QChADEAQQCRAF"),
    Album("EgWKAQIYAWoMEA4QChADEAQQCRAF"),
    Artist("EgWKAQIgAWoMEA4QChADEAQQCRAF"),
}

data class CatalogItem(val id: String, val title: String, val subtitle: String, val cover: String?)

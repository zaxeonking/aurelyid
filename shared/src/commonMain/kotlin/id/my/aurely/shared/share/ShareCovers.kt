package id.my.aurely.shared.share

fun fanCovers(
    urls: List<String?>,
    max: Int = 3,
): List<String> {
    val unique =
        urls
            .mapNotNull { u -> u?.trim()?.takeIf { it.startsWith("https://") } }
            .distinct()
            .take(max)
    if (unique.isEmpty()) return unique
    return List(max) { unique[it % unique.size] }
}

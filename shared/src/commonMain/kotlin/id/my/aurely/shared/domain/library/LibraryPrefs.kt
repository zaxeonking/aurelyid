package id.my.aurely.shared.domain.library

enum class LibraryView(
    val storedName: String,
) {
    Grid("grid"),
    List("list"),
}

enum class LibrarySort(
    val storedName: String,
) {
    Recent("recent"),
    Name("name"),
}

data class LibraryPrefs(
    val view: LibraryView = LibraryView.Grid,
    val sort: LibrarySort = LibrarySort.Recent,
)

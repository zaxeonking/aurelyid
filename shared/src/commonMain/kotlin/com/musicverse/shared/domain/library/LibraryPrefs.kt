package com.musicverse.shared.domain.library

/** Tampilan Koleksi (legacy `LibraryView`, nilai tersimpan `grid` / `list`). */
enum class LibraryView(
    val storedName: String,
) {
    Grid("grid"),
    List("list"),
}

/** Urutan Koleksi (legacy `LibrarySort`): `recent` = `savedAt` menurun, `name` = locale id, abaikan huruf/aksen. */
enum class LibrarySort(
    val storedName: String,
) {
    Recent("recent"),
    Name("name"),
}

/** Preferensi tampilan Koleksi (`musicverse:library-prefs:v1`). Default legacy: grid + recent. */
data class LibraryPrefs(
    val view: LibraryView = LibraryView.Grid,
    val sort: LibrarySort = LibrarySort.Recent,
)

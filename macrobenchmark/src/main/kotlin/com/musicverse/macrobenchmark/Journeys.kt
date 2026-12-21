package com.musicverse.macrobenchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/** Id aplikasi build "preview" (applicationIdSuffix ".dev"). */
const val TARGET_PACKAGE = "id.my.aurely.app.dev"

private const val FIND_TIMEOUT_MS = 2_000L

/** Label tab/halaman dalam bahasa Inggris dan Indonesia (strings.xml & values-in). */
object Labels {
    val home = arrayOf("Home", "Beranda")
    val explore = arrayOf("Explore", "Jelajah")
    val library = arrayOf("Library", "Pustaka")
    val downloads = arrayOf("Downloads", "Unduhan")
    val history = arrayOf("History", "Riwayat")
    val recap = arrayOf("Listening recap", "Rekap dengar")
    val theme = arrayOf("Theme", "Tema")
    val settings = arrayOf("Settings", "Pengaturan")
    val podcasts = arrayOf("Podcasts", "Podcast")
    val myPlaylists = arrayOf("My playlists", "Playlist saya")
    val artistsAlbums = arrayOf("Artists & Albums", "Artis & Album")
}

private fun regexOf(labels: Array<out String>): Pattern = Pattern.compile("^(" + labels.joinToString("|") { Pattern.quote(it) } + ")$", Pattern.CASE_INSENSITIVE)

/**
 * Ketuk elemen yang teks atau content-description-nya cocok salah satu [labels]. Mengembalikan false (tanpa gagal)
 * bila tidak ketemu, supaya satu halaman yang berubah tidak menggagalkan seluruh perjalanan.
 */
fun MacrobenchmarkScope.tapAny(vararg labels: String): Boolean {
    val pattern = regexOf(labels)
    val target =
        device.wait(Until.findObject(By.text(pattern)), FIND_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(pattern)), FIND_TIMEOUT_MS)
            ?: return false
    target.click()
    device.waitForIdle()
    return true
}

/** Gulir daftar pertama yang bisa digulir: turun beberapa kali lalu naik lagi (mengisi cache dan menjalankan jalur gulir). */
fun MacrobenchmarkScope.scrollMainList(
    down: Int = 3,
    up: Int = 2,
) {
    val list = device.wait(Until.findObject(By.scrollable(true)), FIND_TIMEOUT_MS) ?: return
    list.setGestureMargin(device.displayWidth / 5)
    repeat(down) {
        list.fling(Direction.DOWN)
        device.waitForIdle()
    }
    repeat(up) {
        list.fling(Direction.UP)
        device.waitForIdle()
    }
}

/** Tombol kembali sistem; dipakai antar halaman. */
fun MacrobenchmarkScope.back() {
    device.pressBack()
    device.waitForIdle()
}

/** Buka halaman [labels] lalu gulir; kembali ke tab bawah sesudahnya. */
fun MacrobenchmarkScope.visit(
    vararg labels: String,
    scroll: Boolean = true,
) {
    if (!tapAny(*labels)) return
    if (scroll) scrollMainList()
}

/** Perjalanan penuh: tab utama + halaman sekunder. Dipakai pembuat profil (menyentuh sebanyak mungkin kode). */
fun MacrobenchmarkScope.fullJourney() {
    // Tab bawah.
    visit(*Labels.home)
    visit(*Labels.explore)
    visit(*Labels.library)
    visit(*Labels.downloads)
    // Halaman sekunder (muncul sebagai kartu/menu di Pustaka atau Pengaturan; yang tidak ketemu dilewati).
    for (page in listOf(Labels.history, Labels.myPlaylists, Labels.podcasts, Labels.artistsAlbums, Labels.recap, Labels.theme, Labels.settings)) {
        if (tapAny(*page)) {
            scrollMainList()
            back()
        }
    }
    visit(*Labels.home)
}

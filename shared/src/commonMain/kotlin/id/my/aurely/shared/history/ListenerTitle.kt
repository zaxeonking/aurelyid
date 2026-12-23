package id.my.aurely.shared.history

enum class ListenerTitle(val min: Int) {
    NewListener(0),
    TuneLover(50),
    BeatSeeker(150),
    SongHunter(300),
    GrooveFinder(600),
    MelodyCollector(1000),
    RhythmKeeper(2000),
    PlaylistLegend(3500),
    VinylMaster(6000),
    HarmonySage(10000),
    SonicMaestro(15000),
    MusicVirtuoso(25000),
    EternalEcho(50000),
    CosmicVerse(100000),
    Infinity(250000),
    ;

    val next: ListenerTitle? get() = entries.getOrNull(ordinal + 1)

    val maxSongs: Int? get() = next?.let { it.min - 1 }
}

// Dijumlah sebagai Long: angka "tak hingga" dari admin tidak boleh meluap jadi minus.
fun listenerScore(songs: Int, plays: Int): Int =
    (songs.coerceAtLeast(0).toLong() + plays.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

fun listenerTitleOf(points: Int): ListenerTitle = ListenerTitle.entries.last { points >= it.min }

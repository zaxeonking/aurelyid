package com.musicverse.shared.home

/** Bentuk hiasan sampul suasana (legacy `Cover.shape`). */
enum class MoodShape { Rings, Bars, Sun, Dots }

/**
 * Suasana tab Cari (legacy `MOODS`). [query] dipakai mencari playlist kurasi Deezer (`DeezerApi.moodTracks`).
 * Warna ARGB (alfa penuh) dipilih tangan oleh legacy; tidak butuh gambar dari jaringan.
 */
data class Mood(
    val id: String,
    val title: String,
    val query: String,
    val from: Long,
    val to: Long,
    val shape: MoodShape,
)

private fun mood(
    id: String,
    title: String,
    query: String,
    from: Long,
    to: Long,
    shape: MoodShape,
) = Mood(id, title, query, 0xFF000000L or from, 0xFF000000L or to, shape)

val MOODS: List<Mood> =
    listOf(
        mood("pagi", "Bright morning", "morning acoustic", 0xe8742c, 0x8a2f12, MoodShape.Sun),
        mood("fokus", "Focus", "deep focus", 0x2f6fed, 0x10204f, MoodShape.Rings),
        mood("santai", "Chill", "chill indonesia", 0x0f9b8e, 0x063f3c, MoodShape.Dots),
        mood("gaspol", "Full throttle", "workout gym", 0xe0334f, 0x4a0f22, MoodShape.Bars),
        mood("galau", "Heartbroken", "lagu galau indonesia", 0x7a4bd6, 0x2a0f4f, MoodShape.Rings),
        mood("nightdrive", "Night Drive", "night drive synthwave", 0x5b2bd9, 0x120a3a, MoodShape.Bars),
        mood("malam", "Long night", "late night vibes", 0x3a3f9e, 0x12133a, MoodShape.Dots),
        mood("hujan", "Rain on the window", "rainy day", 0x3b6e8f, 0x12293a, MoodShape.Bars),
        mood("pesta", "Small party", "party hits", 0xd2359b, 0x4f0c37, MoodShape.Sun),
        mood("jalan", "Road trip", "road trip", 0xc2791a, 0x5c3408, MoodShape.Bars),
        mood("nostalgia", "Nostalgia", "nostalgia 2000an indonesia", 0xa8456b, 0x3d1226, MoodShape.Rings),
        mood("romantis", "Romantic", "romantic love songs", 0xc93f6a, 0x561231, MoodShape.Dots),
        mood("tidur", "Bedtime", "sleep piano", 0x3d5a80, 0x101c2e, MoodShape.Sun),
    )

/** Suasana menurut id; null bila tidak ada (id dari alamat `?view=mood&id=` bisa saja ngawur). */
fun moodById(id: String): Mood? = MOODS.firstOrNull { it.id == id }

/**
 * Kotak "Jelajah suasana" di Beranda (legacy `HOME_MOODS`). [id] menunjuk satu [Mood], jadi isinya dimuat lewat jalur
 * yang sama dengan tab Jelajah. [span] = lebar dari grid 6 kolom; [tall] = dua baris. Warna kotak milik kotak sendiri
 * (bukan milik [Mood]) karena legacy memang memberi warna berbeda.
 */
data class HomeMood(
    val id: String,
    val label: String,
    val hint: String,
    val span: Int,
    val tall: Boolean,
    val from: Long,
    val to: Long,
    val shape: MoodShape,
)

private fun homeMood(
    id: String,
    label: String,
    hint: String,
    span: Int,
    from: Long,
    to: Long,
    shape: MoodShape,
    tall: Boolean = false,
) = HomeMood(id, label, hint, span, tall, 0xFF000000L or from, 0xFF000000L or to, shape)

val HOME_MOODS: List<HomeMood> =
    listOf(
        homeMood("santai", "Chill", "Slow and warm", 4, 0x14b8a6, 0x0a3d46, MoodShape.Dots),
        homeMood("fokus", "Focus", "No distractions", 2, 0x3b82f6, 0x131b52, MoodShape.Rings, tall = true),
        homeMood("nightdrive", "Night Drive", "Quiet roads, city lights", 2, 0x8b5cf6, 0x1c0f4f, MoodShape.Bars),
        homeMood("gaspol", "Energetic", "Pick up the tempo", 2, 0xff7657, 0x7a1f12, MoodShape.Sun),
        homeMood("galau", "Heartbreak", "For the heartbroken", 6, 0xec4899, 0x4a0f33, MoodShape.Rings),
    )

/** Sumber isi satu deretan Beranda (legacy `ShelfSource`). */
sealed interface ShelfSource {
    data object Releases : ShelfSource

    data object ChartPlaylists : ShelfSource

    /** Tiap kata kunci mengambil [perQuery] playlist teratas; digabung tanpa duplikat. */
    data class Playlists(
        val queries: List<String>,
        val perQuery: Int,
    ) : ShelfSource

    data class ChartTracks(
        val offset: Int,
        val count: Int,
    ) : ShelfSource
}

/** Bentuk tampilan deretan (legacy `ShelfLayout`; bawaan [Row]). */
enum class ShelfLayout { Feature, Magazine, Chart, Row }

data class ShelfDef(
    val id: String,
    val title: String,
    val source: ShelfSource,
    val layout: ShelfLayout = ShelfLayout.Row,
    val subtitle: String? = null,
    val emoji: String? = null,
    /**
     * Penanda aliran (huruf kecil, dari [TASTE_KEYWORDS]) untuk personalisasi: deretan bertanda saling bertukar
     * tempat menurut selera ([rankShelves]); deretan tanpa tanda tetap di posisinya.
     */
    val tags: List<String> = emptyList(),
)

/** Urutan dan isi deretan Beranda (legacy `HOME_SHELVES`); ganti di sini untuk mengubah Beranda. */
val HOME_SHELVES: List<ShelfDef> =
    listOf(
        ShelfDef("new-releases", "New releases", ShelfSource.Releases, ShelfLayout.Feature),
        ShelfDef(
            "all-time",
            "All Time Hits",
            ShelfSource.Playlists(
                listOf("dangdut klasik", "pop biggest hits", "dance hits", "rock classics", "hip hop classics"),
                1,
            ),
            tags = listOf("dangdut", "pop", "dance", "rock", "hip hop"),
        ),
        ShelfDef(
            "forever-fav",
            "Forever favorites!",
            ShelfSource.Playlists(
                listOf("the hits 10s", "lagu lama sakitnya sama", "pop indonesia", "the hits 00s"),
                1,
            ),
            emoji = "🫶",
            tags = listOf("pop"),
        ),
        ShelfDef("community", "Trending community playlists", ShelfSource.ChartPlaylists, ShelfLayout.Magazine),
        ShelfDef(
            "featured",
            "Featured playlists for you",
            ShelfSource.Playlists(
                listOf(
                    "trending 20 indonesia",
                    "top 100 music videos indonesia",
                    "daily top music videos",
                    "top hits indonesia",
                ),
                1,
            ),
            ShelfLayout.Magazine,
        ),
        ShelfDef(
            "indie",
            "Indie Corner",
            ShelfSource.Playlists(listOf("indo indie", "indo indie on repeat", "hujan senja", "folk indonesia"), 1),
            emoji = "🎧",
            tags = listOf("indie", "folk", "acoustic"),
        ),
        ShelfDef("quick-picks", "Quick picks", ShelfSource.ChartTracks(0, 12), ShelfLayout.Chart),
        ShelfDef(
            "indo-hits",
            "Today's Indonesian Hits",
            ShelfSource.Playlists(
                listOf(
                    "hits of 2026 indonesia",
                    "hot koplo",
                    "trend viral songs indonesia",
                    "lagu terpopuler indonesia",
                ),
                1,
            ),
            tags = listOf("koplo", "dangdut", "pop"),
        ),
        ShelfDef("trending-songs", "Trending songs for you", ShelfSource.ChartTracks(12, 18), ShelfLayout.Chart),
    )


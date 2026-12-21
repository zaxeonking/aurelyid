package com.musicverse.shared.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RouteCodecTest {
    private val samples: List<AppRoute> =
        listOf(
            AppRoute.Home,
            AppRoute.Search(),
            AppRoute.Search(SearchView.All),
            AppRoute.Search(SearchView.Mood, "chill & focus"),
            AppRoute.Search(SearchView.Album, "日本語/ä"),
            AppRoute.Library,
            AppRoute.Downloads,
            AppRoute.Browse,
            AppRoute.Podcasts,
            AppRoute.History,
            AppRoute.Recap,
            AppRoute.Settings(),
            AppRoute.MyPlaylist("my-liked"),
            AppRoute.MyPlaylist("a/b c%d"),
            AppRoute.ImportShare("a23456789b"),
        ) + SettingsSection.entries.map { AppRoute.Settings(it) }

    @Test
    fun pathRoundTripsForEveryRoute() {
        for (route in samples) {
            assertEquals(route, RouteCodec.parse(route.path), "round trip: ${route.path}")
        }
    }

    @Test
    fun pathsMatchLegacyShapes() {
        assertEquals("/", AppRoute.Home.path)
        assertEquals("/search", AppRoute.Search().path)
        assertEquals("/search?view=mood&id=x", AppRoute.Search(SearchView.Mood, "x").path)
        assertEquals("/search?view=all", AppRoute.Search(SearchView.All).path)
        assertEquals("/history/recap", AppRoute.Recap.path)
        assertEquals("/podcasts", AppRoute.Podcasts.path)
        assertEquals("/settings/theme", AppRoute.Settings(SettingsSection.Theme).path)
        assertEquals("/my/my-liked", AppRoute.MyPlaylist("my-liked").path)
        assertEquals("/my/a%2Fb%20c%25d", AppRoute.MyPlaylist("a/b c%d").path)
    }

    @Test
    fun parsesLooseInput() {
        assertEquals(AppRoute.Library, RouteCodec.parse("library"))
        assertEquals(AppRoute.Library, RouteCodec.parse("/library/"))
        assertEquals(AppRoute.Library, RouteCodec.parse("  /LIBRARY  "))
        assertEquals(AppRoute.Home, RouteCodec.parse(""))
        assertEquals(AppRoute.Home, RouteCodec.parse("/"))
        assertEquals(AppRoute.Library, RouteCodec.parse("/library#top"))
        assertEquals(AppRoute.Library, RouteCodec.parse("/library?x=1"))
    }

    @Test
    fun parsesAppScheme() {
        assertEquals(AppRoute.Library, RouteCodec.parse("musicverse://library"))
        assertEquals(AppRoute.Settings(SettingsSection.Theme), RouteCodec.parse("musicverse:///settings/theme"))
        assertEquals(AppRoute.Search(SearchView.Genre, "pop"), RouteCodec.parse("MusicVerse://search?view=genre&id=pop"))
        assertEquals(AppRoute.Home, RouteCodec.parse("musicverse://"))
        assertEquals(AppRoute.MyPlaylist("p1"), RouteCodec.parse("musicverse://my/p1"))
    }

    @Test
    fun rejectsOtherSchemesAndUnknownPaths() {
        assertNull(RouteCodec.parse("https://example.com/library"))
        assertNull(RouteCodec.parse("javascript:alert(1)"))
        assertNull(RouteCodec.parse("/nope"))
        assertNull(RouteCodec.parse("/settings/unknown"))
        assertNull(RouteCodec.parse("/library/extra"))
        assertNull(RouteCodec.parse("/my"))
        assertNull(RouteCodec.parse("/my/"))
        assertNull(RouteCodec.parse("/my/%E0%A4%A"))
        assertEquals(AppRoute.Home, RouteCodec.parseOrHome("/nope"))
    }

    @Test
    fun searchQueryHandling() {
        assertEquals(AppRoute.Search(null, null), RouteCodec.parse("/search?view=bogus&id=x"))
        assertEquals(AppRoute.Search(null, null), RouteCodec.parse("/search?id=x"))
        assertEquals(AppRoute.Search(SearchView.Mood, null), RouteCodec.parse("/search?view=mood"))
        assertEquals(AppRoute.Search(SearchView.Mood, null), RouteCodec.parse("/search?view=mood&id="))
        assertEquals(AppRoute.Search(SearchView.Mood, "a b"), RouteCodec.parse("/search?view=mood&id=a+b"))
        assertEquals(AppRoute.Search(SearchView.Mood, "a b"), RouteCodec.parse("/search?view=mood&id=a%20b"))
        // Kunci kembar: yang pertama menang.
        assertEquals(AppRoute.Search(SearchView.All, null), RouteCodec.parse("/search?view=all&view=mood"))
        // Pasangan rusak dilewati, bukan menggagalkan seluruhnya.
        assertEquals(AppRoute.Search(SearchView.All, null), RouteCodec.parse("/search?view=all&id=%ZZ"))
    }

    @Test
    fun decodeUriComponentMatchesJs() {
        assertEquals("a b", decodeUriComponent("a%20b"))
        assertEquals("é", decodeUriComponent("%C3%A9"))
        assertEquals("日本", decodeUriComponent("%E6%97%A5%E6%9C%AC"))
        assertEquals("a+b", decodeUriComponent("a+b"))
        assertEquals("a b", decodeUriComponent("a+b", plusIsSpace = true))
        assertEquals("100%", decodeUriComponent("100%25"))
        assertNull(decodeUriComponent("%"))
        assertNull(decodeUriComponent("%4"))
        assertNull(decodeUriComponent("%GG"))
        assertNull(decodeUriComponent("%C3")) // UTF-8 terpotong
        assertNull(decodeUriComponent("%FF")) // byte tak sah
        assertEquals("x", decodeUriComponent("x"))
    }

    @Test
    fun featuresRedirectLikeLegacy() {
        val web = NavFeatures(downloads = false, settings = false)
        assertEquals(AppRoute.Library, web.resolve(AppRoute.Downloads))
        assertEquals(AppRoute.Home, web.resolve(AppRoute.Settings(SettingsSection.Theme)))
        assertEquals(AppRoute.Browse, web.resolve(AppRoute.Browse))
        assertEquals(AppRoute.Downloads, NavFeatures.Android.resolve(AppRoute.Downloads))
    }

    @Test
    fun parentsFollowDocumentedBackTargets() {
        assertNull(parentOf(AppRoute.Home))
        assertEquals(AppRoute.Library, parentOf(AppRoute.History))
        assertEquals(AppRoute.History, parentOf(AppRoute.Recap))
        assertEquals(AppRoute.Library, parentOf(AppRoute.Podcasts))
        assertEquals(AppRoute.Settings(), parentOf(AppRoute.Settings(SettingsSection.Backup)))
        assertEquals(AppRoute.Home, parentOf(AppRoute.Settings()))
        assertEquals(AppRoute.Library, parentOf(AppRoute.MyPlaylist("x")))
        assertEquals(AppRoute.Search(), parentOf(AppRoute.Search(SearchView.Mood, "x")))
        assertEquals(AppRoute.Home, parentOf(AppRoute.Search()))
    }

    @Test
    fun ancestryEndsAtRouteAndNeverContainsHome() {
        for (route in samples) {
            val chain = ancestryOf(route)
            if (route == AppRoute.Home) {
                assertEquals(emptyList(), chain)
            } else {
                assertEquals(route, chain.last())
            }
            assertEquals(false, AppRoute.Home in chain)
        }
    }

    @Test
    fun shareLinkOpensImportScreen() {
        assertEquals(AppRoute.ImportShare("a23456789b"), RouteCodec.parse("musicverse://p/a23456789b"))
        // Huruf besar (tautan diketik/ditempel orang) diterima; kode selalu disimpan huruf kecil.
        assertEquals(AppRoute.ImportShare("a23456789b"), RouteCodec.parse("musicverse://p/A23456789B/"))
        assertEquals(AppRoute.ImportShare("a23456789b"), RouteCodec.parse("/p/a23456789b?x=1#y"))
        assertEquals(AppRoute.Library, parentOf(AppRoute.ImportShare("a23456789b")))
        assertEquals(TopLevelTab.Library, tabOf(AppRoute.ImportShare("a23456789b")))
    }

    @Test
    fun brokenShareLinkIsNotARoute() {
        // Terlalu pendek, awalan tidak dikenal, huruf yang tidak ada di alfabet kode (i, l, o, 0, 1), kurang/lebih segmen.
        assertNull(RouteCodec.parse("musicverse://p/a2345"))
        assertNull(RouteCodec.parse("musicverse://p/x23456789b"))
        assertNull(RouteCodec.parse("musicverse://p/a2345678il"))
        assertNull(RouteCodec.parse("musicverse://p"))
        assertNull(RouteCodec.parse("musicverse://p/a23456789b/extra"))
        assertEquals(AppRoute.Home, RouteCodec.parseOrHome("musicverse://p/rusak"))
    }

    @Test
    fun equalizerGraphHasItsOwnRoute() {
        val route = AppRoute.Settings(SettingsSection.EqualizerGraph)
        assertEquals("/settings/equalizer-graph", route.path)
        assertEquals(route, RouteCodec.parse("musicverse://settings/equalizer-graph"))
        // Kembali dari editor grafik = layar pita Equalizer, lalu Pengaturan.
        assertEquals(AppRoute.Settings(SettingsSection.Equalizer), parentOf(route))
        assertEquals(AppRoute.Settings(), parentOf(AppRoute.Settings(SettingsSection.Equalizer)))
    }
}

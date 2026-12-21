package com.musicverse.shared.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavStateTest {
    private val home = AppRoute.Home
    private val settings = AppRoute.Settings()
    private val theme = AppRoute.Settings(SettingsSection.Theme)

    @Test
    fun startsAtHomeWithNothingToGoBackTo() {
        val s = NavState()
        assertEquals(listOf(home), s.stack)
        assertEquals(TopLevelTab.Home, s.selectedTab)
        assertFalse(s.canGoBack)
        assertNull(s.back())
    }

    @Test
    fun selectTabReplacesStackInsteadOfAccumulating() {
        var s = NavState().selectTab(TopLevelTab.Library).selectTab(TopLevelTab.Explore).selectTab(TopLevelTab.Library)
        assertEquals(listOf(home, AppRoute.Library), s.stack)
        s = s.selectTab(TopLevelTab.Home)
        assertEquals(listOf(home), s.stack)
        assertEquals(TopLevelTab.Home, s.selectedTab)
    }

    @Test
    fun reselectingTabPopsToItsRoot() {
        val s = NavState().navigate(AppRoute.Library).navigate(AppRoute.MyPlaylist("p")).navigate(AppRoute.Recap)
        assertEquals(listOf(home, AppRoute.Library, AppRoute.MyPlaylist("p"), AppRoute.Recap), s.stack)
        assertEquals(listOf(home, AppRoute.Library), s.selectTab(TopLevelTab.Library).stack)
    }

    @Test
    fun backFromTabRootGoesHomeThenExits() {
        var s = NavState().selectTab(TopLevelTab.Explore)
        s = s.back()!!
        assertEquals(listOf(home), s.stack)
        assertNull(s.back())
    }

    @Test
    fun navigateToTabRootIsSelectTab() {
        assertEquals(listOf(home, AppRoute.Library), NavState().navigate(AppRoute.Library).stack)
        assertEquals(listOf(home, AppRoute.Search()), NavState().navigate(AppRoute.Search()).stack)
        assertEquals(listOf(home), NavState().navigate(AppRoute.Library).navigate(AppRoute.Home).stack)
    }

    @Test
    fun navigateDoesNotDuplicateTop() {
        val a = NavState().navigate(settings)
        assertEquals(a, a.navigate(settings))
        assertEquals(listOf(home, settings, theme), a.navigate(theme).stack)
    }

    @Test
    fun selectedTabFollowsNearestTabbedRoute() {
        val s = NavState().selectTab(TopLevelTab.Library).navigate(settings).navigate(theme)
        assertEquals(TopLevelTab.Library, s.selectedTab)
        assertEquals(TopLevelTab.Home, NavState().navigate(settings).selectedTab)
        assertEquals(TopLevelTab.Library, NavState().navigate(AppRoute.History).selectedTab)
        assertEquals(TopLevelTab.Explore, NavState().navigate(AppRoute.Browse).selectedTab)
        assertEquals(TopLevelTab.Explore, NavState().navigate(AppRoute.Search(SearchView.All)).selectedTab)
    }

    @Test
    fun overlaysCloseBeforePagesAndAreClearedByNavigation() {
        var s = NavState().navigate(AppRoute.Library).openOverlay(Overlay.FullPlayer).openOverlay(Overlay.Queue)
        assertEquals(listOf(Overlay.FullPlayer, Overlay.Queue), s.overlays)
        assertTrue(s.canGoBack)
        s = s.back()!!
        assertEquals(listOf(Overlay.FullPlayer), s.overlays)
        assertEquals(listOf(home, AppRoute.Library), s.stack)
        s = s.back()!!
        assertTrue(s.overlays.isEmpty())
        assertEquals(listOf(home, AppRoute.Library), s.stack)

        val opened = s.openOverlay(Overlay.Queue)
        assertTrue(opened.navigate(AppRoute.History).overlays.isEmpty())
        assertTrue(opened.selectTab(TopLevelTab.Explore).overlays.isEmpty())
        assertTrue(opened.openLink(AppRoute.Recap).overlays.isEmpty())
    }

    @Test
    fun openOverlayIsIdempotentAndReorders() {
        val a = NavState().openOverlay(Overlay.Queue)
        assertEquals(a, a.openOverlay(Overlay.Queue))
        val b = a.openOverlay(Overlay.FullPlayer).openOverlay(Overlay.Queue)
        assertEquals(listOf(Overlay.FullPlayer, Overlay.Queue), b.overlays)
        assertEquals(listOf(Overlay.FullPlayer), b.closeOverlay(Overlay.Queue).overlays)
        assertEquals(b, b.closeOverlay(Overlay.Queue).openOverlay(Overlay.Queue))
    }

    @Test
    fun openLinkBuildsAncestorStack() {
        assertEquals(listOf(home, settings, theme), NavState().openLink(theme).stack)
        assertEquals(
            listOf(home, AppRoute.Library, AppRoute.History, AppRoute.Recap),
            NavState().openLink(AppRoute.Recap).stack,
        )
        assertEquals(listOf(home, AppRoute.Library, AppRoute.MyPlaylist("x")), NavState().openLink(AppRoute.MyPlaylist("x")).stack)
        assertEquals(listOf(home), NavState().navigate(AppRoute.Library).openLink(AppRoute.Home).stack)
        assertEquals(
            listOf(home, AppRoute.Search(), AppRoute.Search(SearchView.Mood, "m")),
            NavState().openLink(AppRoute.Search(SearchView.Mood, "m")).stack,
        )
    }

    @Test
    fun openLinkRespectsPlatformFeatures() {
        val web = NavFeatures(downloads = false, settings = false)
        assertEquals(listOf(home, AppRoute.Library), NavState().openLink(AppRoute.Downloads, web).stack)
        assertEquals(listOf(home), NavState().openLink(theme, web).stack)
        assertEquals(listOf(home), NavState().navigate(settings, web).stack)
    }

    @Test
    fun upGoesToLastVisitedPlace() {
        // Induk tepat di bawah: pop.
        val normal = NavState().navigate(AppRoute.Library).navigate(AppRoute.History).navigate(AppRoute.Recap)
        assertEquals(listOf(home, AppRoute.Library, AppRoute.History), normal.up().stack)
        // Pustaka > Podcast > satu podcast > Kembali = Podcast (bukan langsung Pustaka).
        val podcast = NavState().navigate(AppRoute.Library).navigate(AppRoute.Podcasts).navigate(AppRoute.MyPlaylist("x"))
        assertEquals(listOf(home, AppRoute.Library, AppRoute.Podcasts), podcast.up().stack)
        // Didorong dari Beranda: Kembali = Beranda (tempat terakhir), bukan induk logis (Pustaka).
        val pushed = NavState().navigate(AppRoute.MyPlaylist("x"))
        assertEquals(listOf(home), pushed.up().stack)
        // Dari tab lain: kembali ke halaman sebelumnya, bukan induk.
        val fromHistory = NavState().navigate(AppRoute.Library).navigate(AppRoute.History).navigate(AppRoute.MyPlaylist("x"))
        assertEquals(listOf(home, AppRoute.Library, AppRoute.History), fromHistory.up().stack)
        assertEquals(listOf(home), NavState().navigate(settings).up().stack)
        // Di Beranda: tidak berubah.
        assertEquals(NavState(), NavState().up())
        // Lapisan ditutup lebih dulu.
        assertEquals(NavState().navigate(settings), NavState().navigate(settings).openOverlay(Overlay.Queue).up())
    }

    @Test
    fun stackDepthIsCapped() {
        var s = NavState()
        repeat(200) { s = s.navigate(AppRoute.MyPlaylist("p$it")) }
        assertEquals(NavState.MAX_STACK, s.stack.size)
        assertEquals(home, s.stack.first())
        assertEquals(AppRoute.MyPlaylist("p199"), s.top)
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val states =
            listOf(
                NavState(),
                NavState().navigate(AppRoute.Library).navigate(AppRoute.MyPlaylist("a/b c")),
                NavState().openLink(AppRoute.Search(SearchView.Mood, "x & y")).openOverlay(Overlay.FullPlayer),
                NavState().navigate(theme).openOverlay(Overlay.FullPlayer).openOverlay(Overlay.Queue),
            )
        for (s in states) assertEquals(s, NavState.decode(s.encode()), s.encode())
    }

    @Test
    fun decodeRejectsGarbageAndRepairsPartialData() {
        assertNull(NavState.decode(""))
        assertNull(NavState.decode("mvnav2\nr:/"))
        assertNull(NavState.decode("mvnav1\nbogus line"))
        // Rute tak dikenal dibuang; Beranda disisipkan bila hilang.
        assertEquals(
            listOf(home, AppRoute.Library),
            NavState.decode("mvnav1\no:\nr:/nope\nr:/library")!!.stack,
        )
        assertEquals(listOf(home), NavState.decode("mvnav1\no:")!!.stack)
        assertEquals(listOf(Overlay.Queue), NavState.decode("mvnav1\no:Queue,Nope,Queue\nr:/")!!.overlays)
        // Rute yang tak tersedia di platform ini dialihkan, lalu duplikat berurutan digabung.
        val web = NavFeatures(downloads = false, settings = false)
        assertEquals(
            listOf(home, AppRoute.Library),
            NavState.decode("mvnav1\no:\nr:/\nr:/library\nr:/downloads", web)!!.stack,
        )
    }

    @Test
    fun visibleTabsHideDownloadsWhenUnsupported() {
        assertEquals(
            listOf(TopLevelTab.Home, TopLevelTab.Explore, TopLevelTab.Library, TopLevelTab.Downloads),
            visibleTabs(NavFeatures.Android),
        )
        assertEquals(
            listOf(TopLevelTab.Home, TopLevelTab.Explore, TopLevelTab.Library),
            visibleTabs(NavFeatures(downloads = false)),
        )
    }
}

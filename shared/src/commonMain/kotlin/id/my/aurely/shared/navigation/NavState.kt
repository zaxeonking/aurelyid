package id.my.aurely.shared.navigation

enum class TopLevelTab(
    val root: AppRoute,
) {
    Home(AppRoute.Home),
    Explore(AppRoute.Search()),
    Library(AppRoute.Library),
    Downloads(AppRoute.Downloads),
}

fun tabOf(route: AppRoute): TopLevelTab? =
    when (route) {
        AppRoute.Home -> TopLevelTab.Home
        is AppRoute.Search -> TopLevelTab.Explore
        AppRoute.Library -> TopLevelTab.Library
        AppRoute.Downloads -> TopLevelTab.Downloads
        AppRoute.Browse -> TopLevelTab.Explore
        is AppRoute.MyPlaylist -> TopLevelTab.Library
        is AppRoute.ImportShare -> TopLevelTab.Library
        is AppRoute.RemoteLibrary -> TopLevelTab.Library
        AppRoute.History, AppRoute.Recap, AppRoute.Podcasts -> TopLevelTab.Library
        is AppRoute.Settings -> null
        AppRoute.Together -> null
    }

fun visibleTabs(features: NavFeatures): List<TopLevelTab> =
    TopLevelTab.entries.filter { it != TopLevelTab.Downloads || features.downloads }

enum class Overlay { FullPlayer, Queue }

data class NavState(
    val stack: List<AppRoute> = listOf(AppRoute.Home),
    val overlays: List<Overlay> = emptyList(),
) {
    init {
        require(stack.isNotEmpty() && stack.first() == AppRoute.Home) { "stack must start with Home" }
    }

    val top: AppRoute get() = stack.last()

    val selectedTab: TopLevelTab
        get() = stack.asReversed().firstNotNullOfOrNull { tabOf(it) } ?: TopLevelTab.Home

    val canGoBack: Boolean get() = overlays.isNotEmpty() || stack.size > 1

    fun navigate(
        route: AppRoute,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val target = features.resolve(route)
        val tab = tabOf(target)
        if (tab != null && target == tab.root) return selectTab(tab, features)
        val closed = copy(overlays = emptyList())
        if (closed.top == target) return closed
        return closed.copy(stack = (closed.stack + target).capped())
    }

    fun selectTab(
        tab: TopLevelTab,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val root = features.resolve(tab.root)
        val stack = if (root == AppRoute.Home) listOf(AppRoute.Home) else listOf(AppRoute.Home, root)
        return NavState(stack = stack)
    }

    fun openLink(
        route: AppRoute,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val target = features.resolve(route)
        return NavState(stack = listOf(AppRoute.Home) + ancestryOf(target))
    }

    fun back(): NavState? =
        when {
            overlays.isNotEmpty() -> copy(overlays = overlays.dropLast(1))
            stack.size > 1 -> copy(stack = stack.dropLast(1))
            else -> null
        }

    @Suppress("UNUSED_PARAMETER")
    fun up(features: NavFeatures = NavFeatures.Android): NavState = back() ?: this

    fun openOverlay(overlay: Overlay): NavState =
        if (overlays.lastOrNull() == overlay) this else copy(overlays = overlays.filter { it != overlay } + overlay)

    fun closeOverlay(overlay: Overlay): NavState = copy(overlays = overlays.filter { it != overlay })

    fun sanitized(features: NavFeatures): NavState {
        val cleaned = stack.map { features.resolve(it) }.fold(listOf<AppRoute>()) { acc, r ->
            if (acc.lastOrNull() == r) acc else acc + r
        }
        return copy(stack = cleaned.ensureHome())
    }

    fun encode(): String =
        buildString {
            append(SAVE_TAG)
            append('\n')
            append("o:").append(overlays.joinToString(",") { it.name })
            for (route in stack) append("\nr:").append(route.path)
        }

    companion object {
        const val MAX_STACK = 40
        private const val SAVE_TAG = "mvnav1"

        fun decode(
            text: String,
            features: NavFeatures = NavFeatures.Android,
        ): NavState? {
            val lines = text.split('\n')
            if (lines.firstOrNull() != SAVE_TAG) return null
            var overlays = emptyList<Overlay>()
            val routes = ArrayList<AppRoute>()
            for (line in lines.drop(1)) {
                when {
                    line.startsWith("o:") ->
                        overlays =
                            line.removePrefix("o:").split(',').mapNotNull { name ->
                                Overlay.entries.firstOrNull { it.name == name }
                            }.distinct()
                    line.startsWith("r:") -> RouteCodec.parse(line.removePrefix("r:"))?.let { routes.add(it) }
                    line.isEmpty() -> Unit
                    else -> return null
                }
            }
            return NavState(stack = routes.ensureHome().capped(), overlays = overlays).sanitized(features)
        }
    }
}

private fun List<AppRoute>.capped(): List<AppRoute> =
    if (size <= NavState.MAX_STACK) this else listOf(first()) + takeLast(NavState.MAX_STACK - 1)

private fun List<AppRoute>.ensureHome(): List<AppRoute> =
    when {
        isEmpty() -> listOf(AppRoute.Home)
        first() == AppRoute.Home -> this
        else -> listOf(AppRoute.Home) + this
    }

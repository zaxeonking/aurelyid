package id.my.aurely.shared.navigation

enum class ShellLayout {
    BottomBar,

    Rail,

    Sidebar,
}

fun shellLayoutFor(widthDp: Float): ShellLayout =
    when {
        widthDp >= ShellMetrics.WIDE_BREAKPOINT_DP -> ShellLayout.Sidebar
        widthDp >= ShellMetrics.RAIL_BREAKPOINT_DP -> ShellLayout.Rail
        else -> ShellLayout.BottomBar
    }

enum class MiniPlayerPresentation {
    Hidden,

    Card,

    Bubble,
}

fun miniPlayerPresentation(
    layout: ShellLayout,
    hasTrack: Boolean,
    keyboardOpen: Boolean,
    minimized: Boolean,
    scrolling: Boolean = false,
    lockedDisc: Boolean = false,
): MiniPlayerPresentation =
    when {
        !hasTrack -> MiniPlayerPresentation.Hidden
        lockedDisc && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        minimized -> MiniPlayerPresentation.Bubble
        keyboardOpen && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        scrolling && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        else -> MiniPlayerPresentation.Card
    }

object ShellMetrics {
    const val RAIL_BREAKPOINT_DP = 600f

    const val WIDE_BREAKPOINT_DP = 1024f

    const val RAIL_WIDTH_DP = 80f

    const val GUTTER_MEDIUM_DP = 24f

    const val SIDEBAR_WIDTH_DP = 272f

    const val CONTENT_MAX_WIDTH_DP = 1152f

    const val QUEUE_PANEL_WIDTH_DP = 416f

    const val GUTTER_COMPACT_DP = 16f
    const val GUTTER_WIDE_DP = 32f

    const val WIDE_TOP_PADDING_DP = 32f

    const val DOCK_OFFSET_DP = 72f

    const val NAV_BUTTON_HEIGHT_DP = 56f

    const val MOBILE_HEADER_MIN_HEIGHT_DP = 56f

    const val CONTENT_BOTTOM_IDLE_DP = 96f

    const val CONTENT_BOTTOM_WITH_CARD_DP = 160f

    fun contentGutterDp(layout: ShellLayout): Float =
        when (layout) {
            ShellLayout.Sidebar -> GUTTER_WIDE_DP
            ShellLayout.Rail -> GUTTER_MEDIUM_DP
            ShellLayout.BottomBar -> GUTTER_COMPACT_DP
        }

    fun contentBottomPaddingDp(
        layout: ShellLayout,
        presentation: MiniPlayerPresentation,
        keyboardOpen: Boolean,
        dockInsetDp: Float,
    ): Float {
        val dock = if (layout != ShellLayout.BottomBar || keyboardOpen) 0f else DOCK_OFFSET_DP + dockInsetDp
        val base =
            when (presentation) {
                MiniPlayerPresentation.Card -> CONTENT_BOTTOM_WITH_CARD_DP
                else -> CONTENT_BOTTOM_IDLE_DP
            }
        return base + dock
    }
}

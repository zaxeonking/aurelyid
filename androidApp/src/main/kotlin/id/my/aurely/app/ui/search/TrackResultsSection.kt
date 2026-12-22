package id.my.aurely.app.ui.search

import id.my.aurely.app.designsystem.mvIconFx
import androidx.compose.foundation.background
import id.my.aurely.app.designsystem.mvItem
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import id.my.aurely.app.designsystem.mvFadeEdges
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import id.my.aurely.app.designsystem.mvAnimatedColor
import id.my.aurely.app.designsystem.mvSpin
import id.my.aurely.app.designsystem.mvAnimatedFloat
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.mvClickable
import id.my.aurely.app.designsystem.mvFocusRing
import id.my.aurely.app.designsystem.mvPressScale
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.app.ui.image.SoftBackdrop
import id.my.aurely.shared.search.filterSearchIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvEmptyState
import id.my.aurely.app.designsystem.MvSectionHeader
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.formatDuration
import id.my.aurely.shared.search.ImportInput
import id.my.aurely.shared.search.SearchState
import id.my.aurely.shared.search.classifyImportInput
import id.my.aurely.shared.search.SearchStatus
import id.my.aurely.shared.search.buildSearchIndex
import id.my.aurely.shared.search.userMessage

fun LazyListScope.trackResultsItems(
    state: SearchState<RemotePlaylist>,
    env: SearchEnv,
    onRetry: () -> Unit,
    availability: (@Composable () -> Unit)? = null,
    locked: (id.my.aurely.shared.domain.track.Track) -> Boolean = { false },
    playAllLocked: Boolean = false,
    onAddAsPlaylist: (() -> Unit)? = null,
    addedAsPlaylist: Boolean = false,
    onRemoveAsPlaylist: (() -> Unit)? = null,
    onAddToQueue: (() -> Boolean)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    addedToPlaylist: Boolean = false,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onReload: (() -> Unit)? = null,
    reloading: Boolean = false,
    filter: String = "",
    onFilterChange: (String) -> Unit = {},
    onClose: (() -> Unit)? = null,
) {
    val actions = ResultActions(onAddAsPlaylist, addedAsPlaylist, onRemoveAsPlaylist, onAddToQueue, onAddToPlaylist, addedToPlaylist, onRemoveFromPlaylist, onReload, reloading, onClose)
    when (state.status) {
        SearchStatus.Idle -> Unit
        SearchStatus.Loading ->
            if (reloading && state.result != null) {
                resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
            } else {
                item(key = "results:loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
            }
        SearchStatus.Error ->
            if (state.result != null) {
                item(key = "results:error-kept") { Box(mvItem()) {
                    BasicText(
                        "${state.failure?.userMessage().orEmpty()} " + stringResource(R.string.search_error_kept),
                        style = MvTheme.type.body.copy(color = MvTheme.colors.danger),
                        modifier = Modifier.padding(horizontal = env.gutter).padding(bottom = 12.dp),
                    )
                 }}
                resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
            } else item(key = "results:error") { Box(mvItem()) {
                MvEmptyState(
                    icon = SearchIcons.CloudOff,
                    title = state.errorTitle.orEmpty(),
                    description = state.failure?.userMessage(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = env.gutter),
                    action =
                        if (state.failure?.canRetry == true) {
                            @Composable {
                                MvButton(
                                    text = stringResource(R.string.search_retry),
                                    onClick = onRetry,
                                    variant = MvButtonVariant.Secondary,
                                )
                            }
                        } else {
                            null
                        },
                )
             }}
        SearchStatus.Success -> resultBodyItems(state, env, availability, locked, playAllLocked, actions, filter, onFilterChange)
    }
}

private class ResultActions(
    val onAddAsPlaylist: (() -> Unit)?,
    val addedAsPlaylist: Boolean,
    val onRemoveAsPlaylist: (() -> Unit)?,
    val onAddToQueue: (() -> Boolean)?,
    val onAddToPlaylist: (() -> Unit)?,
    val addedToPlaylist: Boolean,
    val onRemoveFromPlaylist: (() -> Unit)?,
    val onReload: (() -> Unit)?,
    val reloading: Boolean,
    val onClose: (() -> Unit)?,
)

private fun LazyListScope.resultBodyItems(
    state: SearchState<RemotePlaylist>,
    env: SearchEnv,
    availability: (@Composable () -> Unit)?,
    locked: (id.my.aurely.shared.domain.track.Track) -> Boolean,
    playAllLocked: Boolean,
    actions: ResultActions,
    filter: String,
    onFilterChange: (String) -> Unit,
) {
    val playlist = state.result ?: return
    item(key = "results:header") { Box(mvItem()) {
        ResultHero(playlist, env, enabled = !playAllLocked, actions = actions)
     }}
    if (playlist.tracks.isNotEmpty()) {
        if (availability != null) item(key = "results:availability") { Box(mvItem()) { availability()  }}
        item(key = "results:filter") { Box(mvItem()) {
            FilterField(
                value = filter,
                onValueChange = onFilterChange,
                placeholder = stringResource(R.string.search_result_filter_hint),
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 24.dp, bottom = 8.dp),
            )
         }}
        val shown = filterSearchIndex(buildSearchIndex(playlist.tracks, includeAlbum = true), filter)
        if (shown.isEmpty()) {
            item(key = "results:nomatch") { Box(mvItem()) {
                BasicText(
                    stringResource(R.string.search_no_match),
                    style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                    modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
                )
             }}
        } else {
            trackItems("results", shown, playlist.tracks, env, locked)
        }
    }
    if (state.related.isNotEmpty()) {
        item(key = "results:related-header") { Box(mvItem()) {
            MvSectionHeader(
                title = stringResource(R.string.search_related_title),
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 16.dp),
            )
         }}
        trackItems("related", buildSearchIndex(state.related, includeAlbum = false), state.related, env)
    }
}

@Composable
private fun ResultHero(
    playlist: RemotePlaylist,
    env: SearchEnv,
    enabled: Boolean,
    actions: ResultActions,
) {
    val c = MvTheme.colors
    val single = playlist.kind == PlaylistKind.SearchResult && classifyImportInput(playlist.url) is ImportInput.Track
    val first = playlist.tracks.firstOrNull()
    val urls =
        remember(playlist) {
            val own = playlist.tracks.mapNotNull { t -> t.coverUrl?.takeIf { it.isNotBlank() } }.distinct().take(4)
            when {
                single -> listOfNotNull(own.firstOrNull() ?: playlist.coverUrl?.takeIf { it.isNotBlank() })
                own.isNotEmpty() -> own
                else -> listOfNotNull(playlist.coverUrl?.takeIf { it.isNotBlank() })
            }
        }
    val count = stringResource(R.string.search_song_count, playlist.tracks.size)
    val totalSeconds = playlist.tracks.sumOf { it.durationSeconds ?: 0 }
    val subtitle =
        when {
            single && first != null ->
                listOfNotNull(
                    first.artistText.takeIf { it.isNotBlank() },
                    first.album.takeIf { it.isNotBlank() },
                    first.durationSeconds?.let { formatDuration(it.toDouble()) },
                ).joinToString(" · ")
            else -> {
                val author = playlist.author?.takeIf { it.isNotEmpty() && playlist.kind == PlaylistKind.Remote }
                listOfNotNull(
                    author,
                    count,
                    totalSeconds.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
                ).joinToString(" · ")
            }
        }
    val hasPicture = urls.isNotEmpty()
    val coverShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().clipToBounds().mvFadeEdges(top = 160.dp)) {
            if (hasPicture) {
                SoftBackdrop(
                    urls.first(),
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.5f
                            scaleY = 1.5f
                            alpha = 0.5f
                        },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to c.bg.copy(alpha = 0.15f),
                            0.55f to c.bg.copy(alpha = 0.7f),
                            1f to c.bg,
                        ),
                    ),
            )
        }
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxWidth(0.64f)
                        .widthIn(max = 300.dp)
                        .aspectRatio(1f)
                        .shadow(24.dp, coverShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(coverShape)
                        .background(c.card),
                ) {
                    CoverMosaic(urls, playlist.title, Modifier.fillMaxSize(), gap = 2.dp)
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = env.gutter)
                    .padding(top = 20.dp),
            ) {
                BasicText(
                    stringResource(if (single) R.string.search_result_kind_song else R.string.search_result_kind),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                )
                BasicText(
                    playlist.title,
                    style = MvTheme.type.pageTitle.copy(color = c.ink),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                BasicText(
                    subtitle,
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        if (playlist.tracks.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = env.gutter).padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroRoundButton(
                    MvIcons.Play,
                    stringResource(R.string.search_play_all),
                    { env.playTracks(playlist.tracks, 0) },
                    size = 56.dp,
                    iconSize = 24.dp,
                    container = c.ink,
                    tint = c.bg,
                    enabled = enabled,
                )
                if (actions.onAddAsPlaylist != null && playlist.kind != PlaylistKind.SearchResult) {
                    val inLibrary = actions.addedAsPlaylist && actions.onRemoveAsPlaylist != null
                    HeroRoundButton(
                        SearchIcons.ListPlus,
                        stringResource(if (inLibrary) R.string.search_remove_playlist else R.string.search_add_playlist),
                        if (inLibrary) actions.onRemoveAsPlaylist!! else actions.onAddAsPlaylist,
                        done = inLibrary,
                    )
                }
                if (playlist.kind == PlaylistKind.Remote && actions.addedAsPlaylist) {
                    val pin =
                        id.my.aurely.app.ui.rememberLinkPin(
                            id.my.aurely.shared.home.PinnedLink(
                                id.my.aurely.shared.home.LinkKind.Saved,
                                playlist.id,
                                playlist.title,
                                playlist.author,
                                playlist.coverUrl,
                            ),
                        )
                    if (pin != null) {
                        HeroRoundButton(
                            MvIcons.Pin,
                            stringResource(if (pin.pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
                            pin.toggle,
                            done = pin.pinned,
                        )
                    }
                }
                if (actions.onAddToQueue != null && playlist.kind == PlaylistKind.SearchResult) {
                    val flash = rememberHeroFlash()
                    HeroRoundButton(
                        SearchIcons.ListEnd,
                        stringResource(R.string.search_add_queue),
                        { if (actions.onAddToQueue.invoke()) flash.fire() },
                        done = flash.on,
                    )
                }
                if (actions.onAddToPlaylist != null && playlist.kind == PlaylistKind.SearchResult) {
                    val inPlaylist = actions.addedToPlaylist && actions.onRemoveFromPlaylist != null
                    HeroRoundButton(
                        SearchIcons.ListPlus,
                        stringResource(if (inPlaylist) R.string.search_remove_playlist else R.string.search_add_playlist),
                        if (inPlaylist) actions.onRemoveFromPlaylist!! else actions.onAddToPlaylist,
                        done = inPlaylist,
                    )
                }
                if (actions.onReload != null) {
                    HeroRoundButton(
                        SearchIcons.Refresh,
                        stringResource(R.string.search_reload),
                        { if (!actions.reloading) actions.onReload.invoke() },
                        spinning = actions.reloading,
                    )
                }
            }
        }
        }
        actions.onClose?.let { close ->
            HeroRoundButton(
                MvIcons.Close,
                stringResource(R.string.action_close),
                close,
                size = 44.dp,
                iconSize = 22.dp,
                container = c.bg.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = env.gutter),
            )
        }
    }
}

@Composable
internal fun CoverMosaic(
    urls: List<String>,
    seed: String,
    modifier: Modifier = Modifier,
    gap: Dp = 0.dp,
) {
    val space = Arrangement.spacedBy(gap)
    when {
        urls.size >= 4 ->
            Column(modifier, verticalArrangement = space) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[1], seed + 1) }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[2], seed + 2) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[3], seed + 3) }
                }
            }
        urls.size == 3 ->
            Row(modifier, horizontalArrangement = space) {
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = space) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { CoverImage(urls[1], seed + 1) }
                    Box(Modifier.weight(1f).fillMaxWidth()) { CoverImage(urls[2], seed + 2) }
                }
            }
        urls.size == 2 ->
            Row(modifier, horizontalArrangement = space) {
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[0], seed + 0) }
                Box(Modifier.weight(1f).fillMaxHeight()) { CoverImage(urls[1], seed + 1) }
            }
        else -> Box(modifier) { CoverImage(urls.firstOrNull(), seed) }
    }
}

internal class HeroFlash(
    val on: Boolean,
    val fire: () -> Unit,
)

private const val HERO_FLASH_HOLD_MS = 1400L

@Composable
internal fun rememberHeroFlash(): HeroFlash {
    var token by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(token) {
        if (token > 0) {
            on = true
            delay(HERO_FLASH_HOLD_MS)
            on = false
        }
    }
    return remember(on) { HeroFlash(on) { token++ } }
}

@Composable
internal fun rememberFlashOnRise(value: Boolean): Boolean {
    val flash = rememberHeroFlash()
    var previous by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value && !previous) flash.fire()
        previous = value
    }
    return flash.on
}

@Composable
internal fun HeroRoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    container: Color = MvTheme.colors.veil(0.08f),
    tint: Color = MvTheme.colors.ink,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    done: Boolean = false,
    spinning: Boolean = false,
    fx: id.my.aurely.app.designsystem.MvIconFx? = null,
) {
    val source = remember { MutableInteractionSource() }
    var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val c = MvTheme.colors
    val progress by mvAnimatedFloat(if (done) 1f else 0f, "heroDone", durationMs = 260)
    val shownContainer by mvAnimatedColor(if (done) c.accent.copy(alpha = 0.22f) else container, "heroContainer")
    val shownTint by mvAnimatedColor(if (done) c.accent else tint, "heroTint")
    Box(
        modifier
            .mvPressScale(source, pressedScale = 0.92f)
            .size(size)
            .clip(CircleShape)
            .background(shownContainer, CircleShape)
            .mvFocusRing(source, CircleShape)
            .mvClickable(source, enabled) {
                tick++
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(
            icon,
            contentDescription = null,
            tint = shownTint,
            size = iconSize,
            modifier =
                Modifier.mvIconFx(fx ?: id.my.aurely.app.designsystem.mvAutoFx(icon), tick).mvSpin(spinning).graphicsLayer {
                    alpha = 1f - progress
                    scaleX = 1f - 0.5f * progress
                    scaleY = 1f - 0.5f * progress
                    rotationZ = -45f * progress
                },
        )
        MvIcon(
            MvIcons.Check,
            contentDescription = null,
            tint = shownTint,
            size = iconSize,
            modifier =
                Modifier.graphicsLayer {
                    alpha = progress
                    scaleX = 0.5f + 0.5f * progress
                    scaleY = 0.5f + 0.5f * progress
                    rotationZ = 45f * (1f - progress)
                },
        )
    }
}

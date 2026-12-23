package id.my.aurely.app.ui.image

import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.designsystem.MvIcon
import kotlin.math.sin
import kotlin.math.PI
import id.my.aurely.app.roles.rememberMyRole
import id.my.aurely.app.roles.AccountRole
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.history.listenerScore
import id.my.aurely.shared.history.listenerTitleOf
import id.my.aurely.shared.home.topArtistsOf
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private val EditIcon = mvStrokeIcon("IdentityEdit", "M4 20 L4 16 L16 4 L20 8 L8 20 Z M13 7 L17 11")

@Composable
fun IdentityCard(
    name: String,
    photoUrl: String?,
    localUri: String?,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onAnimatingChange: ((Boolean) -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
) {
    val app = LocalContext.current.applicationContext as? AurelyApp
    val flow = remember(app) { app?.userPlaylistRepository?.playlistsShared ?: flowOf(emptyList()) }
    val lists by flow.collectAsState(emptyList())
    LaunchedEffect(app) {
        if (app?.accountAuthModel?.ui?.value?.session != null) app.accountCloudSyncScheduler.requestImmediate()
    }
    val tracks = remember(lists) { lists.flatMap { it.tracks }.distinctBy { it.id } }
    val likes = lists.firstOrNull { it.id == LIKED_ID }?.tracks?.size ?: 0
    val logFlow = remember(app) { app?.playLogRepository?.entries() ?: flowOf(emptyList()) }
    val playLog by logFlow.collectAsState(emptyList())
    val artist = remember(playLog) { topArtistsOf(playLog, 1).firstOrNull()?.name }
    val boosts by id.my.aurely.app.roles.Roles.boosts.collectAsState()
    val myFid by id.my.aurely.app.roles.Roles.myFid.collectAsState()
    IdentityCardContent(
        name = name,
        photoUrl = photoUrl,
        localUri = localUri,
        songs = boosts.add(myFid, "songs", tracks.size),
        playlists = boosts.add(myFid, "playlists", lists.count { it.id != LIKED_ID }),
        likes = boosts.add(myFid, "likes", likes),
        plays = boosts.add(myFid, "plays", playLog.size),
        topArtist = artist,
        onEdit = onEdit,
        modifier = modifier,
        onAnimatingChange = onAnimatingChange,
        onOpen = onOpen,
        role = rememberMyRole(),
    )
}

@Composable
fun IdentityCardContent(
    name: String,
    photoUrl: String?,
    localUri: String?,
    songs: Int,
    playlists: Int,
    likes: Int,
    plays: Int,
    topArtist: String?,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onAnimatingChange: ((Boolean) -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    role: AccountRole? = null,
) {
    val th = MvTheme.colors
    val Ink = if (role != null) Color.White else th.ink
    val Muted = if (role != null) Color(0xFFB9A8C8) else th.inkMuted
    val artist = topArtist

    val title = listenerTitleOf(listenerScore(songs, plays))
    val fx = title.fxLevel
    val Violet = role?.main ?: lerp(th.accent, title.tint(), title.cardTintMix)
    val cardBg = lerp(th.card, Violet, 0.12f)
    val discBg = lerp(th.bg, Violet, 0.07f)
    val photoBg = if (role != null) Color(0xFF241536) else lerp(th.raised, Violet, 0.10f)
    val editBg = if (role != null) role.deep else lerp(th.raised, Violet, 0.35f)

    val reduce = MvTheme.motion.reduce
    val spec = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var entering by remember { mutableStateOf(!reduce) }
    LaunchedEffect(entering) { onAnimatingChange?.invoke(entering) }
    DisposableEffect(Unit) { onDispose { onAnimatingChange?.invoke(false) } }
    LaunchedEffect(Unit) {
        try { enter.animateTo(1f, spring(0.72f, 220f)) } finally { entering = false }
    }

    val shape = RoundedCornerShape(26.dp)
    val editLabel = stringResource(R.string.idcard_edit)
    val openLabel = stringResource(R.string.idcard_open_profile)
    Box(
        modifier.fillMaxWidth()
            .graphicsLayer {
                val e = enter.value
                alpha = e.coerceIn(0f, 1f)
                scaleX = 0.9f + 0.1f * e
                scaleY = scaleX
                rotationX = tiltX.value + (1f - e) * 28f
                rotationY = tiltY.value
                cameraDistance = 14f * density
            }
            .pointerInput(reduce) {
                if (reduce) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { scope.launch { tiltY.animateTo(0f, spec) } },
                    onDragCancel = { scope.launch { tiltY.animateTo(0f, spec) } },
                ) { _, dx -> scope.launch { tiltY.snapTo((tiltY.value + dx / 12f).coerceIn(-14f, 14f)) } }
            }
            .pointerInput(reduce, onOpen) {
                detectTapGestures(
                    onPress = {
                        if (!reduce) scope.launch { tiltX.animateTo(7f, spec) }
                        tryAwaitRelease()
                        scope.launch { tiltX.animateTo(0f, spec) }
                    },
                    onTap = { onOpen?.invoke() },
                )
            }
            .then(
                if (onOpen != null) {
                    Modifier.semantics(mergeDescendants = false) { onClick(label = openLabel) { onOpen(); true } }
                } else {
                    Modifier
                },
            )
            .then(
                if (role != null) {
                    Modifier.roleCardDecor(role)
                } else {
                    Modifier
                    .titleCardDecor(title)
                    .clip(shape)
                    .background(cardBg)
                    .drawBehind {
                        val o = Offset(size.width * 1.02f, size.height * 0.45f)
                        val r = size.height * 0.62f
                        drawCircle(discBg, r, o)
                        val rings = 9 + fx * 3
                        for (i in 1..rings) drawCircle(Violet.copy(alpha = 0.16f + 0.04f * fx), r * (0.35f + i * (0.63f / rings)), o, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                        drawArc(th.veil(0.10f), 150f + tiltY.value * 4f, 45f, true, Offset(o.x - r, o.y - r), Size(r * 2, r * 2))
                        drawCircle(Violet, r * 0.24f, o)
                    }
                    .sparkleField(listOf(0, 3, 6, 10)[fx], lerp(Color.White, Violet, 0.35f), title.ordinal + 1)
                    .border(if (fx >= 3) 1.5.dp else 1.dp, Violet.copy(alpha = 0.35f + 0.12f * fx), shape)
                    .titleShimmer(fx >= 3, 0.10f)
                },
            )
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Aurely", Ink, 16, FontWeight.Bold)
                if (role != null) RoleChip(role, songs, plays, Modifier.padding(end = 14.dp)) else ListenerTitleChip(songs, plays)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val box = RoundedCornerShape(20.dp)
                Box(Modifier.size(104.dp)) {
                    Box(Modifier.fillMaxSize().clip(box).background(photoBg).border(if (role != null) 2.5.dp else 1.dp, Violet, box)) {
                        if (photoUrl != null || localUri != null) {
                            ProfileAvatar(photoUrl = photoUrl, name = name, size = 104.dp, localUri = localUri, shape = box)
                        } else {
                            Canvas(Modifier.fillMaxSize()) {
                                val w = size.width
                                drawCircle(Muted.copy(alpha = 0.45f), w * 0.17f, Offset(w / 2, w * 0.40f))
                                drawArc(Muted.copy(alpha = 0.45f), 180f, 180f, true, Offset(w * 0.2f, w * 0.64f), Size(w * 0.6f, w * 0.62f))
                            }
                        }
                    }
                    if (role != null) {
                        RoleEmblem(role, 64.dp, Modifier.align(Alignment.TopEnd).offset(x = 16.dp, y = (-18).dp))
                    } else if (fx >= 1) {
                        TitleMedallion(title, Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-10).dp))
                    }
                    if (onEdit != null) Box(
                        Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(editBg).clickable(onClickLabel = editLabel, onClick = onEdit).padding(7.dp),
                    ) {
                        MvIcon(EditIcon, contentDescription = editLabel, tint = Ink, size = 16.dp)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name.ifBlank { stringResource(R.string.idcard_name) }, if (name.isBlank()) Muted else Ink, 24, FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Stat(songs, stringResource(R.string.idcard_songs), Ink, Muted)
                        Stat(playlists, stringResource(R.string.idcard_playlists), Ink, Muted)
                        Stat(likes, stringResource(R.string.idcard_likes), Ink, Muted)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.idcard_top_artist), Muted, 11)
                    Text(artist ?: stringResource(R.string.idcard_none), Ink, 14, FontWeight.SemiBold)
                }
                if (role != null) RoleEqualizer(role) else Canvas(Modifier.size(96.dp, 26.dp)) {
                    var seed = name.hashCode()
                    val step = size.width / 20
                    for (i in 0 until 20) {
                        seed = seed * 31 + i + 7
                        val h = size.height * (0.2f + (seed ushr 8 and 255) / 320f)
                        drawRoundRect(Violet, Offset(i * step, (size.height - h) / 2), Size(step * 0.55f, h), CornerRadius(step))
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleEqualizer(role: AccountRole) {
    val time = rememberFxTime()
    Canvas(Modifier.size(96.dp, 30.dp)) {
        val step = size.width / 16
        repeat(16) { k ->
            val h = size.height * (10f + sin(PI.toFloat() * (k + 1) / 17f) * 34f + sin(time.value * 7f + k * 1.3f) * 10f) / 54f
            drawRoundRect(role.main, Offset(k * step, size.height - h), Size(step * 0.55f, h), CornerRadius(step))
        }
    }
}

@Composable
private fun Stat(value: Int, label: String, ink: Color, muted: Color) = Column {
    Text(id.my.aurely.app.roles.statText(value), ink, 15, FontWeight.Bold)
    Text(label, muted, 11)
}

@Composable
private fun Text(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight), maxLines = 1, overflow = TextOverflow.Ellipsis)

package id.my.aurely.app.ui.image

import id.my.aurely.app.roles.rememberMyRole
import id.my.aurely.app.roles.AccountRole
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.history.ListenerTitle
import id.my.aurely.shared.history.listenerScore
import id.my.aurely.shared.history.listenerTitleOf
import java.text.NumberFormat

fun ListenerTitle.labelRes(): Int = when (this) {
    ListenerTitle.NewListener -> R.string.idcard_new
    ListenerTitle.TuneLover -> R.string.idcard_lover
    ListenerTitle.BeatSeeker -> R.string.idcard_beat
    ListenerTitle.SongHunter -> R.string.idcard_hunter
    ListenerTitle.GrooveFinder -> R.string.idcard_groove
    ListenerTitle.MelodyCollector -> R.string.idcard_collector
    ListenerTitle.RhythmKeeper -> R.string.idcard_rhythm
    ListenerTitle.PlaylistLegend -> R.string.idcard_legend
    ListenerTitle.VinylMaster -> R.string.idcard_vinyl
    ListenerTitle.HarmonySage -> R.string.idcard_harmony
    ListenerTitle.SonicMaestro -> R.string.idcard_maestro
    ListenerTitle.MusicVirtuoso -> R.string.idcard_virtuoso
    ListenerTitle.EternalEcho -> R.string.idcard_echo
    ListenerTitle.CosmicVerse -> R.string.idcard_cosmic
    ListenerTitle.Infinity -> R.string.idcard_infinity
}

private fun n(v: Int): String = NumberFormat.getIntegerInstance().format(v)

@Composable
fun ListenerTitleChip(songs: Int, plays: Int, modifier: Modifier = Modifier) {
    val title = listenerTitleOf(listenerScore(songs, plays))
    val th = MvTheme.colors
    val tint = title.tint()
    val overlays = LocalMvOverlays.current
    val sheetTitle = stringResource(R.string.lt_sheet_title)
    Row(
        modifier.titlePlate(title)
            .clickable(onClickLabel = stringResource(R.string.lt_open_label)) {
                overlays.showSheet(sheetTitle) { ListenerTitleSheet(songs, plays) }
            }
            .padding(start = 3.dp, end = 20.dp, top = 3.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TierIcon(title, 30.dp)
        BasicText(
            stringResource(title.labelRes()),
            style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun RoleChip(role: AccountRole, songs: Int, plays: Int, modifier: Modifier = Modifier) {
    val overlays = LocalMvOverlays.current
    val sheetTitle = stringResource(R.string.lt_sheet_title)
    RolePill(
        role,
        modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.lt_open_label)) {
            overlays.showSheet(sheetTitle) { ListenerTitleSheet(songs, plays) }
        },
        large = true,
    )
}

@Composable
private fun RoleRow(role: AccountRole, owned: Boolean) {
    val c = MvTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.horizontalGradient(listOf(role.main.copy(alpha = if (owned) 0.24f else 0.05f), Color.Transparent)), shape)
            .border(1.dp, role.main.copy(alpha = if (owned) 0.7f else 0.14f), shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoleEmblem(role, 56.dp, Modifier.alpha(if (owned) 1f else 0.4f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(stringResource(role.labelRes()), style = MvTheme.type.bodyMedium.copy(color = if (owned) role.main else c.inkMuted, fontWeight = FontWeight.Bold))
            BasicText(
                if (owned) stringResource(R.string.role_owned) else "\uD83D\uDD12 " + stringResource(R.string.role_locked),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
        }
    }
}

@Composable
fun TitleHistoryCard(songs: Int, plays: Int, modifier: Modifier = Modifier) {
    val points = listenerScore(songs, plays)
    val title = listenerTitleOf(points)
    val c = MvTheme.colors
    val role = rememberMyRole()
    val tint = role?.main ?: title.tint()
    val overlays = LocalMvOverlays.current
    val sheetTitle = stringResource(R.string.lt_sheet_title)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.horizontalGradient(listOf(lerp(c.card, tint, 0.18f), c.card)), shape)
            .border(1.dp, tint.copy(alpha = 0.35f), shape)
            .titleShimmer(title.fxLevel >= 1, 0.18f)
            .clickable(onClickLabel = stringResource(R.string.lt_open_label)) {
                overlays.showSheet(sheetTitle) { ListenerTitleSheet(songs, plays) }
            }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (role != null) RoleEmblem(role, 56.dp) else TierIcon(title, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(stringResource(role?.labelRes() ?: title.labelRes()), style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold))
            BasicText(stringResource(R.string.lt_points_count, n(points)), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        BasicText("›", style = MvTheme.type.pageTitle.copy(color = c.inkMuted))
    }
}

@Composable
fun ListenerTitleSheet(songs: Int, plays: Int) {
    val c = MvTheme.colors
    val points = listenerScore(songs, plays)
    val cur = listenerTitleOf(points)
    val next = cur.next
    val tint = cur.tint()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val card = RoundedCornerShape(22.dp)
        val frac = if (next == null) 1f else ((points - cur.min).toFloat() / (next.min - cur.min)).coerceIn(0f, 1f)
        Column(
            Modifier.fillMaxWidth().clip(card)
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.04f))), card)
                .border(1.dp, tint.copy(alpha = 0.4f), card)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TierIcon(cur, 112.dp)
            Box(Modifier.titlePlate(cur).padding(horizontal = 22.dp, vertical = 6.dp)) {
                BasicText(stringResource(cur.labelRes()), style = MvTheme.type.bodyMedium.copy(color = Color.White, fontWeight = FontWeight.Bold))
            }
            BasicText(stringResource(R.string.lt_points_count, n(points)), style = MvTheme.type.pageTitle.copy(color = c.ink))
            BasicText(stringResource(R.string.lt_breakdown, n(songs), n(plays)), style = MvTheme.type.caption.copy(color = c.inkMuted))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TitleProgressBar(frac, tint, (next ?: cur).tint(), Modifier.weight(1f))
                if (next != null) TierIcon(next, 36.dp)
            }
            BasicText(
                if (next == null) stringResource(R.string.lt_max) else stringResource(R.string.lt_to_next, n(next.min - points), stringResource(next.labelRes())),
                style = MvTheme.type.caption.copy(color = c.ink),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(stringResource(R.string.lt_all), style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold))
            BasicText(stringResource(R.string.lt_all_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ListenerTitle.entries.forEach { t -> TitleRow(t, points, current = t == cur) }
            val mine = rememberMyRole()
            AccountRole.entries.forEach { RoleRow(it, owned = it == mine) }
        }
    }
}

@Composable
private fun TitleRow(t: ListenerTitle, points: Int, current: Boolean) {
    val c = MvTheme.colors
    val tint = t.tint()
    val reached = points >= t.min
    val shape = RoundedCornerShape(18.dp)
    val max = t.maxSongs
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = if (current) 0.24f else if (reached) 0.1f else 0.04f), Color.Transparent)), shape)
            .border(1.dp, tint.copy(alpha = if (current) 0.7f else 0.14f), shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TierIcon(t, 56.dp, modifier = Modifier.alpha(if (reached) 1f else 0.45f), animated = current)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(stringResource(t.labelRes()), style = MvTheme.type.bodyMedium.copy(color = if (reached) tint else c.inkMuted, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                if (max == null) stringResource(R.string.lt_range_open, n(t.min)) else stringResource(R.string.lt_range, n(t.min), n(max)),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                when {
                    current -> stringResource(R.string.lt_current)
                    reached -> "✓ " + stringResource(R.string.lt_reached)
                    else -> stringResource(R.string.lt_remaining, n(t.min - points))
                },
                style = MvTheme.type.caption.copy(color = if (reached) tint else c.inkMuted.copy(alpha = 0.7f)),
                maxLines = 1,
            )
        }
    }
}

package com.musicverse.app.ui.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvTap
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.shared.together.TogetherRole
import com.musicverse.shared.together.TogetherStatus

/**
 * Pil room di atas tengah pemutar penuh selama di dalam room Listen Together (musik maupun video): ikon siaran,
 * nama room, jumlah anggota. Pil kaca tipis seperti pil status di pemutar. Diketuk = [onClick] (buka halaman room).
 */
@Composable
internal fun TogetherRoomChip(
    status: TogetherStatus.InRoom,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val hostName = status.members.firstOrNull { it.role == TogetherRole.Host }?.name.orEmpty()
    val title = status.title.ifBlank { stringResource(R.string.together_room_default_title, hostName.ifBlank { stringResource(R.string.together_role_host) }) }
    val label = "$title · ${status.members.size}"
    Box(modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(50))
                .background(c.veil(0.14f))
                .then(if (onClick != null) Modifier.mvTap(0.96f, onClick = onClick) else Modifier)
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .semantics(mergeDescendants = true) { if (onClick != null) role = Role.Button },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvIcon(PlayerIcons.Radio, contentDescription = null, tint = c.ink, size = 16.dp)
            BasicText(
                label,
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

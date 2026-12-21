package com.musicverse.app.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.shared.domain.catalog.Artist

/**
 * Tombol Ikuti di hero artis. Belum diikuti = pil hijau aksen dengan "+ Ikuti"; sudah = pil netral dengan
 * "✓ Mengikuti". Warna berpindah halus (`mvAnimatedColor`), tekan mengecil (`mvPressScale`). Ketuk lagi pada
 * pil "Mengikuti" = berhenti mengikuti.
 */
@Composable
internal fun ArtistFollowButton(
    artist: Artist,
    following: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val container by mvAnimatedColor(if (following) c.raised else c.accent, "followContainer")
    val content by mvAnimatedColor(if (following) c.ink else c.onAccent, "followInk")
    val outline by mvAnimatedColor(if (following) c.veil(0.12f) else Color.Transparent, "followOutline")
    val description =
        stringResource(if (following) R.string.artist_unfollow_cd else R.string.artist_follow_cd, artist.name)
    Row(
        modifier
            .mvPressScale(source)
            .height(44.dp)
            .clip(CircleShape)
            .background(container, CircleShape)
            .border(BorderStroke(1.dp, outline), CircleShape)
            .mvClickable(source, true, onToggle)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
            }
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(if (following) MvIcons.Check else LibraryIcons.Plus, contentDescription = null, tint = content, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        BasicText(
            stringResource(if (following) R.string.artist_following else R.string.artist_follow),
            style = MvTheme.type.bodyMedium.copy(color = content),
        )
    }
}

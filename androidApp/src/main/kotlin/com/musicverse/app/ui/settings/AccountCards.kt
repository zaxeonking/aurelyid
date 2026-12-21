package com.musicverse.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.sync.SyncProvider

internal val YoutubeRed = Color(0xFFFF0000)
internal val SpotifyGreen = Color(0xFF1DB954)

/**
 * Bagian "Account" di halaman induk Pengaturan: kartu berdampingan (YouTube Music, Spotify; Apple Music di baris berikutnya). Tombolnya membuka
 * alur akun penyedia itu ([onOpenProvider] -> [ProviderAccountFlow]: Connect atau Connected/Disconnect). Teks
 * tombol/keterangan mengikuti [rows].
 */
@Composable
fun AccountCardsSection(
    rows: List<AccountRow>,
    /** Ketuk tombol kartu: membuka alur akun penyedia itu (Connect -> login -> Connected / Disconnect). */
    onOpenProvider: (SyncProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            stringResource(R.string.settings_account_header),
            style = MvTheme.type.button.copy(color = c.inkMuted),
            modifier = Modifier.padding(top = 24.dp).semantics { heading() }, // jarak sama dengan judul grup "Tentang"
        )
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountCard(
                provider = SyncProvider.YoutubeMusic,
                row = rows.firstOrNull { it.provider == SyncProvider.YoutubeMusic },
                onOpen = { onOpenProvider(SyncProvider.YoutubeMusic) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            AccountCard(
                provider = SyncProvider.Spotify,
                row = rows.firstOrNull { it.provider == SyncProvider.Spotify },
                onOpen = { onOpenProvider(SyncProvider.Spotify) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountCard(
                provider = SyncProvider.AppleMusic,
                row = rows.firstOrNull { it.provider == SyncProvider.AppleMusic },
                onOpen = { onOpenProvider(SyncProvider.AppleMusic) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * Baris memanjang penuh untuk Pustaka: dua akun (Spotify, YouTube Music) bersusun, tiap baris = foto akun + nama +
 * "Connected as ..." + panah. Ketuk membuka daftar playlist akun itu ([onOpen]); gaya kartu sama dengan [AccountCardsSection].
 */
@Composable
fun AccountLinkRows(
    rows: List<AccountRow>,
    onOpen: (SyncProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SyncProvider.Spotify, SyncProvider.YoutubeMusic, SyncProvider.AppleMusic).forEach { p ->
            AccountLinkRow(p, rows.firstOrNull { it.provider == p }, { onOpen(p) })
        }
    }
}

@Composable
private fun AccountLinkRow(
    provider: SyncProvider,
    row: AccountRow?,
    onOpen: () -> Unit,
) {
    val c = MvTheme.colors
    val signedIn = row?.signedIn == true
    val needs = row?.needsLogin == true
    val shape = MvTheme.shapes.card
    val tint = providerBrandColor(provider).copy(alpha = 0.10f)
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val who = if (signedIn && !needs) row?.name else null
    Row(
        Modifier
            .fillMaxWidth()
            .mvSurface(MvSurfaceRole.Card, shape)
            .background(tint, shape)
            .clip(shape)
            .mvClickable(source, true, onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        ProviderAvatar(provider, if (signedIn && !needs) row?.avatarUrl else null, 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                stringResource(providerNameRes(provider)),
                style = MvTheme.type.button.copy(color = c.ink),
            )
            BasicText(
                if (who != null) {
                    stringResource(R.string.account_connect_connected_as, who)
                } else {
                    stringResource(
                        when {
                            needs -> R.string.account_sync_needs_login
                            signedIn -> R.string.account_sync_signed_in
                            else -> providerDescRes(provider)
                        },
                    )
                },
                style = MvTheme.type.caption.copy(color = if (needs) c.danger else c.inkMuted),
            )
        }
        com.musicverse.app.designsystem.MvIcon(com.musicverse.app.designsystem.MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted)
    }
}

@Composable
private fun AccountCard(
    provider: SyncProvider,
    row: AccountRow?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val signedIn = row?.signedIn == true
    val needs = row?.needsLogin == true
    val shape = MvTheme.shapes.card
    // Nuansa merek di atas permukaan kartu tema (bukan warna tetap), supaya tetap pas di tema terang maupun gelap.
    val tint = providerBrandColor(provider).copy(alpha = 0.10f)
    Column(
        modifier = modifier.mvSurface(MvSurfaceRole.Card, shape).background(tint, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ProviderAvatar(provider, if (signedIn && !needs) row?.avatarUrl else null, 44.dp)
        BasicText(
            stringResource(providerNameRes(provider)),
            style = MvTheme.type.button.copy(color = c.ink),
            modifier = Modifier.padding(top = 8.dp),
        )
        val who = if (signedIn && !needs) row?.name else null
        BasicText(
            if (who != null) {
                stringResource(R.string.account_connect_connected_as, who)
            } else {
                stringResource(
                    when {
                        needs -> R.string.account_sync_needs_login
                        signedIn -> R.string.account_sync_signed_in
                        else -> providerDescRes(provider)
                    },
                )
            },
            style = MvTheme.type.caption.copy(color = if (needs) c.danger else c.inkMuted),
            modifier = Modifier.weight(1f),
        )
        MvButton(
            text =
                stringResource(
                    when {
                        needs -> R.string.account_sync_sign_in_again
                        signedIn -> R.string.settings_account_manage
                        else -> providerConnectRes(provider)
                    },
                ),
            // Belum masuk = layar Connect; sudah masuk = layar Connected (Disconnect).
            onClick = onOpen,
            variant = MvButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

/** Tanda YouTube Music: cakram merah, cincin putih, segitiga putar. Digambar sendiri (tanpa berkas gambar merek). */
@Composable
internal fun YoutubeMusicMark(diameter: Dp) {
    Canvas(Modifier.size(diameter)) {
        val r = size.minDimension / 2f
        val mid = Offset(r, r)
        drawCircle(YoutubeRed, r, mid)
        drawCircle(Color.White, r * 0.74f, mid, style = Stroke(width = r * 0.07f))
        val play =
            Path().apply {
                moveTo(mid.x - r * 0.2f, mid.y - r * 0.32f)
                lineTo(mid.x + r * 0.36f, mid.y)
                lineTo(mid.x - r * 0.2f, mid.y + r * 0.32f)
                close()
            }
        drawPath(play, Color.White)
    }
}

/** Tanda Apple Music: cakram merah dengan not musik putih. Digambar sendiri (tanpa berkas gambar merek). */
@Composable
internal fun AppleMusicMark(diameter: Dp) {
    Canvas(Modifier.size(diameter)) {
        val r = size.minDimension / 2f
        val mid = Offset(r, r)
        drawCircle(AppleRed, r, mid)
        // Not: kepala (cakram) kiri bawah, tangkai tegak, bendera ke kanan atas.
        val headR = r * 0.17f
        val head = Offset(mid.x - r * 0.14f, mid.y + r * 0.34f)
        drawCircle(Color.White, headR, head)
        val stemX = head.x + headR * 0.85f
        val top = mid.y - r * 0.42f
        drawLine(Color.White, Offset(stemX, head.y), Offset(stemX, top), strokeWidth = r * 0.1f, cap = StrokeCap.Round)
        val flag =
            Path().apply {
                moveTo(stemX, top)
                quadraticBezierTo(stemX + r * 0.3f, top + r * 0.05f, stemX + r * 0.3f, top + r * 0.34f)
                quadraticBezierTo(stemX + r * 0.18f, top + r * 0.2f, stemX, top + r * 0.2f)
                close()
            }
        drawPath(flag, Color.White)
    }
}

/** Tanda Spotify: cakram hijau dengan tiga lengkung gelap. */
@Composable
internal fun SpotifyMark(diameter: Dp) {
    Canvas(Modifier.size(diameter)) {
        val r = size.minDimension / 2f
        val mid = Offset(r, r)
        drawCircle(SpotifyGreen, r, mid)
        val ink = Color(0xFF121212)
        // (setengah lebar, tinggi lengkung, posisi y relatif, tebal garis) dalam satuan jari-jari.
        listOf(
            floatArrayOf(0.56f, 0.28f, -0.22f, 0.15f),
            floatArrayOf(0.46f, 0.22f, 0.06f, 0.12f),
            floatArrayOf(0.36f, 0.17f, 0.31f, 0.10f),
        ).forEach { (half, rise, y, w) ->
            val path =
                Path().apply {
                    moveTo(mid.x - r * half, mid.y + r * y)
                    quadraticBezierTo(mid.x, mid.y + r * (y - rise), mid.x + r * half, mid.y + r * y)
                }
            drawPath(path, ink, style = Stroke(width = r * w, cap = StrokeCap.Round))
        }
    }
}

/** Tanda penyedia (YouTube Music merah / Spotify hijau) untuk layar Connect, login, dan Connected. */
@Composable
internal fun ProviderMark(
    provider: SyncProvider,
    diameter: Dp,
) {
    when (provider) {
        SyncProvider.YoutubeMusic -> YoutubeMusicMark(diameter)
        SyncProvider.Spotify -> SpotifyMark(diameter)
        SyncProvider.AppleMusic -> AppleMusicMark(diameter)
    }
}

/**
 * Foto akun bulat dengan lencana penyedia di pojok kanan bawah (seperti di aplikasi acuan). Tanpa [avatarUrl] (atau
 * gagal dimuat) yang tampil hanya tanda penyedia.
 */
@Composable
internal fun ProviderAvatar(
    provider: SyncProvider,
    avatarUrl: String?,
    diameter: Dp,
) {
    if (avatarUrl.isNullOrBlank()) {
        ProviderMark(provider, diameter)
        return
    }
    val badge = diameter * 0.45f
    androidx.compose.foundation.layout.Box(Modifier.size(diameter)) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(diameter).clip(androidx.compose.foundation.shape.CircleShape).background(MvTheme.colors.inkMuted.copy(alpha = 0.2f)),
        ) {
            com.musicverse.app.ui.image.RemoteImage(avatarUrl, Modifier.size(diameter))
        }
        androidx.compose.foundation.layout.Box(
            Modifier
                .align(androidx.compose.ui.Alignment.BottomEnd)
                .size(badge + 4.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(MvTheme.colors.bg),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { ProviderMark(provider, badge) }
    }
}

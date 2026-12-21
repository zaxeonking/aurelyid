package com.musicverse.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvPopIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.mvLiquidGlass
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.shell.MvHideShellHeader
import com.musicverse.shared.navigation.ShellMetrics
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.MvLogoMark

/**
 * Layar masuk PENUH (menutupi seluruh aplikasi, tanpa bilah bawah): Google lewat Credential Manager + Firebase Auth.
 * Google sendiri yang menampilkan lembar izin ("MusicVerse ingin melihat nama, email, dan foto profilmu"); setelah
 * berhasil [onClose] dipanggil dan pengguna kembali ke halaman Akun untuk mengedit profilnya.
 * Latar Bumi memakai warna tema aktif.
 */
@Composable
fun AccountGoogleLoginScreen(
    model: AccountAuthModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onSuccess: () -> Unit = {},
) {
    // Selalu gelap seperti angkasa, apa pun tema (aksen tetap ikut tema).
    com.musicverse.app.designsystem.MvDarkScope { LoginBody(model, onClose, onSuccess, modifier) }
}

@Composable
private fun LoginBody(
    model: AccountAuthModel,
    onClose: () -> Unit,
    onSuccess: () -> Unit,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val ui by model.ui.collectAsState()
    // Saat proses masuk berjalan, tombol kembali sistem tidak menutup layar.
    BackHandler(enabled = !ui.busy, onBack = onClose)
    // Header aplikasi (logo + gear) disembunyikan; bilah atas layar ini (X + judul) menggantikannya.
    MvHideShellHeader()

    Box(modifier.fillMaxSize().background(c.bg)) {
        // Bumi naik pelan dari bawah + memudar masuk saat layar dibuka.
        val reduce = MvTheme.motion.reduce
        val rise = remember { Animatable(if (reduce) 1f else 0f) }
        LaunchedEffect(Unit) { if (!reduce) rise.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        AccountEarthHero(
            Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    alpha = rise.value
                    translationY = (1f - rise.value) * 80.dp.toPx()
                },
            height = 560.dp,
            horizon = 0.60f,
            atBottom = true,
        )

        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AccountTopBar(icon = MvIcons.Close, iconDescription = stringResource(R.string.acct_close), enabled = !ui.busy, onClick = onClose, bleed = 22.dp - EDGE_INSET)

            Spacer(Modifier.height(56.dp))
            // Logo: muncul "pop", lalu melayang naik-turun pelan dengan cincin aksen yang berdenyut.
            val idle = rememberInfiniteTransition(label = "loginLogo")
            val float by idle.animateFloat(
                0f,
                1f,
                infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "float",
            )
            Box(
                Modifier
                    .mvPopIn(0.7f)
                    .graphicsLayer { if (!reduce) translationY = (float - 0.5f) * 8.dp.toPx() }
                    .size(96.dp)
                    .background(c.bg.copy(alpha = 0.55f), CircleShape)
                    .border(2.dp, c.accent.copy(alpha = if (reduce) 0.55f else 0.4f + 0.35f * float), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                com.musicverse.app.designsystem.Bloub(com.musicverse.app.designsystem.BloubMood.Idle, size = 66.dp, body = c.accent, eye = c.bg, playful = true)
            }
            BasicText(
                stringResource(R.string.acct_login_title),
                style = MvTheme.type.pageTitle.copy(color = c.ink, textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 24.dp).mvIn(1),
            )
            BasicText(
                stringResource(R.string.acct_login_subtitle),
                style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 10.dp, bottom = 26.dp).mvIn(2),
            )

            val googleSource = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .mvIn(3)
                    .mvPressScale(googleSource)
                    .mvLiquidGlass(MvTheme.shapes.control)
                    .clickable(interactionSource = googleSource, indication = null, role = Role.Button, enabled = !ui.busy) { model.signIn(context, context.getString(com.musicverse.app.R.string.default_web_client_id), onSuccess) }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Tanda "G" dibuat netral supaya tombol mengikuti setiap tema MusicVerse. Isi berganti memudar saat menghubungkan.
                val swapMs = MvTheme.motion.ms(200)
                AnimatedContent(
                    targetState = ui.busy,
                    transitionSpec = { fadeIn(tween(swapMs)).togetherWith(fadeOut(tween(swapMs))) },
                    label = "googleBusy",
                ) { busy ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) {
                            com.musicverse.app.designsystem.MvLoadingDots(dot = 5.dp, gap = 4.dp)
                            BasicText("   " + stringResource(R.string.acct_connecting), style = MvTheme.type.button.copy(color = c.inkMuted))
                        } else {
                            BasicText("G", style = MvTheme.type.sectionTitle.copy(color = c.ink, fontWeight = FontWeight.Bold))
                            BasicText("   " + stringResource(R.string.acct_continue_google), style = MvTheme.type.button.copy(color = c.ink))
                        }
                    }
                }
            }
            BasicText(
                stringResource(R.string.acct_login_perm),
                style = loginCaption(),
                modifier = Modifier.padding(top = 14.dp, start = 8.dp, end = 8.dp).mvIn(4),
            )
            MvNoticePopup(
                value = ui.message,
                ok = { ui.messageOk },
                text = { it },
                onDismiss = model::consumeMessage,
            )
            BasicText(
                stringResource(R.string.acct_login_terms),
                style = loginCaption(),
                modifier = Modifier.padding(top = 10.dp, start = 8.dp, end = 8.dp).mvIn(5),
            )
            // Tombol "Explore" dinaikkan tepat di bawah teks syarat (bukan menempel di dasar layar) supaya tidak
            // bertabrakan dengan tombol Home melayang di pojok kiri-bawah.
            Spacer(Modifier.height(22.dp))
            val exploreSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .mvIn(6)
                    .mvPressScale(exploreSource)
                    // Posisi barunya dekat pendar tepi Bumi yang terang: lapisan gelap tipis menjaga teks tetap terbaca.
                    .clip(MvTheme.shapes.control)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .mvLiquidGlass(MvTheme.shapes.control)
                    .clickable(interactionSource = exploreSource, indication = null, role = Role.Button, enabled = !ui.busy, onClick = onClose)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(stringResource(R.string.acct_explore), style = MvTheme.type.button.copy(color = c.ink))
            }
        }
    }
}

/**
 * Bilah atas layar Akun (menggantikan header aplikasi): tombol bulat liquid glass di kiri + judul "MusicVerse Account"
 * berukuran sama dengan nama "MusicVerse" di header. Tingginya sama dengan header aplikasi.
 */
@Composable
internal fun AccountTopBar(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Padding horizontal induk yang "dibuang" supaya tombol menempel di pojok kiri layar (sisa jarak = [EDGE_INSET]). */
    bleed: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val c = MvTheme.colors
    Box(
        modifier
            .layout { measurable, constraints ->
                val b = bleed.roundToPx()
                val w = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * b else constraints.maxWidth
                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-b, 0) }
            }
            .fillMaxWidth()
            .heightIn(min = ShellMetrics.MOBILE_HEADER_MIN_HEIGHT_DP.dp)
            .padding(horizontal = EDGE_INSET),
    ) {
        val source = remember { MutableInteractionSource() }
        // Tombol kembali/tutup: pojok kiri.
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(42.dp)
                .mvPressScale(source)
                .mvLiquidGlass(CircleShape)
                .clickable(interactionSource = source, indication = null, role = Role.Button, enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(icon, contentDescription = iconDescription, tint = c.ink)
        }
        // Judul: tepat di tengah layar, tidak tergantung lebar tombol.
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Aurely") }
                withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(" Account") }
            },
            style = MvTheme.type.sectionTitle.copy(fontSize = 19.sp, lineHeight = 1.em, color = c.ink, letterSpacing = (-0.3).sp, textAlign = TextAlign.Center),
            maxLines = 1,
            // Sisakan ruang selebar tombol + jarak di kiri-kanan supaya judul tidak pernah menempel ke tombol.
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
        )
    }
}

/** Jarak tombol kembali/tutup dari tepi kiri layar. */
internal val EDGE_INSET = 12.dp

/**
 * Teks kecil layar masuk (izin Google + Terms). Duduk di dekat cakrawala Bumi yang terang, jadi dibuat lebih terang
 * dari inkMuted dan diberi bayangan gelap lembut supaya tetap terbaca di atas pendar emas.
 */
@Composable
private fun loginCaption(): androidx.compose.ui.text.TextStyle {
    val c = MvTheme.colors
    return MvTheme.type.caption.copy(
        color = c.ink.copy(alpha = 0.88f),
        textAlign = TextAlign.Center,
        shadow = androidx.compose.ui.graphics.Shadow(
            color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f),
            offset = androidx.compose.ui.geometry.Offset(0f, 1f),
            blurRadius = 10f,
        ),
    )
}

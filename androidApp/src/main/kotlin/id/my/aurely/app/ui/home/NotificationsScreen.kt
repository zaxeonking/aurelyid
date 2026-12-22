package id.my.aurely.app.ui.home

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.Bloub
import id.my.aurely.app.designsystem.BloubMood
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.mvTap
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.notify.NotificationInbox
import id.my.aurely.app.shell.ShellIcons

/** Dipasang sekali di akar: menampilkan halaman Notifikasi saat diminta (lonceng atau ketukan notifikasi). */
@Composable
fun NotificationsHost() {
    val request by NotificationInbox.request.collectAsState()
    request?.let { key -> NotificationsScreen(key, onClose = { NotificationInbox.request.value = null }) }
}

/** Halaman Notifikasi layar penuh: daftar, atau detail satu pesan bila [key] cocok dengan sebuah entri. */
@Composable
private fun NotificationsScreen(key: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val all by remember { NotificationInbox.items(context) }.collectAsState()
    LaunchedEffect(Unit) { NotificationInbox.importActive(context) }
    val uid = remember { runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull() }
    val list = all.filter { it.uid == null || it.uid == uid }
    val detail = list.firstOrNull { it.key == key }
    // Kembali dari detail = ke daftar; dari daftar = tutup.
    val back = { if (detail != null) NotificationInbox.request.value = "" else onClose() }

    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let {
                it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(it, false)
                it.setDimAmount(0f)
            }
        }
        // Jendela Dialog memakai kepadatan asli; pasang lagi kepadatan tema (ukuran UI).
        CompositionLocalProvider(LocalDensity provides density) {
            val c = MvTheme.colors
            Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MvIconButton(ShellIcons.ArrowLeft, stringResource(R.string.action_close), onClick = back)
                    BasicText(
                        stringResource(R.string.home_notifications),
                        style = MvTheme.type.sectionTitle.copy(color = c.ink),
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    if (detail == null && list.isNotEmpty()) {
                        MvPill(text = stringResource(R.string.home_notifications_clear), onClick = { NotificationInbox.clear(context) })
                    }
                }
                if (detail != null) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BasicText(detail.title, style = MvTheme.type.sectionTitle.copy(color = c.ink))
                        BasicText(
                            DateUtils.formatDateTime(context, detail.atMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR),
                            style = MvTheme.type.caption.copy(color = c.inkFaint),
                        )
                        if (detail.body.isNotEmpty()) BasicText(detail.body, style = MvTheme.type.body.copy(color = c.ink))
                        detail.route?.let { route ->
                            MvPill(
                                text = stringResource(R.string.home_notifications_open),
                                onClick = {
                                    onClose()
                                    if (route.startsWith(Friends.ROUTE_PREFIX)) {
                                        Friends.screen.value = route.removePrefix(Friends.ROUTE_PREFIX)
                                        return@MvPill
                                    }
                                    context.startActivity(
                                        Intent(context, MainActivity::class.java)
                                            .setAction(Intent.ACTION_VIEW)
                                            .setData(Uri.parse(route))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                                    )
                                },
                            )
                        }
                    }
                } else if (list.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    ) {
                        Bloub(BloubMood.Idle, size = 72.dp, eye = c.bg, playful = true)
                        BasicText(
                            stringResource(R.string.home_notifications_empty),
                            style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                        )
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list, key = { it.key }) { n ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(MvTheme.shapes.card)
                                    .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card)
                                    .mvTap { NotificationInbox.request.value = n.key }
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                BasicText(n.title, style = MvTheme.type.bodyMedium.copy(color = c.ink))
                                if (n.body.isNotEmpty()) BasicText(n.body, maxLines = 2, style = MvTheme.type.body.copy(color = c.inkMuted))
                                BasicText(
                                    DateUtils.getRelativeTimeSpanString(n.atMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                                    style = MvTheme.type.caption.copy(color = c.inkFaint),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

package id.my.aurely.app

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.LaunchedEffect
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.my.aurely.app.appearance.AppearancePrefs
import id.my.aurely.app.designsystem.MvRefreshRate
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.RouteCodec
import id.my.aurely.shared.together.parseTogetherLink
import id.my.aurely.shared.share.parseShareLink

class MainActivity : ComponentActivity() {
    private var pendingLink by mutableStateOf<PendingLink?>(null)

    private val audioPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            (application as AurelyApp).audioPermissionRequester.onResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        id.my.aurely.app.friends.Friends.start(this)
        id.my.aurely.app.roles.Roles.start(this)
        id.my.aurely.app.appearance.MvSystemBars.applyAppDefault(window)
        MvRefreshRate.request(this)
        AppearancePrefs.savedBg(this)?.let { window.setBackgroundDrawable(ColorDrawable(it)) }
        if (savedInstanceState == null) {
            id.my.aurely.app.friends.Friends.screen.value = null
            id.my.aurely.app.feedback.OfficialChatApi.open.value = false
            pendingLink = linkFrom(intent)
            openNotification(intent)
        }
        (application as AurelyApp).audioPermissionRequester.attach(audioPermission)
        setContent {
            LaunchedEffect(Unit) {
                val app = application as AurelyApp
                if (app.firstOpenForVersion || pendingLink?.openPlayer != true) app.startup.splashDone.first { it }
                app.playbackHost.restoreSession()
            }
            AppRoot(
                app = application as AurelyApp,
                pendingLink = pendingLink,
                onLinkConsumed = { pendingLink = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLink = linkFrom(intent)
        openNotification(intent)
        (pendingLink?.route as? AppRoute.ImportShare)?.let { (application as AurelyApp).importShareModel.recheck(it.code) }
    }

    private fun openNotification(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(id.my.aurely.app.push.PushNotifier.EXTRA_FRIEND)
            ?.takeIf { id.my.aurely.app.friends.Friends.isCode(it) }
            ?.let { id.my.aurely.app.friends.Friends.screen.value = it }
        if (intent.action == id.my.aurely.app.push.PushNotifier.ACTION_OPEN_OFFICIAL) {
            id.my.aurely.app.feedback.OfficialChatApi.open.value = true
        }
        if (intent.action == Intent.ACTION_VIEW) {
            intent.dataString?.let(id.my.aurely.app.friends.Collabs::parseLink)?.let(id.my.aurely.app.friends.Collabs::invited)
            intent.dataString?.let(id.my.aurely.app.friends.Friends::parseLink)?.let { id.my.aurely.app.friends.Friends.screen.value = "person:$it" }
        }
        intent.getStringExtra(id.my.aurely.app.push.PushNotifier.EXTRA_JOIN_ROOM)
            ?.takeIf { intent.getStringExtra(id.my.aurely.app.push.PushNotifier.EXTRA_JOIN_TOKEN) == id.my.aurely.app.push.PushNotifier.joinToken(this) }
            ?.let {
            id.my.aurely.app.friends.Friends.joinRequest.value = it
        }
        intent.getStringExtra(id.my.aurely.app.notify.NotificationInbox.EXTRA_KEY)?.let {
            id.my.aurely.app.notify.NotificationInbox.request.value = it
        }
    }

    private fun linkFrom(intent: Intent?): PendingLink? {
        if (intent == null) return null
        val togetherCode = if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let(::parseTogetherLink) else null
        val route =
            if (
                intent.action == Intent.ACTION_VIEW && togetherCode == null && intent.dataString?.let(id.my.aurely.app.friends.Collabs::parseLink) == null &&
                intent.dataString?.let(id.my.aurely.app.friends.Friends::parseLink) == null
            ) {
                intent.dataString?.let { raw ->
                    parseShareLink(raw)?.let { AppRoute.ImportShare(it) } ?: RouteCodec.parse(raw)
                }
            } else {
                null
            }
        val openLyrics = intent.getBooleanExtra(EXTRA_OPEN_LYRICS, false)
        val openPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false) || openLyrics
        return if (route == null && togetherCode == null && !openPlayer) null else PendingLink(route, openPlayer, openLyrics, togetherCode)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        id.my.aurely.app.roles.Roles.refresh()
        MvRefreshRate.request(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) id.my.aurely.app.appearance.MvSystemBars.applyAppDefault(window)
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        val status = (application as AurelyApp).playbackHost.snapshot.value.state.status
        val playing =
            status == id.my.aurely.shared.domain.player.PlaybackStatus.Playing ||
                status == id.my.aurely.shared.domain.player.PlaybackStatus.Loading ||
                status == id.my.aurely.shared.domain.player.PlaybackStatus.Resolving
        id.my.aurely.app.appearance.LauncherIcons(this).applyPending(playing)
    }

    override fun onDestroy() {
        (application as AurelyApp).sessionSnapshot.flushNow()
        (application as AurelyApp).audioPermissionRequester.detach()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "id.my.aurely.app.OPEN_PLAYER"

        const val EXTRA_OPEN_LYRICS = "id.my.aurely.app.OPEN_LYRICS"

        @Volatile
        var resumed: Boolean = false
            private set
    }
}

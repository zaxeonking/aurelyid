package id.my.aurely.app.ui.settings

import android.text.format.DateUtils
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.feedback.OfficialChatApi
import id.my.aurely.app.feedback.OfficialMessage
import id.my.aurely.app.feedback.OfficialSend
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.app.shell.ShellIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_TEXT = 2000
private const val REFRESH_MS = 10_000L

@Composable
fun OfficialChatHost() {
    val open by OfficialChatApi.open.collectAsState()
    if (!open) return
    val density = LocalDensity.current
    val close = { OfficialChatApi.open.value = false }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let {
                it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(it, false)
                it.setDimAmount(0f)
            }
        }
        CompositionLocalProvider(LocalDensity provides density) { OfficialChatScreen(close) }
    }
}

@Composable
private fun OfficialChatScreen(onClose: () -> Unit) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uid = remember { runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull() }
    var messages by remember { mutableStateOf<List<OfficialMessage>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    suspend fun refresh() {
        val next = OfficialChatApi.messages()
        failed = next == null
        if (next != null) messages = next
    }

    LaunchedEffect(uid) {
        while (uid != null) {
            refresh()
            delay(REFRESH_MS)
        }
    }

    Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MvIconButton(ShellIcons.ArrowLeft, stringResource(R.string.action_close), onClick = onClose)
            BasicText(
                stringResource(R.string.official_chat_name),
                style = MvTheme.type.sectionTitle.copy(color = c.ink),
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        val list = messages.orEmpty()
        if (list.isEmpty()) {
            val note =
                when {
                    uid == null -> R.string.official_chat_sign_in
                    messages != null -> R.string.official_chat_empty
                    failed -> R.string.official_chat_load_failed
                    else -> R.string.official_chat_loading
                }
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                BasicText(stringResource(note), style = MvTheme.type.body.copy(color = c.inkMuted))
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(list.asReversed(), key = { it.id }) { message ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (message.fromAdmin) Alignment.CenterStart else Alignment.CenterEnd) {
                        Column(
                            Modifier
                                .widthIn(max = 300.dp)
                                .mvSurface(if (message.fromAdmin) MvSurfaceRole.Card else MvSurfaceRole.Raised, MvTheme.shapes.surface, solid = true)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicText(message.text, style = MvTheme.type.body.copy(color = c.ink))
                            BasicText(
                                DateUtils.formatDateTime(context, message.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME),
                                style = MvTheme.type.caption.copy(color = c.inkFaint),
                            )
                        }
                    }
                }
            }
        }
        if (uid == null || messages == null) return@Column
        error?.let { BasicText(stringResource(it), style = MvTheme.type.caption.copy(color = c.ink), modifier = Modifier.padding(horizontal = 16.dp)) }
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp, max = 140.dp)
                    .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control, solid = true)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) {
                    BasicText(stringResource(R.string.official_chat_input), style = MvTheme.type.rowTitle.copy(color = c.inkFaint))
                }
                BasicTextField(
                    value = draft,
                    onValueChange = {
                        draft = it.take(MAX_TEXT)
                        error = null
                    },
                    textStyle = MvTheme.type.rowTitle.copy(color = c.ink),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            MvButton(
                text = stringResource(R.string.official_chat_send),
                onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty() && !sending) {
                        sending = true
                        error = null
                        scope.launch {
                            when (OfficialChatApi.send(text)) {
                                OfficialSend.Sent -> {
                                    if (draft.trim() == text) draft = ""
                                    refresh()
                                }
                                OfficialSend.TooMany -> error = R.string.official_chat_too_many
                                OfficialSend.Blocked -> error = R.string.official_chat_blocked
                                OfficialSend.Failed -> error = R.string.official_chat_send_failed
                            }
                            sending = false
                        }
                    }
                },
                enabled = !sending && draft.isNotBlank(),
                loading = sending,
            )
        }
    }
}

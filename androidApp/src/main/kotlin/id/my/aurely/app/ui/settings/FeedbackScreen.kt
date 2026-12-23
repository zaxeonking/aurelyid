package id.my.aurely.app.ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvBlockCompactTitle
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvChip
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.feedback.FeedbackApi
import id.my.aurely.app.feedback.FeedbackItem
import id.my.aurely.app.feedback.FeedbackResult
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val MAX_MESSAGE = 1000
private const val MAX_CONTACT = 120

private enum class FeedbackKind(val label: Int, val tag: String) {
    Suggestion(R.string.feedback_kind_suggestion, "Saran"),
    Review(R.string.feedback_kind_review, "Ulasan"),
    Bug(R.string.feedback_kind_bug, "Laporan bug"),
}

@Composable
internal fun FeedbackScreen(
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf(FeedbackKind.Suggestion) }
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var message by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var history by remember { mutableStateOf<List<FeedbackItem>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    val signedIn = FeedbackApi.signedIn

    BackHandler(onBack = onUp)
    MvBlockCompactTitle()
    LaunchedEffect(reload, signedIn) {
        history = if (signedIn) FeedbackApi.mine() ?: history else emptyList()
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.feedback_title))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackKind.entries.forEach { MvChip(stringResource(it.label), selected = kind == it, onClick = { kind = it }) }
        }
        if (kind == FeedbackKind.Review) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..5).forEach { value -> MvChip("$value \u2605", selected = rating == value, onClick = { rating = value }, modifier = Modifier.weight(1f)) }
            }
        }
        FeedbackField(
            value = message,
            onValueChange = {
                message = it.take(MAX_MESSAGE)
                status = null
            },
            placeholder = stringResource(R.string.feedback_message_hint),
            multiline = true,
        )
        FeedbackField(
            value = contact,
            onValueChange = { contact = it.take(MAX_CONTACT) },
            placeholder = stringResource(R.string.feedback_contact_hint),
            multiline = false,
        )
        BasicText(
            stringResource(if (signedIn) R.string.feedback_note_signed_in else R.string.feedback_note_guest),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
        )
        MvButton(
            text = stringResource(R.string.feedback_send),
            onClick = {
                if (message.trim().length < 5) {
                    status = R.string.feedback_too_short
                } else if (kind == FeedbackKind.Review && rating == 0) {
                    status = R.string.feedback_need_rating
                } else {
                    val lines = mutableListOf("[${kind.tag}] ${message.trim()}")
                    if (kind == FeedbackKind.Review) lines += "Nilai: $rating/5"
                    lines += "Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
                    sending = true
                    status = null
                    scope.launch {
                        val result = FeedbackApi.send(lines.joinToString("\n"), contact.trim())
                        sending = false
                        status =
                            when (result) {
                                FeedbackResult.Sent -> R.string.feedback_sent
                                FeedbackResult.TooMany -> R.string.feedback_too_many
                                FeedbackResult.Failed -> R.string.feedback_failed
                            }
                        if (result == FeedbackResult.Sent) {
                            message = ""
                            rating = 0
                            reload++
                        }
                    }
                }
            },
            enabled = !sending,
            loading = sending,
            modifier = Modifier.fillMaxWidth(),
        )
        status?.let { BasicText(stringResource(it), style = MvTheme.type.caption.copy(color = c.ink)) }
        if (history.isNotEmpty()) {
            BasicText(stringResource(R.string.feedback_history), style = MvTheme.type.button.copy(color = c.ink))
            history.forEach { item ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(DateFormat.getDateInstance().format(Date(item.at)), style = MvTheme.type.caption.copy(color = c.inkMuted))
                    BasicText(item.message, style = MvTheme.type.caption.copy(color = c.inkMuted))
                    BasicText(
                        item.reply?.let { stringResource(R.string.feedback_reply, it) } ?: stringResource(R.string.feedback_no_reply),
                        style = MvTheme.type.rowTitle.copy(color = c.ink),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    multiline: Boolean,
) {
    val c = MvTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (multiline) 140.dp else 48.dp)
            .mvSurface(MvSurfaceRole.Raised, if (multiline) MvTheme.shapes.card else MvTheme.shapes.control, solid = true)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            BasicText(placeholder, style = MvTheme.type.rowTitle.copy(color = c.inkFaint))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = !multiline,
            textStyle = MvTheme.type.rowTitle.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = if (multiline) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

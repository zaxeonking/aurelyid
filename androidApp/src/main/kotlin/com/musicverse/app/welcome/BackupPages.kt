package com.musicverse.app.welcome

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.ProfileAvatar
import com.musicverse.app.ui.image.rememberAccountProfile
import java.text.DateFormat
import java.util.Date

private sealed interface BackupCheck {
    data object Checking : BackupCheck

    data object Failed : BackupCheck

    /** [atMs] 0 = cadangan ada tetapi waktunya tidak terbaca. */
    data class Found(
        val atMs: Long,
    ) : BackupCheck
}

/**
 * Cek cadangan sesudah login, lalu "Welcome Back" hanya bila cadangannya terbukti ada.
 * Tidak ada cadangan = [onNone] tanpa tampil apa-apa.
 */
@Composable
internal fun WelcomeBackPage(
    app: MusicVerseApp,
    onNone: () -> Unit,
    onRestore: () -> Unit,
    onLater: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var check by remember { mutableStateOf<BackupCheck>(BackupCheck.Checking) }
    val none by rememberUpdatedState(onNone)
    LaunchedEffect(attempt) {
        check = BackupCheck.Checking
        val gateway = app.cloudBackupGateway
        if (!gateway.configured) {
            none()
            return@LaunchedEffect
        }
        // null = gagal cek; latestAtMs null = belum ada cadangan.
        val info = gateway.info()
        val latest = info?.latestAtMs
        when {
            info == null -> check = BackupCheck.Failed
            latest == null -> none()
            else -> check = BackupCheck.Found(latest)
        }
    }

    when (val state = check) {
        BackupCheck.Checking -> {
            com.musicverse.app.designsystem.MvLoadingDots()
            Body(stringResource(R.string.ob_check_body))
            Spacer(Modifier.height(24.dp))
            // Jaringan bisa sangat lambat: pengguna tidak boleh tertahan.
            SecondaryButton(R.string.ob_continue, onLater = none)
        }
        BackupCheck.Failed -> {
            Badge(CloudIcon)
            Title(stringResource(R.string.ob_check_failed_title))
            Body(stringResource(R.string.ob_check_failed_body))
            Spacer(Modifier.height(24.dp))
            MvButton(
                text = stringResource(R.string.ob_retry),
                onClick = { attempt++ },
                modifier = Modifier.fillMaxWidth(),
                large = true,
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(R.string.ob_continue, onLater = none)
        }
        is BackupCheck.Found -> {
            val account = rememberAccountProfile()
            if (account != null) {
                ProfileAvatar(photoUrl = account.photoUrl, name = account.name, size = 96.dp, localUri = account.localAvatar)
            }
            Badge(MvIcons.CheckCircle)
            Title(stringResource(R.string.ob_back_title))
            if (account != null && !account.loading) Body(account.name)
            val date =
                remember(state.atMs) {
                    state.atMs.takeIf { it > 0L }
                        ?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }
                }
            Body(if (date != null) stringResource(R.string.ob_back_date, date) else stringResource(R.string.ob_back_no_date))
            Spacer(Modifier.height(24.dp))
            MvButton(
                text = stringResource(R.string.ob_back_restore),
                onClick = onRestore,
                modifier = Modifier.fillMaxWidth(),
                large = true,
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(R.string.ob_back_later, onLater = onLater)
        }
    }
}

@Composable
internal fun RestorePage(
    app: MusicVerseApp,
    onDone: () -> Unit,
    onSkip: () -> Unit,
) {
    val state by app.onboardingRestore.state.collectAsState()
    LaunchedEffect(Unit) { app.onboardingRestore.start() }
    when (val s = state) {
        RestoreState.Idle, RestoreState.Running -> {
            com.musicverse.app.designsystem.MvLoadingDots()
            Badge(DownloadIcon)
            Title(stringResource(R.string.ob_restore_title))
            Body(stringResource(R.string.ob_restore_body))
        }
        RestoreState.Failed -> {
            Badge(CloudIcon)
            Title(stringResource(R.string.ob_restore_failed_title))
            Body(stringResource(R.string.ob_restore_failed_body))
            Spacer(Modifier.height(24.dp))
            MvButton(
                text = stringResource(R.string.ob_retry),
                onClick = { app.onboardingRestore.start() },
                modifier = Modifier.fillMaxWidth(),
                large = true,
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(R.string.ob_restore_skip, onLater = onSkip)
        }
        is RestoreState.Done -> {
            MvIcon(MvIcons.CheckCircle, contentDescription = null, tint = MvTheme.colors.accent, size = 72.dp)
            Title(stringResource(R.string.ob_restore_done))
            s.summary?.let {
                Body(stringResource(R.string.ob_restore_summary, it.myPlaylists, it.savedPlaylists))
            }
            Spacer(Modifier.height(24.dp))
            MvButton(
                text = stringResource(R.string.welcome_next),
                onClick = onDone,
                modifier = Modifier.fillMaxWidth(),
                large = true,
            )
        }
    }
}

@Composable
private fun SecondaryButton(
    text: Int,
    onLater: () -> Unit,
) {
    MvButton(
        text = stringResource(text),
        onClick = onLater,
        modifier = Modifier.fillMaxWidth(),
        variant = MvButtonVariant.Secondary,
    )
}

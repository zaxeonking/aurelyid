package com.musicverse.app.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvConfirmDialog
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.search.BackPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Layar `/settings/backup` (legacy `BackupPage`): buat cadangan ke berkas pilihan, pulihkan dari berkas `.json`. */
@Composable
fun BackupScreen(
    model: BackupModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy by model.busy.collectAsState()
    val message by model.message.collectAsState()
    val loggedIn by model.loggedIn.collectAsState()
    val warning by model.smallDataWarning.collectAsState()
    val cloudInfo by model.cloudInfo.collectAsState()
    androidx.compose.runtime.LaunchedEffect(loggedIn) { model.refreshCloudInfo() }
    val context = LocalContext.current
    val c = MvTheme.colors
    var fileName by remember { mutableStateOf("") }
    // Satu flag `busy` untuk semua proses cadangan: catat tombol yang terakhir diketuk supaya titik memuat
    // hanya muncul di tombol itu (tombol lain tetap redup lewat `enabled`).
    var op by remember { mutableIntStateOf(BACKUP_OP_NONE) }

    val saveLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) {
                model.cancelExport()
            } else {
                model.finishExport(fileName) { text -> writeText(context, uri, text) }
            }
        }
    val openLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) model.restore(runCatching { readTextBlocking(context, uri) }.getOrNull())
        }

    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_backup), scroll = scroll)
        val shape = MvTheme.shapes.surface // legacy rounded-lg
        Column(
            modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MvButton(
                text = stringResource(R.string.backup_export),
                enabled = !busy,
                loading = busy && op == BACKUP_OP_EXPORT,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    op = BACKUP_OP_EXPORT
                    model.prepareExport {
                        fileName = backupFileName()
                        saveLauncher.launch(fileName)
                    }
                },
            )
            MvButton(
                text = stringResource(R.string.backup_restore),
                variant = MvButtonVariant.Secondary,
                enabled = !busy,
                loading = busy && op == BACKUP_OP_RESTORE_FILE,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    op = BACKUP_OP_RESTORE_FILE
                    openLauncher.launch(arrayOf("*/*"))
                },
            )
        }
        if (model.cloudAvailable) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(
                    stringResource(R.string.backup_cloud_title),
                    style = MvTheme.type.cardTitle.copy(color = c.ink),
                    modifier = Modifier.semantics { heading() },
                )
                MvButton(
                    text = stringResource(R.string.backup_cloud_upload),
                    enabled = !busy && loggedIn,
                    loading = busy && op == BACKUP_OP_CLOUD_UPLOAD,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        op = BACKUP_OP_CLOUD_UPLOAD
                        model.cloudUpload()
                    },
                )
                MvButton(
                    text = stringResource(R.string.backup_cloud_restore),
                    variant = MvButtonVariant.Secondary,
                    enabled = !busy && loggedIn,
                    loading = busy && op == BACKUP_OP_CLOUD_RESTORE,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        op = BACKUP_OP_CLOUD_RESTORE
                        model.cloudRestore()
                    },
                )
                // Slot kedua: hanya tampil bila memang ada cadangan sebelumnya di cloud.
                if (loggedIn && cloudInfo?.previousAtMs != null) {
                    MvButton(
                        text = stringResource(R.string.backup_cloud_restore_previous),
                        variant = MvButtonVariant.Secondary,
                        enabled = !busy,
                        loading = busy && op == BACKUP_OP_CLOUD_PREVIOUS,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            op = BACKUP_OP_CLOUD_PREVIOUS
                            model.cloudRestorePrevious()
                        },
                    )
                }
                if (loggedIn) {
                    cloudInfo?.let { info ->
                        BasicText(
                            stringResource(
                                R.string.backup_cloud_slots,
                                slotTimeText(info.latestAtMs),
                                slotTimeText(info.previousAtMs),
                            ),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                        )
                    }
                }
                BasicText(
                    stringResource(if (loggedIn) R.string.backup_cloud_hint else R.string.backup_cloud_login_required),
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
            }
            model.auto?.let { auto ->
                val autoStatus by auto.status.collectAsState()
                Column(
                    modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicText(
                        stringResource(R.string.backup_auto_title),
                        style = MvTheme.type.cardTitle.copy(color = c.ink),
                        modifier = Modifier.semantics { heading() },
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        listOf(
                            AutoBackupMode.Off to R.string.backup_auto_off,
                            AutoBackupMode.Daily to R.string.backup_auto_daily,
                            AutoBackupMode.Weekly to R.string.backup_auto_weekly,
                        ).forEach { (mode, label) ->
                            com.musicverse.app.designsystem.MvChip(
                                text = stringResource(label),
                                selected = autoStatus.mode == mode,
                                onClick = { if (loggedIn) auto.setMode(mode) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    val statusText =
                        when {
                            !loggedIn -> stringResource(R.string.backup_cloud_login_required)
                            autoStatus.mode == AutoBackupMode.Off -> null
                            autoStatus.lastSkippedSmall -> stringResource(R.string.backup_auto_skipped)
                            autoStatus.lastOkMs != null -> stringResource(R.string.backup_auto_last, slotTimeText(autoStatus.lastOkMs))
                            else -> stringResource(R.string.backup_auto_never)
                        }
                    statusText?.let {
                        BasicText(
                            it,
                            style = MvTheme.type.caption.copy(color = if (autoStatus.lastSkippedSmall && loggedIn) c.ink else c.inkMuted),
                        )
                    }
                    BasicText(
                        stringResource(R.string.backup_auto_hint),
                        style = MvTheme.type.caption.copy(color = c.inkMuted),
                    )
                }
            }
        }
        warning?.let { w ->
            MvConfirmDialog(
                title = stringResource(R.string.backup_cloud_small_title),
                message =
                    stringResource(
                        R.string.backup_cloud_small_message,
                        w.cloud.savedPlaylists + w.cloud.myPlaylists,
                        w.cloud.plays,
                        w.local.savedPlaylists + w.local.myPlaylists,
                        w.local.plays,
                    ),
                confirmText = stringResource(R.string.backup_cloud_small_restore),
                dismissText = stringResource(R.string.backup_cloud_small_cancel),
                danger = false,
                onConfirm = {
                    op = BACKUP_OP_CLOUD_RESTORE
                    model.restoreInsteadOfReplace()
                },
                onDismiss = model::dismissWarning,
                extraText = stringResource(R.string.backup_cloud_small_replace),
                onExtra = {
                    op = BACKUP_OP_CLOUD_UPLOAD
                    model.replaceAnyway()
                },
            )
        }
        MvNoticePopup(
            value = message,
            ok = { it is BackupMessage.Exported || it is BackupMessage.Restored || it is BackupMessage.CloudUploaded },
            text = { backupMessageText(it) },
            onDismiss = model::dismissMessage,
        )
        BasicText(
            stringResource(R.string.backup_footer),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun backupMessageText(m: BackupMessage): String =
    when (m) {
        is BackupMessage.Exported -> stringResource(R.string.backup_exported, m.name)
        BackupMessage.ExportFailed -> stringResource(R.string.backup_export_failed)
        is BackupMessage.Restored ->
            (
                if (m.duplicates > 0) {
                    stringResource(R.string.backup_restored_dup, m.saved, m.mine, m.plays, m.duplicates)
                } else {
                    stringResource(R.string.backup_restored, m.saved, m.mine, m.plays)
                }
            ) + if (m.settingsRestored) " " + stringResource(R.string.backup_restored_settings) else ""
        is BackupMessage.NotABackup ->
            stringResource(R.string.backup_invalid) + if (m.detail.isBlank()) "" else " [${m.detail}]"
        BackupMessage.ReadFailed -> stringResource(R.string.backup_read_failed)
        is BackupMessage.CloudUploaded -> stringResource(R.string.backup_cloud_uploaded, m.kb)
        BackupMessage.CloudNeedLogin -> stringResource(R.string.backup_cloud_need_login)
        BackupMessage.CloudNone -> stringResource(R.string.backup_cloud_none)
        BackupMessage.CloudTooLarge -> stringResource(R.string.backup_cloud_too_large)
        is BackupMessage.CloudFailed -> stringResource(R.string.backup_cloud_failed) + if (m.detail.isBlank()) "" else " [${m.detail}]"
    }

/** Nama berkas = legacy: `musicverse-backup-YYYYMMDD-HHmm.json`. */
/** Waktu slot cadangan untuk ditampilkan; null = "belum ada", 0 = ada tetapi waktunya tak terbaca. */
@Composable
private fun slotTimeText(ms: Long?): String =
    when {
        ms == null -> stringResource(R.string.backup_cloud_slot_none)
        ms <= 0L -> stringResource(R.string.backup_cloud_slot_unknown)
        else -> java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(ms))
    }

private fun backupFileName(): String =
    "musicverse-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

private suspend fun writeText(
    context: Context,
    uri: android.net.Uri,
    text: String,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

/** Dibaca di thread pemanggil (callback hasil pemilih berkas); berkas cadangan kecil. */
private fun readTextBlocking(
    context: Context,
    uri: android.net.Uri,
): String? = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }

private const val BACKUP_OP_NONE = 0
private const val BACKUP_OP_EXPORT = 1
private const val BACKUP_OP_RESTORE_FILE = 2
private const val BACKUP_OP_CLOUD_UPLOAD = 3
private const val BACKUP_OP_CLOUD_RESTORE = 4
private const val BACKUP_OP_CLOUD_PREVIOUS = 5

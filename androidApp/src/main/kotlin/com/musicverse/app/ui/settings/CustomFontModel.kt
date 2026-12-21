package com.musicverse.app.ui.settings

import android.net.Uri
import com.musicverse.app.designsystem.AssetFontReader
import com.musicverse.app.designsystem.FontPick
import com.musicverse.app.designsystem.FontPreset
import com.musicverse.app.designsystem.UriFontReader
import com.musicverse.shared.designsystem.CustomFontChoice
import com.musicverse.shared.designsystem.CustomFontManager
import com.musicverse.shared.designsystem.FontImportResult
import com.musicverse.shared.designsystem.SfntProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pesan singkat di kartu Font. [ok] menentukan warnanya. */
enum class FontNotice(val ok: Boolean) {
    Applied(true),
    Reset(true),
    NotFont(false),
    CollectionFile(false),
    WebFontFile(false),
    TooLarge(false),
    Unreadable(false),
    Unloadable(false),
    StorageFailed(false),
}

data class CustomFontUiState(
    /** null = font bawaan aplikasi. */
    val choice: CustomFontChoice? = null,
    val busy: Boolean = false,
    val notice: FontNotice? = null,
)

/**
 * Pengaturan > Tema > Font. Logika (periksa, salin, catat, ganti, atur ulang) ada di [CustomFontManager] (shared,
 * diuji); kelas ini hanya membaca `Uri`, memetakan hasil ke pesan, dan menampung status untuk Compose.
 */
class CustomFontModel internal constructor(
    private val scope: CoroutineScope,
    private val manager: CustomFontManager,
    private val reader: UriFontReader,
    private val presets: AssetFontReader? = null,
) {
    private val stateFlow = MutableStateFlow(CustomFontUiState())
    val state: StateFlow<CustomFontUiState> = stateFlow

    /** Popup pemberitahuan ditutup: buang pesan. */
    fun dismissNotice() {
        stateFlow.update { it.copy(notice = null) }
    }

    private var started = false
    private var noticeJob: Job? = null

    /** Muat pilihan tersimpan dan ikuti perubahannya. Aman dipanggil berulang. */
    fun start() {
        if (started) return
        started = true
        scope.launch { manager.restore() }
        scope.launch { manager.choice.collect { c -> stateFlow.update { it.copy(choice = c) } } }
    }

    /** [uri] dari pemilih berkas; diabaikan bila impor sebelumnya belum selesai. */
    fun pick(uri: Uri) = import { reader.read(uri) }

    /** Font bawaan aplikasi (Font > Custom): dibaca dari assets lalu diimpor lewat jalur yang sama dengan berkas pilihan pengguna. */
    internal fun pickPreset(preset: FontPreset) = import { presets?.read(preset) }

    private fun import(read: () -> FontPick?) {
        if (stateFlow.value.busy) return
        stateFlow.update { it.copy(busy = true, notice = null) }
        scope.launch {
            val pick: FontPick? = withContext(Dispatchers.IO) { read() }
            val result = if (pick == null) null else manager.importFont(pick.bytes, pick.displayName)
            val notice =
                when (result) {
                    null -> FontNotice.Unreadable
                    is FontImportResult.Ok -> FontNotice.Applied
                    is FontImportResult.Invalid ->
                        when (result.problem) {
                            SfntProblem.Collection -> FontNotice.CollectionFile
                            SfntProblem.WebFont -> FontNotice.WebFontFile
                            else -> FontNotice.NotFont
                        }
                    FontImportResult.TooLarge -> FontNotice.TooLarge
                    FontImportResult.Unreadable -> FontNotice.Unreadable
                    FontImportResult.Unloadable -> FontNotice.Unloadable
                    FontImportResult.StorageFailed -> FontNotice.StorageFailed
                }
            stateFlow.update { it.copy(busy = false) }
            show(notice)
        }
    }

    fun reset() {
        if (stateFlow.value.busy) return
        stateFlow.update { it.copy(busy = true, notice = null) }
        scope.launch {
            val ok = manager.reset()
            stateFlow.update { it.copy(busy = false) }
            show(if (ok) FontNotice.Reset else FontNotice.StorageFailed)
        }
    }

    private fun show(notice: FontNotice) {
        stateFlow.update { it.copy(notice = notice) }
        noticeJob?.cancel()
        noticeJob =
            scope.launch {
                delay(NOTICE_MS)
                stateFlow.update { it.copy(notice = null) }
            }
    }

    private companion object {
        const val NOTICE_MS = 5000L
    }
}

package com.musicverse.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSwitchVisual
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvStrokeIcon
import com.musicverse.app.playback.ENGINE_GOOGLE
import com.musicverse.app.playback.LyricsHost
import com.musicverse.app.playback.LyricsTranslationConfig
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Preferensi terjemahan lirik; disimpan lokal di perangkat. */
internal data class LyricsTranslationOptions(
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "id",
    val mode: String = "meaning",
    val enabled: Boolean = true,
    val showRomanization: Boolean = true,
    /** Terjemahkan otomatis setiap lagu yang diputar selama sesi. */
    val wholeSession: Boolean = false,
    val engine: String = ENGINE_GOOGLE,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
    val wishes: String = "",
) {
    val config: LyricsTranslationConfig
        get() = LyricsTranslationConfig(engine, apiKey, model, baseUrl, wishes)
}

internal object LyricsTranslationPreferences {
    private const val FILE = "lyrics_translation_preferences"
    private val _options = MutableStateFlow(LyricsTranslationOptions())
    val options = _options.asStateFlow()
    private var loaded = false

    fun load(context: android.content.Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
        _options.value = LyricsTranslationOptions(
            sourceLanguage = p.getString("source", "auto") ?: "auto",
            targetLanguage = p.getString("target", "id") ?: "id",
            mode = p.getString("mode", "meaning") ?: "meaning",
            enabled = p.getBoolean("enabled", true),
            showRomanization = p.getBoolean("show_romanization", true),
            wholeSession = p.getBoolean("whole_session", false),
            engine = ENGINE_GOOGLE, // pilihan mesin dihapus dari UI; selalu Google Translate
            apiKey = p.getString("api_key", "") ?: "",
            model = p.getString("model", "") ?: "",
            baseUrl = p.getString("base_url", "") ?: "",
            wishes = p.getString("wishes", "") ?: "",
        )
        loaded = true
    }

    /** Mengubah satu atau beberapa pilihan; yang tidak diisi tetap. */
    fun update(
        context: android.content.Context,
        source: String? = null,
        target: String? = null,
        mode: String? = null,
        enabled: Boolean? = null,
        showRomanization: Boolean? = null,
        wholeSession: Boolean? = null,
        engine: String? = null,
        apiKey: String? = null,
        model: String? = null,
        baseUrl: String? = null,
        wishes: String? = null,
    ) {
        load(context)
        val o = _options.value
        val next = o.copy(
            sourceLanguage = source ?: o.sourceLanguage,
            targetLanguage = target ?: o.targetLanguage,
            mode = mode ?: o.mode,
            enabled = enabled ?: o.enabled,
            showRomanization = showRomanization ?: o.showRomanization,
            wholeSession = wholeSession ?: o.wholeSession,
            engine = engine ?: o.engine,
            apiKey = apiKey ?: o.apiKey,
            model = model ?: o.model,
            baseUrl = baseUrl ?: o.baseUrl,
            wishes = wishes ?: o.wishes,
        )
        _options.value = next
        context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit()
            .putString("source", next.sourceLanguage).putString("target", next.targetLanguage)
            .putString("mode", next.mode).putBoolean("enabled", next.enabled)
            .putBoolean("show_romanization", next.showRomanization).putBoolean("whole_session", next.wholeSession)
            .putString("engine", next.engine).putString("api_key", next.apiKey)
            .putString("model", next.model).putString("base_url", next.baseUrl).putString("wishes", next.wishes)
            .apply()
    }
}

/** Kode bahasa yang didukung mesin terjemahan; namanya (bahasa Inggris) diambil dari ICU, jadi tak perlu tabel nama. */
private val LanguageCodes = listOf(
    "af", "sq", "am", "ar", "hy", "az", "eu", "be", "bn", "bs", "bg", "ca", "ceb", "zh", "co", "hr", "cs", "da", "nl",
    "en", "eo", "et", "fi", "fr", "fy", "gl", "ka", "de", "el", "gu", "ht", "ha", "haw", "he", "hi", "hmn", "hu", "is",
    "ig", "id", "ga", "it", "ja", "jv", "kn", "kk", "km", "ko", "ku", "ky", "lo", "la", "lv", "lt", "lb", "mk", "mg",
    "ms", "ml", "mt", "mi", "mr", "mn", "my", "ne", "no", "ny", "ps", "fa", "pl", "pt", "pa", "ro", "ru", "sm", "gd",
    "sr", "st", "sn", "sd", "si", "sk", "sl", "so", "es", "su", "sw", "sv", "tl", "tg", "ta", "te", "th", "tr", "uk",
    "ur", "uz", "vi", "cy", "xh", "yi", "yo", "zu",
)

private const val AUTO = "auto"

private val TranslateIcon = mvStrokeIcon(
    "LyricsTranslate",
    "M5 8 L11 14 M4 14 L10 8 L12 5 M2 5 H14 M7 2 H8 M22 22 L17 12 L12 22 M14 18 H20",
)

/** Semua bahasa urut A-Z menurut namanya. */
private val languageList: List<Pair<String, String>> by lazy {
    val collator = java.text.Collator.getInstance(Locale.ENGLISH)
    LanguageCodes
        .map { it to languageLabel(it) }
        .sortedWith { a, b -> collator.compare(a.second, b.second) }
}

private fun languageLabel(code: String): String =
    if (code == AUTO) "Auto detect"
    else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
        .replaceFirstChar { it.uppercase() }

private val modeOptions = listOf(
    "meaning" to "Meaning (translation)",
    "pronunciation" to "Pronunciation in the target language's letters",
    "romanization" to "Romanization (Latin letters)",
)

/** Aksi menu titik tiga: membuka sheet Lyrics translation bergaya Mochy. */
@Composable
fun LyricsTranslationMenuAction(
    lyrics: LyricsHost,
    track: Track,
) {
    val overlays = LocalMvOverlays.current
    val sheetTitle = "Lyrics translation"
    com.musicverse.app.designsystem.MvSheetAction(
        label = "Lyrics Translation",
        icon = PlayerIcons.Layers,
        onClick = {
            // Tutup menu lagu sampai animasinya selesai sebelum membuka sheet baru, supaya dua pegangan tidak bertumpuk.
            overlays.dismissTop {
                overlays.showSheet(sheetTitle) { dismiss ->
                    LyricsTranslationSheetContent(lyrics = lyrics, track = track, dismiss = dismiss)
                }
            }
        },
    )
}

/** State dibaca DI DALAM konten overlay agar perubahan preferensi langsung memicu recomposition. */
@Composable
private fun LyricsTranslationSheetContent(
    lyrics: LyricsHost,
    track: Track,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val overlays = LocalMvOverlays.current
    val c = MvTheme.colors
    LaunchedEffect(context) { LyricsTranslationPreferences.load(context) }
    val o by LyricsTranslationPreferences.options.collectAsState()
    val progress by lyrics.translationProgress.collectAsState()
    val error by lyrics.translationError.collectAsState()
    val translated by lyrics.translatedLines.collectAsState()
    val translating = progress.active
    val hasTranslation = track.id.value in translated
    val isAi = o.engine != ENGINE_GOOGLE

    fun pick(title: String, options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
        // Daftar pilihan menumpuk di atas sheet ini (sheet di bawahnya mengintip), seperti di Mochy.
        overlays.showSheet(title, scrollable = false) { dismiss ->
            ChoiceSheetContent(title, options, selected, searchable = options.size > 8) { code ->
                onPick(code)
                dismiss()
            }
        }
    }

    Column(modifier = Modifier.padding(horizontal = 8.dp).padding(top = 4.dp, bottom = 12.dp)) {
        BasicText("Lyrics translation", style = MvTheme.type.caption.copy(color = c.inkMuted))
        SectionTitle("Translate from")
        Pill(languageLabel(o.sourceLanguage)) {
            pick("Translate from", listOf(AUTO to languageLabel(AUTO)) + languageList, o.sourceLanguage) {
                LyricsTranslationPreferences.update(context, source = it)
            }
        }

        SectionTitle("To", top = 14.dp)
        Pill(languageLabel(o.targetLanguage)) {
            pick("Translate to", languageList, o.targetLanguage) {
                LyricsTranslationPreferences.update(context, target = it)
            }
        }

        BasicText("And", style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
        SwitchPill("Translate this whole session", o.wholeSession, icon = true) {
            LyricsTranslationPreferences.update(context, wholeSession = it)
        }
        Spacer(Modifier.height(6.dp))
        SwitchPill("Show romanization (Latin)", o.showRomanization) {
            LyricsTranslationPreferences.update(context, showRomanization = it)
        }
        Spacer(Modifier.height(6.dp))
        SwitchPill("Show translation", o.enabled) {
            LyricsTranslationPreferences.update(context, enabled = it)
        }

        SectionTitle("How to translate", top = 16.dp)
        modeOptions.forEach { (code, label) ->
            Pill(label, highlighted = o.mode == code) { LyricsTranslationPreferences.update(context, mode = code) }
            Spacer(Modifier.height(6.dp))
        }
        if (isAi) {
            Field(
                "Your wishes for the AI",
                o.wishes,
                placeholder = "e.g. casual tone, keep it singable, leave names untranslated",
                singleLine = false,
            ) { LyricsTranslationPreferences.update(context, wishes = it) }
        }
        Hint("Meaning translates the sense. Pronunciation writes the sounds in the target script. Romanization converts the text to Latin letters. Results are saved on this device for offline use.")

        Spacer(Modifier.height(16.dp))
        val label = when {
            translating && progress.total > 0 -> "Translating… ${progress.completed}/${progress.total} (tap to stop)"
            translating -> "Translating… (tap to stop)"
            hasTranslation -> "Show original"
            else -> "Translate!"
        }
        Pill(label, highlighted = !translating, tall = true) {
            when {
                // Menghentikan terjemahan tetap membuka sheet; memulai atau menampilkan asli langsung menutupnya
                // agar hasilnya terlihat di lirik (terjemahan berjalan di LyricsHost, tidak ikut berhenti).
                translating -> lyrics.cancelTranslation()
                hasTranslation -> { lyrics.hideTranslation(track); dismiss() }
                else -> {
                    lyrics.startTranslation(track, o.sourceLanguage, o.targetLanguage, o.mode, o.config)
                    dismiss()
                }
            }
        }
        error?.let {
            BasicText(
                "Couldn't translate: $it",
                style = MvTheme.type.caption.copy(color = c.danger),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Pill("Clear translation cache") {
            lyrics.clearTranslationCache()
            lyrics.hideTranslation(track)
        }
    }
}

/** Isi sheet pilihan (bahasa/mesin): kolom cari opsional + daftar pil, yang terpilih disorot. */
@Composable
private fun ChoiceSheetContent(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    searchable: Boolean,
    onPick: (String) -> Unit,
) {
    val c = MvTheme.colors
    var query by remember { mutableStateOf("") }
    val shown = remember(query, options) {
        if (query.isBlank()) options else options.filter { it.second.contains(query.trim(), ignoreCase = true) }
    }
    Column(Modifier.padding(horizontal = 8.dp).padding(top = 4.dp)) {
        BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(12.dp))
        if (searchable) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(c.veil(0.06f))
                    .padding(horizontal = 16.dp),
            ) {
                if (query.isEmpty()) BasicText("Search language", style = MvTheme.type.body.copy(color = c.inkMuted), maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MvTheme.type.body.copy(color = c.ink),
                    cursorBrush = SolidColor(c.ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
            items(shown, key = { it.first }) { (code, label) ->
                Box(Modifier.padding(bottom = 6.dp)) { Pill(label, highlighted = code == selected) { onPick(code) } }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, top: androidx.compose.ui.unit.Dp = 0.dp) {
    BasicText(
        text,
        style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.ink, fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(top = top, bottom = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    BasicText(
        text,
        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
    )
}

/** Tombol pil selebar sheet dengan label di tengah; [highlighted] = terpilih/aksi utama. */
@Composable
private fun Pill(label: String, highlighted: Boolean = false, tall: Boolean = false, onClick: () -> Unit) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .mvPressScale(source, pressedScale = 0.985f)
            .height(if (tall) 52.dp else 46.dp)
            .clip(shape)
            .background(c.veil(if (highlighted) 0.20f else 0.06f), shape)
            .mvClickable(source, true, onClick)
            .padding(horizontal = 18.dp),
    ) {
        BasicText(
            label,
            style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Baris pil dengan saklar di kanan (ikon terjemahan opsional di kiri). */
@Composable
private fun SwitchPill(label: String, checked: Boolean, icon: Boolean = false, onChange: (Boolean) -> Unit) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .mvPressScale(source, pressedScale = 0.985f)
            .clip(shape)
            .background(c.veil(0.06f), shape)
            .toggleable(value = checked, interactionSource = source, indication = null, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (icon) {
            MvIcon(TranslateIcon, contentDescription = null, tint = c.ink, size = 22.dp)
            Spacer(Modifier.width(14.dp))
        }
        BasicText(label, style = MvTheme.type.body.copy(color = c.ink, fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        MvSwitchVisual(checked)
    }
}

/**
 * Kolom isian berlatar pil (satu baris) atau kartu membulat (banyak baris). Teks disimpan lokal selama mengetik lalu
 * diteruskan ke preferensi, supaya kursor tidak melompat saat nilai dari penyimpanan datang terlambat.
 */
@Composable
private fun Field(
    label: String,
    value: String,
    placeholder: String = "",
    secret: Boolean = false,
    uri: Boolean = false,
    singleLine: Boolean = true,
    onChange: (String) -> Unit,
) {
    val c = MvTheme.colors
    var text by remember { mutableStateOf(value) }
    BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp))
    Box(
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (singleLine) Modifier.height(44.dp) else Modifier.heightIn(min = 88.dp))
            .clip(if (singleLine) RoundedCornerShape(50) else RoundedCornerShape(18.dp))
            .background(c.veil(0.06f))
            .padding(horizontal = 16.dp, vertical = if (singleLine) 0.dp else 12.dp),
    ) {
        if (text.isEmpty() && placeholder.isNotEmpty()) {
            BasicText(placeholder, style = MvTheme.type.body.copy(color = c.inkMuted), maxLines = if (singleLine) 1 else 3, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = text,
            onValueChange = { text = it; onChange(it) },
            singleLine = singleLine,
            textStyle = MvTheme.type.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.ink),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    secret -> KeyboardType.Password
                    uri -> KeyboardType.Uri
                    else -> KeyboardType.Text
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

package id.my.aurely.app.designsystem

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import id.my.aurely.shared.core.log.Logger
import id.my.aurely.shared.designsystem.CustomFontChoice
import id.my.aurely.shared.designsystem.FontCss
import id.my.aurely.shared.designsystem.FontFaceSource
import id.my.aurely.shared.designsystem.MvFontPlan
import id.my.aurely.shared.designsystem.isSafeCustomFontFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class RuntimeFontStore(
    private val dir: File,
    private val fetch: FontFetch = HttpUrlFontFetch(),
    private val includeHeavyBody: Boolean = false,
    private val logger: Logger? = null,
    private val fallback: MvFontFamilies = MvFontFamilies.System,
) {
    class Loaded(val fonts: MvFontFamilies, val complete: Boolean)

    private val plan: List<Pair<String, Int>> =
        MvFontPlan.displayWeights.map { MvFontPlan.DISPLAY_FAMILY to it } +
            MvFontPlan.bodyWeights(includeHeavyBody).map { MvFontPlan.BODY_FAMILY to it }

    private fun file(
        family: String,
        weight: Int,
    ) = File(dir, MvFontPlan.cacheFileName(family, weight))

    fun loadCached(): Loaded? {
        val present = plan.filter { (family, weight) -> isValidCached(file(family, weight)) }
        if (present.isEmpty()) return null
        return Loaded(buildFamilies(present), complete = present.size == plan.size)
    }

    fun downloadMissing(): Loaded? {
        val missing = plan.filterNot { (family, weight) -> isValidCached(file(family, weight)) }
        if (missing.isNotEmpty()) {
            try {
                dir.mkdirs()
                val css = fetch.text(MvFontPlan.cssUrl(includeHeavyBody), MvFontPlan.FETCH_USER_AGENT)
                val sources = FontCss.parse(css)
                for ((family, weight) in missing) fetchOne(sources, family, weight)
            } catch (e: IOException) {
                logger?.warn("Font download failed (network/file)", e)
            } catch (e: SecurityException) {
                logger?.warn("Font download failed (permission)", e)
            }
        }
        return loadCached()
    }

    private fun fetchOne(
        sources: List<FontFaceSource>,
        family: String,
        weight: Int,
    ) {
        val src = sources.firstOrNull { it.family == family && it.weight == weight } ?: return
        try {
            val bytes = fetch.bytes(src.url, MAX_FONT_BYTES)
            if (!FontCss.looksLikeSfnt(bytes)) {
                logger?.warn("Font ignored: not TrueType/OpenType")
                return
            }
            val target = file(family, weight)
            val temp = File(dir, target.name + ".part")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) temp.delete()
        } catch (e: IOException) {
            logger?.warn("Single font download failed", e)
        }
    }

    private fun isValidCached(f: File): Boolean {
        if (!f.isFile || f.length() < MIN_FONT_BYTES) return false
        return try {
            f.inputStream().use { input ->
                val head = ByteArray(4)
                val n = input.read(head)
                n == 4 && FontCss.looksLikeSfnt(head)
            }
        } catch (e: IOException) {
            false
        }
    }

    private fun buildFamilies(present: List<Pair<String, Int>>): MvFontFamilies {
        fun familyOf(name: String): FontFamily {
            val fonts =
                present.filter { it.first == name }.map { (family, weight) ->
                    Font(
                        file = file(family, weight),
                        weight = FontWeight(weight),
                        style = FontStyle.Normal,
                        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
                    )
                }
            if (fonts.isNotEmpty()) return FontFamily(fonts)
            return if (name == MvFontPlan.DISPLAY_FAMILY) fallback.display else fallback.body
        }
        return MvFontFamilies(display = familyOf(MvFontPlan.DISPLAY_FAMILY), body = familyOf(MvFontPlan.BODY_FAMILY))
    }

    private companion object {
        const val MAX_FONT_BYTES = 6 * 1024 * 1024
        const val MIN_FONT_BYTES = 1024L
    }
}

interface FontFetch {
    @Throws(IOException::class)
    fun text(
        url: String,
        userAgent: String,
    ): String

    @Throws(IOException::class)
    fun bytes(
        url: String,
        maxBytes: Int,
    ): ByteArray
}

class HttpUrlFontFetch : FontFetch {
    override fun text(
        url: String,
        userAgent: String,
    ): String = String(open(url, userAgent, CSS_MAX_BYTES), Charsets.UTF_8)

    override fun bytes(
        url: String,
        maxBytes: Int,
    ): ByteArray = open(url, MvFontPlan.FETCH_USER_AGENT, maxBytes)

    private fun open(
        url: String,
        userAgent: String,
        maxBytes: Int,
    ): ByteArray {
        if (!url.startsWith("https://")) throw IOException("HTTPS only")
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", userAgent)
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > maxBytes) throw IOException("Too large")
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val CSS_MAX_BYTES = 256 * 1024
    }
}

internal object BundledFonts {
    private val display = listOf("bricolage_grotesque_regular" to 400, "bricolage_grotesque_bold" to 700)
    private val body = listOf("dm_sans_regular" to 400, "dm_sans_medium" to 500, "dm_sans_semibold" to 600)

    fun load(context: Context): MvFontFamilies =
        MvFontFamilies(display = familyOf(context, display), body = familyOf(context, body))

    private fun familyOf(
        context: Context,
        specs: List<Pair<String, Int>>,
    ): FontFamily {
        val fonts =
            specs.mapNotNull { (name, weight) ->
                val id = context.resources.getIdentifier(name, "font", context.packageName)
                if (id == 0) null else Font(id, FontWeight(weight))
            }
        return if (fonts.isEmpty()) FontFamily.SansSerif else FontFamily(fonts)
    }
}

@Composable
fun rememberMvFonts(
    includeHeavyBody: Boolean = false,
    logger: Logger? = null,
    onSettled: () -> Unit = {},
    custom: CustomFontChoice? = null,
): MvFontFamilies {
    val context: Context = LocalContext.current.applicationContext
    val bundled = remember(context) { BundledFonts.load(context) }
    var fonts by remember { mutableStateOf(bundled) }
    LaunchedEffect(includeHeavyBody) {
        val store =
            RuntimeFontStore(
                dir = File(context.filesDir, "fonts/v${MvFontPlan.CACHE_VERSION}"),
                includeHeavyBody = includeHeavyBody,
                logger = logger,
                fallback = bundled,
            )
        try {
            val cached = withContext(Dispatchers.IO) { store.loadCached() }
            if (cached != null) fonts = cached.fonts
            if (cached == null || !cached.complete) {
                val downloaded = withContext(Dispatchers.IO) { store.downloadMissing() }
                if (downloaded != null) fonts = downloaded.fonts
            }
        } finally {
            onSettled()
        }
    }
    val customFamily = remember(custom, context) { custom?.let { customFontFamily(customFontDir(context), it) } }
    return remember(fonts, customFamily) {
        if (customFamily != null) MvFontFamilies(display = customFamily, body = customFamily) else fonts
    }
}

internal fun customFontFamily(
    dir: File,
    choice: CustomFontChoice,
): FontFamily? {
    if (!isSafeCustomFontFileName(choice.file)) return null
    val file = File(dir, choice.file)
    if (!file.isFile) return null
    val fonts =
        choice.weights.map { weight ->
            Font(
                file = file,
                weight = FontWeight(weight),
                style = FontStyle.Normal,
                variationSettings =
                    if (choice.variable) FontVariation.Settings(FontVariation.weight(weight)) else FontVariation.Settings(),
            )
        }
    return if (fonts.isEmpty()) null else FontFamily(fonts)
}

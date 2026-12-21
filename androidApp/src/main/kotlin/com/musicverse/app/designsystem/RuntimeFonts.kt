package com.musicverse.app.designsystem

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
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.designsystem.CustomFontChoice
import com.musicverse.shared.designsystem.FontCss
import com.musicverse.shared.designsystem.FontFaceSource
import com.musicverse.shared.designsystem.MvFontPlan
import com.musicverse.shared.designsystem.isSafeCustomFontFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Font diunduh runtime (Fase 19, K2). Alur:
 * 1. Peluncuran: baca cache `filesDir/fonts/v1/<berkas>.ttf`; yang ada langsung dipakai (bekerja offline sesudah unduhan
 *    pertama berhasil).
 * 2. Ada bobot yang belum di cache: ambil CSS Google Fonts, unduh berkas yang hilang (hanya dari
 *    `fonts.gstatic.com`, HTTPS), periksa magic TrueType/OpenType, tulis ke berkas sementara lalu `rename`
 *    (berkas setengah jadi tidak pernah dimuat).
 * 3. **Cadangan offline peluncuran pertama = font dibundel** ([BundledFonts]; Bricolage 400/700 dan DM Sans
 *    400/500/600 sudah dibundel, jadi isi tidak lagi jatuh ke font sistem). Percobaan unduh diulang pada
 *    peluncuran/pembukaan layar berikutnya; belum ada pengulangan otomatis saat jaringan kembali.
 *
 * Kegagalan apa pun TIDAK pernah dilempar ke UI: hasil terburuk = font sistem.
 */
class RuntimeFontStore(
    private val dir: File,
    private val fetch: FontFetch = HttpUrlFontFetch(),
    private val includeHeavyBody: Boolean = false,
    private val logger: Logger? = null,
    /** Dipakai untuk keluarga yang belum punya satu pun berkas unduhan (biasanya font dibundel). */
    private val fallback: MvFontFamilies = MvFontFamilies.System,
) {
    /** Hasil pembacaan cache: [complete] = semua bobot rencana sudah ada. */
    class Loaded(val fonts: MvFontFamilies, val complete: Boolean)

    private val plan: List<Pair<String, Int>> =
        MvFontPlan.displayWeights.map { MvFontPlan.DISPLAY_FAMILY to it } +
            MvFontPlan.bodyWeights(includeHeavyBody).map { MvFontPlan.BODY_FAMILY to it }

    private fun file(
        family: String,
        weight: Int,
    ) = File(dir, MvFontPlan.cacheFileName(family, weight))

    /** Blokir (I/O berkas): panggil dari `Dispatchers.IO`. `null` bila tak ada satu pun berkas sah. */
    fun loadCached(): Loaded? {
        val present = plan.filter { (family, weight) -> isValidCached(file(family, weight)) }
        if (present.isEmpty()) return null
        return Loaded(buildFamilies(present), complete = present.size == plan.size)
    }

    /** Blokir (jaringan + berkas): panggil dari `Dispatchers.IO`. Mengembalikan isi cache terbaru atau `null`. */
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
                    // Berkas bisa berupa font variabel (satu berkas untuk semua bobot): sumbu bobot diset eksplisit.
                    // Pada API < 26 pengaturan variasi diabaikan **[I]**.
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

/** Port jaringan untuk font; memudahkan uji instrumentasi dan penggantian klien (Ktor) nanti. */
interface FontFetch {
    @Throws(IOException::class)
    fun text(
        url: String,
        userAgent: String,
    ): String

    /** Melempar [IOException] bila melebihi [maxBytes]. */
    @Throws(IOException::class)
    fun bytes(
        url: String,
        maxBytes: Int,
    ): ByteArray
}

/** `HttpURLConnection` murni (tanpa dependensi baru). Hanya HTTPS. Batas waktu 10 dtk sambung, 20 dtk baca. */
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

/**
 * Font dibundel di `res/font` (cadangan offline peluncuran pertama, D19-8 diperbarui). Dibaca lewat nama sumber
 * daya, jadi berkas yang belum ada TIDAK membuat build gagal; keluarga tanpa berkas jatuh ke font sistem.
 * Tersedia: `bricolage_grotesque_regular|bold.ttf` dan `dm_sans_regular|medium|semibold.ttf` (OFL, lisensi di
 * `assets/licenses`). DM Sans diambil dari font variabel Google Fonts, dibekukan di wght 400/500/600 dan opsz 14
 * (bawaan CSS Google Fonts tanpa `opsz`, sama dengan web).
 */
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

/**
 * Keluarga font untuk [MvTheme]. Nilai awal = font dibundel/sistem (tanpa kedip kosong); diganti saat cache
 * terbaca atau
 * unduhan selesai. Pakai di akar: `MvTheme(fonts = rememberMvFonts()) { ... }`.
 *
 * [includeHeavyBody] = memuat DM Sans 800 sungguhan (butir K2 yang belum diputuskan; bawaan `false` = legacy).
 *
 * [custom] = font pilihan pengguna (Pengaturan > Tema > Font). Bila ada dan berkasnya terbaca, KEDUA keluarga (judul dan
 * isi) diganti dengannya; berkas hilang/rusak = diam-diam kembali ke font bawaan. Unduhan Bricolage/DM Sans tetap
 * berjalan di latar supaya pilihan "atur ulang" langsung punya font bawaan lengkap.
 */
@Composable
fun rememberMvFonts(
    includeHeavyBody: Boolean = false,
    logger: Logger? = null,
    /** Dipanggil sekali per pemuatan setelah cache terbaca lengkap atau unduhan dicoba (berhasil/gagal). */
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

/**
 * Keluarga dari font kustom. Font variabel: tiap bobot dari parser didaftarkan dengan sumbu `wght` diset (API < 26
 * mengabaikan variasi **[I]**, jadi semua bobot tampil sama). Font statis: satu bobot; bobot lain diminta Compose lewat
 * sintesis tebal. null bila nama tak aman atau berkas tidak ada.
 */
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

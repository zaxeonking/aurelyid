package com.musicverse.app.ui.player

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atilika.kuromoji.ipadic.Tokenizer
import com.musicverse.app.designsystem.MvTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Potongan romaji untuk karakter [start, end) pada teks Jepang. */
internal data class RomajiPart(val start: Int, val end: Int, val text: String)

/** Kana = tanda lagu Jepang (kanji saja bisa jadi lagu Mandarin). */
internal fun hasKana(s: String) = s.any { it in '\u3041'..'\u30FF' }

private fun isJapanese(c: Char) = c in '\u3041'..'\u30FF' || c in '\u4E00'..'\u9FFF' || c == '々'

private val tokenizer by lazy { Tokenizer() }

private val KANA: Map<String, String> =
    ("ア a イ i ウ u エ e オ o カ ka キ ki ク ku ケ ke コ ko サ sa シ shi ス su セ se ソ so タ ta チ chi ツ tsu テ te ト to " +
        "ナ na ニ ni ヌ nu ネ ne ノ no ハ ha ヒ hi フ fu ヘ he ホ ho マ ma ミ mi ム mu メ me モ mo ヤ ya ユ yu ヨ yo " +
        "ラ ra リ ri ル ru レ re ロ ro ワ wa ヰ i ヱ e ヲ o ン n ガ ga ギ gi グ gu ゲ ge ゴ go ザ za ジ ji ズ zu ゼ ze ゾ zo " +
        "ダ da ヂ ji ヅ zu デ de ド do バ ba ビ bi ブ bu ベ be ボ bo パ pa ピ pi プ pu ペ pe ポ po ヴ vu " +
        "ァ a ィ i ゥ u ェ e ォ o ャ ya ュ yu ョ yo ヮ wa")
        .split(' ').chunked(2).associate { it[0] to it[1] }

private fun toRomaji(kana: String): String {
    // Hiragana disamakan ke katakana.
    val k = kana.map { if (it in '\u3041'..'\u3096') it + 0x60 else it }.joinToString("")
    val out = StringBuilder()
    var double = false
    var i = 0
    while (i < k.length) {
        val ch = k[i]
        val next = k.getOrNull(i + 1)
        if (ch == 'ッ') { double = true; i++; continue }
        if (ch == 'ー') { out.lastOrNull()?.let { out.append(it) }; i++; continue }
        var r = KANA[ch.toString()]
        if (r == null) { i++; continue }
        if (next != null && next in "ャュョ" && r.endsWith("i") && r.length > 1) {
            val y = KANA.getValue(next.toString())
            r = r.dropLast(1) + if (r == "shi" || r == "chi" || r == "ji") y.drop(1) else y
            i++
        } else if (next != null && next in "ァィゥェォ" && r.length > 1) {
            r = r.dropLast(1) + KANA.getValue(next.toString())
            i++
        }
        if (double) { out.append(if (r.startsWith("ch")) 't' else r.first()); double = false }
        out.append(r)
        i++
    }
    return out.toString()
}

private fun romanize(text: String): List<RomajiPart> {
    val parts = mutableListOf<RomajiPart>()
    var pendingStart = -1
    var pending = ""
    for (t in tokenizer.tokenize(text)) {
        val surface = t.surface
        if (surface.none(::isJapanese)) continue
        var reading = t.reading.takeIf { it != "*" } ?: surface
        if (t.partOfSpeechLevel1 == "助詞") {
            reading = when (surface) { "は" -> "ワ"; "へ" -> "エ"; else -> reading }
        }
        val start = if (pendingStart >= 0) pendingStart else t.position
        reading = pending + reading
        // っ di ujung token digabung dengan token berikutnya supaya konsonannya bisa digandakan.
        if (reading.endsWith('ッ') || reading.endsWith('っ')) {
            pendingStart = start
            pending = reading
            continue
        }
        pendingStart = -1
        pending = ""
        val roman = toRomaji(reading)
        if (roman.isNotEmpty()) parts += RomajiPart(start, t.position + surface.length, roman)
    }
    return parts
}

/**
 * Menggambar romaji tepat di bawah tiap kata, mengikuti tata letak teks Jepang (termasuk saat terlipat),
 * jadi sapuan per kata tetap bekerja. Kamus dimuat di luar thread utama.
 */
@Composable
internal fun rememberRomajiModifier(
    enabled: Boolean,
    layout: TextLayoutResult?,
    color: Color,
): Modifier {
    if (!enabled) return Modifier
    val text = layout?.layoutInput?.text?.text.orEmpty()
    val parts by produceState(emptyList<RomajiPart>(), text) {
        value = withContext(Dispatchers.Default) { runCatching { romanize(text) }.getOrDefault(emptyList()) }
    }
    val measurer = rememberTextMeasurer()
    val style = MvTheme.type.body.copy(fontSize = 13.sp, color = color)
    // Dalam sp supaya ikut membesar bersama huruf (skala font sistem).
    val bottomSpace = with(LocalDensity.current) { 18.sp.toDp() }
    return Modifier
        .drawWithContent {
            drawContent()
            val l = layout ?: return@drawWithContent
            var row = -1
            var minX = 0f
            parts.forEach { p ->
                if (p.end > l.layoutInput.text.length) return@forEach
                val line = l.getLineForOffset(p.start)
                if (line != row) { row = line; minX = 0f }
                val left = l.getBoundingBox(p.start).left
                // Kata yang terpotong ke baris berikut: pakai tepi kanan baris ini.
                val right = if (l.getLineForOffset(p.end - 1) == line) l.getBoundingBox(p.end - 1).right else l.getLineRight(line)
                val m = measurer.measure(p.text, style, softWrap = false, maxLines = 1)
                val x = maxOf((left + right - m.size.width) / 2f, minX).coerceAtMost(maxOf(0f, size.width - m.size.width))
                drawText(m, topLeft = androidx.compose.ui.geometry.Offset(x, l.getLineBaseline(line) + 7.dp.toPx()))
                minX = x + m.size.width + 4.dp.toPx()
            }
        }
        .padding(bottom = bottomSpace)
}

package com.musicverse.shared.domain.lyrics

// Diport dari LyricsUtils.kt milik Mochy Music (GPL-3.0): deteksi aksara dan bahasa lirik.

object LyricScript {
    // writing systems we tell apart when deciding whether a provider gave the song or a translation of it
    enum class Script { LATIN, HAN, KANA, HANGUL, CYRILLIC, ARABIC, DEVANAGARI, THAI, GREEK, HEBREW, UNKNOWN }

    private fun scriptOf(ch: Char): Script? {
        if (!ch.isLetter()) return null
        return when (ch.code) {
            in 0x0041..0x024F -> Script.LATIN
            in 0x0370..0x03FF -> Script.GREEK
            in 0x0400..0x052F -> Script.CYRILLIC
            in 0x0590..0x05FF -> Script.HEBREW
            in 0x0600..0x06FF, in 0x0750..0x077F -> Script.ARABIC
            in 0x0900..0x097F -> Script.DEVANAGARI
            in 0x0E00..0x0E7F -> Script.THAI
            in 0x3040..0x30FF -> Script.KANA
            in 0xAC00..0xD7AF, in 0x1100..0x11FF -> Script.HANGUL
            in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xF900..0xFAFF -> Script.HAN
            else -> null
        }
    }

    // the script most of the text is written in, kana wins over han whenever any kana is there or a japanese song gets called chinese and sent to the pinyin romanizer
    fun dominantScript(text: String): Script {
        val counts = HashMap<Script, Int>()
        var total = 0
        for (ch in text) {
            val s = scriptOf(ch) ?: continue
            counts[s] = (counts[s] ?: 0) + 1
            total++
        }
        if (total == 0) return Script.UNKNOWN
        if ((counts[Script.KANA] ?: 0) > 0) return Script.KANA
        if ((counts[Script.HANGUL] ?: 0) * 4 >= total) return Script.HANGUL
        return counts.maxByOrNull { it.value }?.key ?: Script.UNKNOWN
    }

    // which language latin script lyrics are in, told by how often each language's commonest small words show up, null for another script, too few words or no clear winner
    fun latinLanguage(rawLyrics: String): String? {
        if (dominantScript(rawLyrics.replace(MarkupRegex, " ")) != Script.LATIN) return null
        val tokens = rawLyrics
            .replace(MarkupRegex, " ")
            .lowercase()
            .split(NonWordRegex)
            .map { it.trim('\'', '’') }
            .filter { it.isNotEmpty() }
        if (tokens.size < 12) return null
        val ranked = LanguageMarkers
            .map { (language, markers) -> language to tokens.count { it in markers } }
            .sortedByDescending { it.second }
        val (best, hits) = ranked.first()
        val runnerUp = ranked.getOrNull(1)?.second ?: 0
        // a tenth of all words, and half again as many as the next language
        return best.takeIf { hits * 10 >= tokens.size && hits * 2 >= runnerUp * 3 }
    }

    // everything in a payload that isn't the words, every closing bracket and brace is escaped because android's regex rejects a bare brace and it crashed every lyrics screen on opening
    private val MarkupRegex = Regex("""\[[^\]]*\]|<[^>]*>|\{[^}]*\}""")
    private val NonWordRegex = Regex("""[^\p{L}'’]+""")

    // small words that mark a language, chosen to be told apart, words shared by several languages are left out since they'd count for all of them
    private val LanguageMarkers: Map<String, Set<String>> = mapOf(
        "en" to setOf(
            "the", "and", "you", "i", "i'm", "my", "it's", "don't", "your", "that", "what", "with",
            "this", "be", "just", "can't", "won't", "when", "all", "for", "of", "we", "but", "now",
            "never", "you're", "i'll", "was", "are", "can", "know", "like", "want", "she", "he",
        ),
        "id" to setOf(
            "yang", "dan", "aku", "kau", "kamu", "ini", "itu", "tak", "tidak", "dengan", "untuk",
            "akan", "ada", "dalam", "hati", "saja", "bisa", "tapi", "jangan", "sudah", "lagi",
            "karena", "selalu", "engkau", "dia", "kita", "cinta", "ku", "mu", "dari", "pun",
            "pernah", "hanya", "semua", "takkan", "denganmu", "padamu", "diriku", "dirimu",
        ),
        "es" to setOf(
            "que", "y", "el", "los", "las", "yo", "pero", "porque", "quiero", "eres", "estoy",
            "cuando", "para", "del", "como", "más", "qué", "nada", "todo", "tú", "mí", "sí", "esta",
            "está", "contigo", "corazón", "vida", "siempre", "nunca", "puedo",
        ),
        "pt" to setOf(
            "você", "não", "eu", "meu", "minha", "é", "um", "pra", "tudo", "nao", "voce", "também",
            "mais", "quando", "sem", "isso", "ela", "ele", "só", "vou", "seu", "sua", "nós", "estou",
            "coração", "agora", "sempre", "nunca",
        ),
        "fr" to setOf(
            "je", "les", "et", "est", "pas", "pour", "dans", "moi", "toi", "mon", "c'est", "j'ai",
            "qui", "sur", "une", "des", "du", "au", "ne", "plus", "tout", "elle", "nous", "vous",
            "suis", "ça", "avec", "mais",
        ),
        "de" to setOf(
            "der", "die", "das", "und", "ich", "nicht", "ist", "ein", "eine", "mich", "mir", "dich",
            "dir", "wir", "mein", "auf", "mit", "wie", "nur", "auch", "sich", "noch", "bin", "bist",
            "kein", "immer", "zu",
        ),
        "it" to setOf(
            "il", "che", "non", "sono", "sei", "io", "per", "mio", "mia", "più", "cosa", "ancora",
            "questo", "della", "nel", "perché", "tutto", "anche", "gli", "voglio", "amore",
        ),
        "tl" to setOf(
            "ang", "ng", "sa", "ko", "mo", "na", "ka", "ako", "ikaw", "hindi", "lang", "mga",
            "kita", "ay", "naman", "pa", "sana", "akin", "ito", "iyong", "natin", "tayo", "puso",
        ),
        "nl" to setOf(
            "het", "een", "ik", "niet", "van", "dat", "mijn", "jij", "wij", "voor", "maar", "zijn",
            "wat", "wel", "nog", "ook", "geen", "heb", "ben",
        ),
        "tr" to setOf(
            "bir", "ve", "ben", "sen", "bu", "için", "çok", "gibi", "beni", "seni", "var", "yok",
            "değil", "olan", "her", "ama", "daha", "şey", "kadar",
        ),
        "vi" to setOf(
            "anh", "em", "và", "không", "là", "của", "một", "người", "yêu", "có", "những", "cho",
            "đã", "mình", "trong", "như", "tôi", "thì", "này",
        ),
        "ja-Latn" to setOf(
            "wa", "ga", "wo", "ni", "mo", "kimi", "boku", "watashi", "anata", "dake", "kara",
            "made", "kokoro", "demo", "itsumo", "nai", "koto", "toki", "naka", "sora",
        ),
        "ko-Latn" to setOf(
            "naega", "neol", "neoreul", "nan", "nae", "neon", "geu", "nal", "naneun", "neoui",
            "uri", "saranghae", "jigeum", "modeun", "ije", "geurae", "eonjena",
        ),
        "hi-Latn" to setOf(
            "hai", "hain", "mein", "main", "tera", "teri", "tere", "mera", "meri", "mere",
            "dil", "pyaar", "pyar", "ishq", "nahi", "nahin", "nhi", "bhi", "toh", "kya",
            "koi", "hum", "tum", "tujhe", "tujhko", "mujhe", "mujhko", "aur", "tha", "thi",
            "yeh", "woh", "kaise", "kyun", "kabhi", "apna", "apni", "apne", "saath", "zindagi",
        ),
    )
}

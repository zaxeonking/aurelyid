package com.musicverse.shared.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Pembangun font sintetis: hanya tabel yang dibaca [SfntReader], isinya minimal. Dipakai juga oleh tes lain. */
internal object FakeFont {
    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())

    private fun u32(v: Long) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private fun fixed(v: Int) = u32((v.toLong() shl 16) and 0xFFFFFFFFL)

    private fun ascii(s: String) = ByteArray(s.length) { s[it].code.toByte() }

    private fun utf16(s: String): ByteArray {
        val out = ArrayList<Byte>()
        for (ch in s) out.addAll(u16(ch.code).toList())
        return out.toByteArray()
    }

    /** `name` dengan satu catatan per ([platform], [language], [nameId], teks). */
    fun nameTable(vararg records: NameRec): ByteArray {
        val strings = ArrayList<Byte>()
        val dir = ArrayList<Byte>()
        for (r in records) {
            val data = if (r.platform == 1) ascii(r.text) else utf16(r.text)
            dir.addAll((u16(r.platform) + u16(if (r.platform == 1) 0 else 1) + u16(r.language) + u16(r.nameId) + u16(data.size) + u16(strings.size)).toList())
            strings.addAll(data.toList())
        }
        val header = u16(0) + u16(records.size) + u16(6 + 12 * records.size)
        return header + dir.toByteArray() + strings.toByteArray()
    }

    class NameRec(val platform: Int, val language: Int, val nameId: Int, val text: String)

    fun os2(weightClass: Int): ByteArray = u16(4) + u16(500) + u16(weightClass) + ByteArray(10)

    /** `fvar` dengan satu sumbu per (tag, min, maks). */
    fun fvar(vararg axes: Triple<String, Int, Int>): ByteArray {
        val header = u16(1) + u16(0) + u16(16) + u16(2) + u16(axes.size) + u16(20) + u16(0) + u16(0)
        val body = ArrayList<Byte>()
        for ((tag, min, max) in axes) {
            body.addAll((ascii(tag) + fixed(min) + fixed(400) + fixed(max) + u16(0) + u16(256)).toList())
        }
        return header + body.toByteArray()
    }

    fun font(
        tables: Map<String, ByteArray>,
        magic: String? = null,
    ): ByteArray {
        val tags = tables.keys.toList()
        val dirSize = 12 + 16 * tags.size
        val head =
            (if (magic == null) u32(0x00010000L) else ascii(magic)) + u16(tags.size) + u16(0) + u16(0) + u16(0)
        var offset = dirSize
        val dir = ArrayList<Byte>()
        val body = ArrayList<Byte>()
        for (t in tags) {
            val data = tables.getValue(t)
            dir.addAll((ascii(t) + u32(0) + u32(offset.toLong()) + u32(data.size.toLong())).toList())
            body.addAll(data.toList())
            offset += data.size
        }
        return head + dir.toByteArray() + body.toByteArray()
    }

    private val base = mapOf("head" to ByteArray(54), "cmap" to ByteArray(4), "glyf" to ByteArray(4))

    fun ttf(extra: Map<String, ByteArray> = emptyMap()): ByteArray = font(base + extra)
}

class SfntReaderTest {
    private fun ok(bytes: ByteArray): SfntInfo =
        when (val r = SfntReader.read(bytes)) {
            is SfntResult.Ok -> r.info
            is SfntResult.Bad -> fail("diharapkan Ok, dapat ${r.problem}")
        }

    private fun bad(bytes: ByteArray): SfntProblem =
        when (val r = SfntReader.read(bytes)) {
            is SfntResult.Ok -> fail("diharapkan Bad")
            is SfntResult.Bad -> r.problem
        }

    @Test
    fun staticTrueTypeReadsFamilyAndWeightClass() {
        val info =
            ok(
                FakeFont.ttf(
                    mapOf(
                        "name" to FakeFont.nameTable(FakeFont.NameRec(3, 0x0409, 1, "Inter")),
                        "OS/2" to FakeFont.os2(700),
                    ),
                ),
            )
        assertEquals("Inter", info.family)
        assertEquals(listOf(700), info.weights)
        assertFalse(info.variable)
        assertFalse(info.cff)
    }

    @Test
    fun missingOs2DefaultsToRegular() {
        assertEquals(listOf(400), ok(FakeFont.ttf()).weights)
        assertEquals(listOf(400), ok(FakeFont.ttf(mapOf("OS/2" to FakeFont.os2(0)))).weights)
        assertEquals(listOf(400), ok(FakeFont.ttf(mapOf("OS/2" to FakeFont.os2(5000)))).weights)
    }

    @Test
    fun noNameTableGivesNullFamily() {
        assertNull(ok(FakeFont.ttf()).family)
    }

    @Test
    fun typographicFamilyBeatsLegacyFamily() {
        val name =
            FakeFont.nameTable(
                FakeFont.NameRec(3, 0x0409, 1, "Foo Light"),
                FakeFont.NameRec(3, 0x0409, 16, "Foo"),
            )
        assertEquals("Foo", ok(FakeFont.ttf(mapOf("name" to name))).family)
    }

    @Test
    fun englishWindowsNameBeatsOtherLanguageAndMac() {
        val name =
            FakeFont.nameTable(
                FakeFont.NameRec(1, 0, 1, "MacName"),
                FakeFont.NameRec(3, 0x0407, 1, "Deutsch"),
                FakeFont.NameRec(3, 0x0409, 1, "English"),
            )
        assertEquals("English", ok(FakeFont.ttf(mapOf("name" to name))).family)
    }

    @Test
    fun macOnlyNameIsStillRead() {
        val name = FakeFont.nameTable(FakeFont.NameRec(1, 0, 1, "Old Mac"))
        assertEquals("Old Mac", ok(FakeFont.ttf(mapOf("name" to name))).family)
    }

    @Test
    fun longFamilyIsCutAndControlCharsDropped() {
        val long = "A".repeat(200)
        val info = ok(FakeFont.ttf(mapOf("name" to FakeFont.nameTable(FakeFont.NameRec(3, 0x0409, 1, long)))))
        assertEquals(80, info.family?.length)
        val dirty = ok(FakeFont.ttf(mapOf("name" to FakeFont.nameTable(FakeFont.NameRec(3, 0x0409, 1, "Fo\u0001o")))))
        assertEquals("Foo", dirty.family)
    }

    @Test
    fun cffOutlinesAreOpenType() {
        val bytes =
            FakeFont.font(
                mapOf("head" to ByteArray(54), "cmap" to ByteArray(4), "CFF " to ByteArray(4)),
                magic = "OTTO",
            )
        assertTrue(ok(bytes).cff)
    }

    @Test
    fun variableFontWithFullRangeGetsFiveWeights() {
        val info = ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wght", 100, 900)))))
        assertTrue(info.variable)
        assertEquals(listOf(400, 500, 600, 700, 800), info.weights)
    }

    @Test
    fun variableWeightsAreLimitedToAxisRange() {
        assertEquals(listOf(400, 500, 600, 700), ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wght", 300, 700))))).weights)
        // Seluruh rentang di bawah 400: satu bobot, dijepit ke batas atas.
        assertEquals(listOf(300), ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wght", 100, 300))))).weights)
        // Seluruh rentang di atas 800: dijepit ke batas bawah.
        assertEquals(listOf(850), ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wght", 850, 900))))).weights)
    }

    @Test
    fun weightAxisIsFoundAmongOtherAxes() {
        val info = ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wdth", 75, 125), Triple("wght", 200, 800)))))
        assertTrue(info.variable)
        assertEquals(listOf(400, 500, 600, 700, 800), info.weights)
    }

    @Test
    fun variableFontWithoutWeightAxisIsTreatedAsStatic() {
        val info = ok(FakeFont.ttf(mapOf("fvar" to FakeFont.fvar(Triple("wdth", 75, 125)), "OS/2" to FakeFont.os2(500))))
        assertFalse(info.variable)
        assertEquals(listOf(500), info.weights)
    }

    @Test
    fun rejectsNonFonts() {
        assertEquals(SfntProblem.TooShort, bad(ByteArray(5)))
        assertEquals(SfntProblem.NotSfnt, bad(ByteArray(64) { 7 }))
        assertEquals(SfntProblem.NotSfnt, bad("<html>hello world, this is not a font</html>".encodeToByteArray()))
    }

    @Test
    fun collectionsAndWebFontsHaveOwnReasons() {
        val ttc = "ttcf".encodeToByteArray() + ByteArray(40)
        assertEquals(SfntProblem.Collection, bad(ttc))
        assertEquals(SfntProblem.WebFont, bad("wOFF".encodeToByteArray() + ByteArray(40)))
        assertEquals(SfntProblem.WebFont, bad("wOF2".encodeToByteArray() + ByteArray(40)))
    }

    @Test
    fun truncatedDirectoryOrTableIsRejected() {
        val good = FakeFont.ttf()
        assertEquals(SfntProblem.Truncated, bad(good.copyOf(20))) // direktori terpotong
        assertEquals(SfntProblem.Truncated, bad(good.copyOf(good.size - 1))) // isi tabel terakhir terpotong
        val zeroTables = good.copyOf(12).also { it[4] = 0; it[5] = 0 }
        assertEquals(SfntProblem.Truncated, bad(zeroTables))
    }

    @Test
    fun requiresHeadCmapAndOutlines() {
        assertEquals(SfntProblem.MissingTables, bad(FakeFont.font(mapOf("head" to ByteArray(54), "glyf" to ByteArray(4)))))
        assertEquals(SfntProblem.MissingTables, bad(FakeFont.font(mapOf("cmap" to ByteArray(4), "glyf" to ByteArray(4)))))
        assertEquals(SfntProblem.MissingTables, bad(FakeFont.font(mapOf("head" to ByteArray(54), "cmap" to ByteArray(4)))))
    }

    @Test
    fun trueTagMagicIsAccepted() {
        val bytes = FakeFont.font(mapOf("head" to ByteArray(54), "cmap" to ByteArray(4), "glyf" to ByteArray(4)), magic = "true")
        assertEquals(listOf(400), ok(bytes).weights)
    }
}

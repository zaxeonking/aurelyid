package com.musicverse.shared.designsystem

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeFiles(var result: FontWriteResult = FontWriteResult.Ok) : CustomFontFiles {
    val stored = LinkedHashMap<String, ByteArray>()
    var writes = 0

    override suspend fun write(
        name: String,
        bytes: ByteArray,
    ): FontWriteResult {
        if (result != FontWriteResult.Ok) return result
        writes++
        stored[name] = bytes
        return FontWriteResult.Ok
    }

    override suspend fun delete(name: String) {
        stored.remove(name)
    }

    override suspend fun deleteAllExcept(keep: String?) {
        stored.keys.filter { it != keep }.forEach { stored.remove(it) }
    }
}

/** Penyimpanan yang menolak tulis `set` (mis. disk penuh) tetapi tetap bisa dibaca. */
private class FailingSetStore(private val inner: KeyValueStore = InMemoryKeyValueStore()) : KeyValueStore by inner {
    var failSet = false

    override suspend fun set(
        key: String,
        value: String,
    ): AppResult<Unit> = if (failSet) Outcome.Err(MvError.Storage(StorageError.Invalid)) else inner.set(key, value)
}

class CustomFontTest {
    private fun font(
        family: String,
        extra: Map<String, ByteArray> = emptyMap(),
    ) = FakeFont.ttf(mapOf("name" to FakeFont.nameTable(FakeFont.NameRec(3, 0x0409, 1, family))) + extra)

    @Test
    fun textRoundTrips() {
        val choice = CustomFontChoice("custom-0123abcd.ttf", "Inter \"Display\"", listOf(400, 700), variable = true)
        val back = readCustomFont(customFontText(choice))!!
        assertEquals("custom-0123abcd.ttf", back.file)
        assertEquals("Inter \"Display\"", back.family)
        assertEquals(listOf(400, 700), back.weights)
        assertTrue(back.variable)
    }

    @Test
    fun readRejectsBrokenOrUnsafeData() {
        assertNull(readCustomFont(null))
        assertNull(readCustomFont(""))
        assertNull(readCustomFont("not json"))
        assertNull(readCustomFont("[]"))
        val unsafe = "{\"file\":\"../../x.ttf\",\"family\":\"X\",\"weights\":[400]}"
        assertNull(readCustomFont(unsafe))
        assertNull(readCustomFont("{\"file\":\"custom-0123abcd.ttf\",\"family\":\"X\",\"weights\":[]}"))
        assertNull(readCustomFont("{\"file\":\"custom-0123abcd.ttf\",\"family\":\"  \",\"weights\":[400]}"))
        assertNull(readCustomFont("{\"file\":\"custom-0123abcd.exe\",\"family\":\"X\",\"weights\":[400]}"))
    }

    @Test
    fun readNormalisesWeightsAndIgnoresUnknownKeys() {
        val raw = "{\"file\":\"custom-0123abcd.otf\",\"family\":\"X\",\"weights\":[700,400,400,5000],\"extra\":1}"
        val c = readCustomFont(raw)!!
        assertEquals(listOf(400, 700), c.weights)
        assertFalse(c.variable)
    }

    @Test
    fun fileNameFollowsContent() {
        val a = font("A")
        val b = font("B")
        assertEquals(customFontFileName(a, cff = false), customFontFileName(a.copyOf(), cff = false))
        assertNotEquals(customFontFileName(a, cff = false), customFontFileName(b, cff = false))
        assertTrue(customFontFileName(a, cff = false).endsWith(".ttf"))
        assertTrue(customFontFileName(a, cff = true).endsWith(".otf"))
        assertTrue(isSafeCustomFontFileName(customFontFileName(a, cff = false)))
        // Kosong -> nilai awal FNV-1a.
        assertEquals("custom-811c9dc5.ttf", customFontFileName(ByteArray(0), cff = false))
        // Vektor FNV-1a 32 bit yang diketahui: "a" -> e40c292c.
        assertEquals("custom-e40c292c.ttf", customFontFileName("a".encodeToByteArray(), cff = false))
    }

    @Test
    fun familyFallsBackToFileName() {
        assertEquals("Inter Regular", familyFromFileName("Inter_Regular.ttf"))
        assertEquals("My Font", familyFromFileName("My-Font.otf"))
        assertEquals("NoExt", familyFromFileName("NoExt"))
        assertEquals("Custom font", familyFromFileName(null))
        assertEquals("Custom font", familyFromFileName(".ttf"))
    }

    @Test
    fun importWritesCopyRecordsChoiceAndPublishesState() =
        runTest {
            val store = InMemoryKeyValueStore()
            val files = FakeFiles()
            val m = CustomFontManager(store, files)
            val r = m.importFont(font("Inter"), "x.ttf") as FontImportResult.Ok
            assertEquals("Inter", r.choice.family)
            assertEquals(listOf(r.choice.file), files.stored.keys.toList())
            assertEquals(r.choice.file, readCustomFont(store.get(CUSTOM_FONT_KEY))?.file)
            assertEquals(r.choice.file, m.choice.value?.file)
        }

    @Test
    fun importUsesFileNameWhenFontHasNoName() =
        runTest {
            val m = CustomFontManager(InMemoryKeyValueStore(), FakeFiles())
            val r = m.importFont(FakeFont.ttf(), "Cool_Face.ttf") as FontImportResult.Ok
            assertEquals("Cool Face", r.choice.family)
        }

    @Test
    fun replacingFontDeletesTheOldCopyOnlyAfterSuccess() =
        runTest {
            val files = FakeFiles()
            val m = CustomFontManager(InMemoryKeyValueStore(), files)
            val first = (m.importFont(font("One"), null) as FontImportResult.Ok).choice
            val second = (m.importFont(font("Two"), null) as FontImportResult.Ok).choice
            assertNotEquals(first.file, second.file)
            assertEquals(listOf(second.file), files.stored.keys.toList())
            assertEquals("Two", m.choice.value?.family)
        }

    @Test
    fun importingTheSameFontAgainDoesNotRewriteTheFile() =
        runTest {
            val files = FakeFiles()
            val m = CustomFontManager(InMemoryKeyValueStore(), files)
            m.importFont(font("Same"), null)
            m.importFont(font("Same"), null)
            assertEquals(1, files.writes)
            assertEquals(1, files.stored.size)
        }

    @Test
    fun invalidAndOversizedFilesLeaveEverythingUntouched() =
        runTest {
            val store = InMemoryKeyValueStore()
            val files = FakeFiles()
            val m = CustomFontManager(store, files)
            val good = (m.importFont(font("Keep"), null) as FontImportResult.Ok).choice

            val bad = m.importFont("<html>".encodeToByteArray() + ByteArray(40), "page.ttf") as FontImportResult.Invalid
            assertEquals(SfntProblem.NotSfnt, bad.problem)

            val big = m.importFont(ByteArray(CUSTOM_FONT_MAX_BYTES + 1), "big.ttf")
            assertEquals(FontImportResult.TooLarge, big)

            assertEquals(good.file, m.choice.value?.file)
            assertEquals(listOf(good.file), files.stored.keys.toList())
            assertEquals(good.file, readCustomFont(store.get(CUSTOM_FONT_KEY))?.file)
        }

    @Test
    fun failedCopyKeepsThePreviousChoice() =
        runTest {
            val files = FakeFiles()
            val m = CustomFontManager(InMemoryKeyValueStore(), files)
            val good = (m.importFont(font("Keep"), null) as FontImportResult.Ok).choice
            files.result = FontWriteResult.Failed
            assertEquals(FontImportResult.StorageFailed, m.importFont(font("New"), null))
            assertEquals(good.file, m.choice.value?.file)
            assertEquals(listOf(good.file), files.stored.keys.toList())
        }

    @Test
    fun fontTheDeviceCannotLoadIsReportedAndNotRecorded() =
        runTest {
            val store = InMemoryKeyValueStore()
            val files = FakeFiles(FontWriteResult.Unloadable)
            val m = CustomFontManager(store, files)
            assertEquals(FontImportResult.Unloadable, m.importFont(font("Broken"), null))
            assertNull(m.choice.value)
            assertNull(store.get(CUSTOM_FONT_KEY))
            assertTrue(files.stored.isEmpty())
        }

    @Test
    fun failedRecordRemovesTheNewCopyAndKeepsTheOldChoice() =
        runTest {
            val store = FailingSetStore()
            val files = FakeFiles()
            val m = CustomFontManager(store, files)
            val good = (m.importFont(font("Keep"), null) as FontImportResult.Ok).choice
            store.failSet = true
            assertEquals(FontImportResult.StorageFailed, m.importFont(font("New"), null))
            assertEquals(good.file, m.choice.value?.file)
            assertEquals(listOf(good.file), files.stored.keys.toList())
            assertEquals(good.file, readCustomFont(store.get(CUSTOM_FONT_KEY))?.file)
        }

    @Test
    fun resetRemovesChoiceKeyAndCopy() =
        runTest {
            val store = InMemoryKeyValueStore()
            val files = FakeFiles()
            val m = CustomFontManager(store, files)
            m.importFont(font("Gone"), null)
            assertTrue(m.reset())
            assertNull(m.choice.value)
            assertNull(store.get(CUSTOM_FONT_KEY))
            assertTrue(files.stored.isEmpty())
            assertTrue(m.reset()) // tanpa pilihan = tetap berhasil
        }

    @Test
    fun restoreLoadsSavedChoiceAndSweepsStrayCopies() =
        runTest {
            val store = InMemoryKeyValueStore()
            val files = FakeFiles()
            val first = CustomFontManager(store, files)
            val saved = (first.importFont(font("Saved"), null) as FontImportResult.Ok).choice
            files.stored["custom-deadbeef.ttf"] = ByteArray(8) // sisa impor yang terputus

            val again = CustomFontManager(store, files)
            assertNull(again.choice.value)
            again.restore()
            assertEquals("Saved", again.choice.value?.family)
            assertEquals(listOf(saved.file), files.stored.keys.toList())
        }

    @Test
    fun restoreWithBrokenRecordFallsBackToDefaultAndClearsCopies() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(CUSTOM_FONT_KEY, "{broken")
            val files = FakeFiles().also { it.stored["custom-00000000.ttf"] = ByteArray(4) }
            val m = CustomFontManager(store, files)
            m.restore()
            assertNull(m.choice.value)
            assertTrue(files.stored.isEmpty())
        }
}

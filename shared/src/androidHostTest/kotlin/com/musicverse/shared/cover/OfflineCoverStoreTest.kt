package com.musicverse.shared.cover

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineCoverStoreTest {
    private fun dir() = Files.createTempDirectory("covers").toFile().also { it.deleteOnExit() }

    private fun bytes(n: Int, fill: Byte = 1) = ByteArray(n) { fill }

    @Test
    fun missingThenSavedThenReadBack() {
        val store = OfflineCoverStore(dir())
        val url = "https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"
        assertNull(store.get(url))
        assertNotNull(store.saveIfMissing(url, bytes(200)))
        assertContentEquals(bytes(200), store.get(url)!!.readBytes())
    }

    @Test
    fun sizeVariantsOfSameImageShareOneFile() {
        val store = OfflineCoverStore(dir())
        store.saveIfMissing("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj", bytes(100, 7))
        val other = store.get("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj")
        assertNotNull(other)
        assertEquals(100, other.length().toInt())
    }

    @Test
    fun saveIfMissingKeepsFirstFileAndRejectsTinyData() {
        val store = OfflineCoverStore(dir())
        val url = "https://i.scdn.co/image/ab67616d0000b273aaaa"
        assertNull(store.saveIfMissing(url, bytes(10)))
        store.saveIfMissing(url, bytes(100, 1))
        store.saveIfMissing(url, bytes(100, 2))
        assertEquals(1.toByte(), store.get(url)!!.readBytes()[0])
    }

    @Test
    fun trimDropsLeastRecentlyUsedFirst() {
        val d = dir()
        val store = OfflineCoverStore(d, maxBytes = 250)
        val a = "https://x.test/a.jpg"
        val b = "https://x.test/b.jpg"
        val c = "https://x.test/c.jpg"
        store.saveIfMissing(a, bytes(100))
        store.saveIfMissing(b, bytes(100))
        store.fileFor(a).setLastModified(1_000)
        store.fileFor(b).setLastModified(2_000)
        store.saveIfMissing(c, bytes(100))
        store.fileFor(c).setLastModified(3_000)
        store.trim()
        assertFalse(store.fileFor(a).exists(), "paling lama dipakai harus terhapus")
        assertTrue(store.fileFor(b).exists())
        assertTrue(store.fileFor(c).exists())
    }
}

package com.aadil.novaupdater

import com.aadil.novaupdater.core.DexScan
import com.aadil.novaupdater.core.DexSdkHints
import com.aadil.novaupdater.core.Trackers
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Isolated class-table fixtures. These are metadata samples, never executable APKs. */
class DexSdkHintsTest {
    private val adjust = "Lcom/adjust/sdk/Example;"
    private val unrelated = "Lorg/example/Local;"

    /** All strings are type references, but only the first [defined] types have class definitions. */
    private fun dex(vararg names: String, defined: Int = names.size): ByteArray {
        val typesAt = 112 + 4 * names.size
        val defsAt = typesAt + 4 * names.size
        val dataAt = defsAt + 32 * defined
        val size = (dataAt + names.sumOf { it.length + 2 } + 3) and -4
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("dex\n039\u0000".toByteArray())
        buf.putInt(32, size).putInt(36, 112).putInt(40, 0x12345678)
        buf.putInt(56, names.size).putInt(60, 112)
        buf.putInt(64, names.size).putInt(68, typesAt)
        buf.putInt(96, defined).putInt(100, defsAt)
        buf.putInt(104, size - dataAt).putInt(108, dataAt)
        buf.position(dataAt)
        names.forEachIndexed { i, name ->
            require(name.length < 128 && name.all { it.code < 128 })
            buf.putInt(112 + 4 * i, buf.position())
            buf.putInt(typesAt + 4 * i, i)
            if (i < defined) buf.putInt(defsAt + 32 * i, i)
            buf.put(name.length.toByte()).put(name.toByteArray()).put(0)
        }
        return buf.array()
    }

    private fun scan(vararg entries: Pair<String, ByteArray>): DexScan {
        val file = Files.createTempFile("classes-test", ".apk").toFile()
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                for ((name, bytes) in entries) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            return runBlocking { DexSdkHints.scan(file) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun everyRuleMatchesAClassAndRejectsLookalikes() {
        val rules = Trackers.SIGNATURES.map { it.first }
        val names = rules.map { it.replace('.', '/') }
        val good = scan("classes.dex" to dex(*names.map { "L$it/Example;" }.toTypedArray()))
        assertEquals(rules.toSet(), good.matches.map { it.rule }.toSet())
        val near = scan("classes.dex" to dex(*names.map { "L${it}x/Example;" }.toTypedArray()))
        assertEquals(rules.size, near.classes)
        assertTrue(near.matches.isEmpty())
    }

    @Test
    fun unimplementedTypeReferencesAndAssetNamesAreNotDefinitions() {
        val result = scan(
            "classes.dex" to dex(unrelated, adjust, defined = 1),
            "assets/classes.dex" to dex(adjust),
            "assets/com.adjust.sdk.Example" to byteArrayOf(),
        )
        assertEquals(1, result.found)
        assertEquals(1, result.classes)
        assertTrue(result.matches.isEmpty())
    }

    @Test
    fun multidexReportsAClassAndPathOncePerRule() {
        val result = scan(
            "classes.dex" to dex(unrelated),
            "classes2.dex" to dex(adjust, "Lcom/adjust/sdk/Other;"),
            "classes10.dex" to dex("Lcom/adjust/sdk/More;"),
        )
        assertEquals(3, result.scanned)
        assertEquals(4, result.classes)
        val match = result.matches.single()
        assertEquals("classes2.dex", match.dexName)
        assertEquals("com.adjust.sdk.Example", match.className)
        assertEquals("com.adjust.sdk", match.rule)
    }

    @Test
    fun nameReferencesUseClassAndTypeIndices() {
        val bytes = dex(unrelated, adjust, defined = 1)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(buf.getInt(100), 1)
        assertEquals("Adjust", scan("classes.dex" to bytes).matches.single().label)
        buf.putInt(buf.getInt(68) + 4, 0)
        val result = scan("classes.dex" to bytes)
        assertEquals(1, result.scanned)
        assertTrue(result.matches.isEmpty())
    }

    @Test
    fun partialScanKeepsOnlyEvidenceFromReadableFiles() {
        val broken = dex(adjust, "Lbroken")
        val result = scan(
            "classes.dex" to broken,
            "classes2.dex" to dex("Lio/branch/Example;"),
            "classes3.dex" to byteArrayOf(1),
        )
        assertEquals(3, result.found)
        assertEquals(1, result.scanned)
        assertEquals(1, result.classes)
        assertEquals("Branch", result.matches.single().label)
        assertTrue(result.summary.startsWith("Partial"))
    }

    @Test
    fun incorrectZipCrcDiscardsAllEvidenceForTheEntry() {
        val file = Files.createTempFile("crc-test", ".apk").toFile()
        try {
            val bytes = dex(adjust)
            ZipOutputStream(file.outputStream()).use { zip ->
                val entry = ZipEntry("classes.dex").apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
            // Flip an unused header byte in the stored data, leaving the class tables intact.
            val content = file.readBytes()
            val dataAt = 30 + "classes.dex".length
            assertEquals('d'.code, content[dataAt].toInt())
            content[dataAt + 8] = 1
            file.writeBytes(content)
            val result = runBlocking { DexSdkHints.scan(file) }
            assertEquals(1, result.found)
            assertEquals(0, result.scanned)
            assertEquals(0, result.classes)
            assertTrue(result.matches.isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun noDexAndUnsupportedFormatsRemainUnknown() {
        val future = dex(adjust).apply { this[5] = '4'.code.toByte(); this[6] = '1'.code.toByte() }
        for (result in listOf(scan(), scan("classes.dex" to future), scan("classes.dex" to ByteArray(112)))) {
            assertTrue(result.matches.isEmpty())
            assertTrue(result.summary.startsWith("Unknown"))
        }
    }

    @Test
    fun brokenOffsetsAndSizesDoNotProduceMatches() {
        for (field in listOf(32, 36, 40, 56, 60, 64, 68, 96, 100, 104, 108, 112, 116, 120)) {
            val bytes = dex(adjust)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(field, Int.MAX_VALUE)
            val result = scan("classes.dex" to bytes)
            assertEquals("field at $field", 0, result.scanned)
            assertTrue(result.matches.isEmpty())
        }
    }

    @Test
    fun scanStopsAtEntryBudgetAndReportsPartialCoverage() {
        val entries = (1..33).map { n ->
            val name = if (n == 1) "classes.dex" else "classes$n.dex"
            name to dex(if (n == 33) adjust else unrelated)
        }
        val result = scan(*entries.toTypedArray())
        assertEquals(33, result.found)
        assertEquals(32, result.scanned)
        assertTrue(result.matches.isEmpty())
        assertTrue(result.summary.startsWith("Partial"))
    }

    @Test
    fun alreadyCancelledScanNeverReturnsAnUnknownResult() = runBlocking {
        var entered = false
        var returned = false
        val child = launch {
            cancel()
            entered = true
            DexSdkHints.scan(File("not-opened.apk"))
            returned = true
        }
        child.join()
        assertTrue(entered)
        assertTrue(child.isCancelled)
        assertFalse(returned)
    }
}

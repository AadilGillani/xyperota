package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

class WorkspaceSqlitePolicyTest {
    private fun header(): ByteArray = ByteArray(100).apply {
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(this)
        this[18] = 1
        this[19] = 1
    }

    @Test fun standaloneHeaderRejectsWalAndMalformed() {
        assertTrue(WorkspaceSqlitePolicy.validHeader(header()))
        assertFalse(WorkspaceSqlitePolicy.validHeader(header().apply { this[18] = 2 }))
        assertFalse(WorkspaceSqlitePolicy.validHeader(header().apply { this[19] = 2 }))
        assertFalse(WorkspaceSqlitePolicy.validHeader(ByteArray(100)))
        assertFalse(WorkspaceSqlitePolicy.validHeader(header().take(40).toByteArray()))
    }

    @Test fun onlyOrdinaryTablesAndBoundedIdentifiers() {
        assertTrue(WorkspaceSqlitePolicy.ordinaryTable("records", 4, "CREATE TABLE records"))
        assertFalse(WorkspaceSqlitePolicy.ordinaryTable("sqlite_master", 1, "CREATE TABLE sqlite_master"))
        assertFalse(WorkspaceSqlitePolicy.ordinaryTable("virtual", 0, "CREATE VIRTUAL TABLE x"))
        assertFalse(WorkspaceSqlitePolicy.ordinaryTable("view", 1, "CREATE VIEW x"))
        assertFalse(WorkspaceSqlitePolicy.validIdentifier("x\n"))
        assertFalse(WorkspaceSqlitePolicy.validIdentifier("x".repeat(201)))
    }

    @Test fun queryQuotesIdentifiersAndCapsPreview() {
        assertEquals("\"x\"\"y\"", WorkspaceSqlitePolicy.identifier("x\"y"))
        val sql = WorkspaceSqlitePolicy.select("t\"; DROP TABLE x; --", listOf("c\"x"))
        assertTrue(sql.contains("FROM main.\"t\"\"; DROP TABLE x; --\" LIMIT 51"))
        assertTrue(sql.contains("typeof(\"c\"\"x\")='blob'"))
        assertTrue(sql.contains("substr(CAST(\"c\"\"x\" AS TEXT),1,200)"))
        try {
            WorkspaceSqlitePolicy.select("t", (1..17).map { "c$it" })
            fail("Expected column cap")
        } catch (_: IllegalArgumentException) {}
    }

    @Test fun privateCopyCleanupAfterReadAndAfterException() {
        val cache = Files.createTempDirectory("xyper-sqlite-test").toFile()
        try {
            val value = WorkspaceSqlitePolicy.withSnapshot(cache, header().inputStream(), 100, {}) { file, evidence ->
                assertTrue(file.exists())
                assertEquals(100L, evidence.bytes)
                File(file.parentFile, file.name + "-wal").writeText("sidecar fixture")
                "done"
            }
            assertEquals("done", value)
            assertTrue(cache.listFiles().orEmpty().isEmpty())
            try {
                WorkspaceSqlitePolicy.withSnapshot(cache, header().inputStream(), 100, {}) { _, _ ->
                    throw CancellationException()
                }
                fail("Expected cancellation")
            } catch (_: CancellationException) {}
            assertTrue(cache.listFiles().orEmpty().isEmpty())
        } finally { cache.deleteRecursively() }
    }

    @Test fun overLimitAndInvalidSourceCleanup() {
        val cache = Files.createTempDirectory("xyper-sqlite-test").toFile()
        try {
            try {
                WorkspaceSqlitePolicy.withSnapshot(cache, header().inputStream(), WorkspaceSqlitePolicy.MAX_BYTES + 1, {}) { _, _ -> fail("unexpected") }
                fail("Expected size refusal")
            } catch (_: IllegalArgumentException) {}
            assertTrue(cache.listFiles().orEmpty().isEmpty())
            try {
                WorkspaceSqlitePolicy.withSnapshot(cache, ByteArray(100).inputStream(), 100, {}) { _, _ -> fail("unexpected") }
                fail("Expected header refusal")
            } catch (_: IllegalArgumentException) {}
            assertTrue(cache.listFiles().orEmpty().isEmpty())
            val oversized = object : java.io.InputStream() {
                var remaining = WorkspaceSqlitePolicy.MAX_BYTES + 1
                override fun read(): Int = if (remaining-- > 0) 0 else -1
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (remaining <= 0) return -1
                    val n = minOf(remaining, len.toLong()).toInt()
                    java.util.Arrays.fill(b, off, off + n, 0.toByte())
                    remaining -= n
                    return n
                }
            }
            try {
                WorkspaceSqlitePolicy.withSnapshot(cache, oversized, null, {}) { _, _ -> fail("unexpected") }
                fail("Expected streamed size refusal")
            } catch (_: IllegalArgumentException) {}
            assertTrue(cache.listFiles().orEmpty().isEmpty())
        } finally { cache.deleteRecursively() }
    }
}

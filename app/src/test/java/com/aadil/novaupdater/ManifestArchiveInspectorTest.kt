package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ManifestArchiveInspectorTest {
    private val components = listOf(
        ManifestComponent("example.Main", ManifestComponentKind.ACTIVITY, true, true, "example", null),
        ManifestComponent("example.Service", ManifestComponentKind.SERVICE, false, true, "example:sync", "example.permission.SYNC"),
        ManifestComponent("example.Provider", ManifestComponentKind.PROVIDER, true, false, "example", null, authority = "example.files"),
    )

    @Test fun filtersByKindExportedAndPermissionWithoutClaimingRisk() {
        assertEquals(components, ManifestInspector.filter(components, null, false, ""))
        assertEquals(listOf(components[1]), ManifestInspector.filter(components, ManifestComponentKind.SERVICE, false, "sync"))
        assertEquals(listOf(components[0], components[2]), ManifestInspector.filter(components, null, true, "example"))
        assertEquals(listOf(components[2]), ManifestInspector.filter(components, null, false, "example.files"))
        assertTrue(ManifestInspector.filter(components, ManifestComponentKind.SERVICE, true, "").isEmpty())
    }

    private fun archive(block: (File) -> Unit) {
        val file = File.createTempFile("inventory-test-", ".apk")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                listOf("AndroidManifest.xml", "classes.dex", "res/layout/main.xml", "assets/sample.txt", "lib/arm64-v8a/libx.so",
                    "META-INF/NOTICE", "../never-extract.txt").forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(byteArrayOf(1, 2, 3))
                    zip.closeEntry()
                }
            }
            block(file)
        } finally { file.delete() }
    }

    @Test fun categorizesArchiveAndReportsSizes() {
        archive { file ->
            val before = file.readBytes()
            val index = ApkArchiveReader.inventory(file)!!
            assertEquals(7, index.entries.size)
            assertFalse(index.truncated)
            assertEquals(1, index.categoryCounts()["Manifest"])
            assertEquals(1, index.categoryCounts()["DEX"])
            assertEquals(1, index.categoryCounts()["Resources"])
            assertEquals(1, index.categoryCounts()["Assets"])
            assertEquals(1, index.categoryCounts()["Native libraries"])
            assertEquals(1, index.categoryCounts()["Metadata"])
            assertEquals("assets/sample.txt", index.search("SAMPLE").single().name)
            assertEquals(3L, index.search("sample").single().uncompressedBytes)
            // Unsafe ZIP paths are only inert strings in this read-only index.
            assertEquals("../never-extract.txt", index.search("never-extract").single().name)
            assertArrayEquals(before, file.readBytes())
        }
    }

    @Test fun boundedAndInvalidArchives() {
        archive { file ->
            val index = ApkArchiveReader.inventory(file, maxEntries = 2)!!
            assertEquals(2, index.entries.size)
            assertTrue(index.truncated)
        }
        val invalid = File.createTempFile("not-an-archive", ".apk")
        try {
            invalid.writeText("not a zip file")
            assertNull(ApkArchiveReader.inventory(invalid))
        } finally { invalid.delete() }
    }

    @Test fun cancellationPropagates() {
        archive { file ->
            var cancelled = false
            try { ApkArchiveReader.inventory(file) { throw java.util.concurrent.CancellationException() } }
            catch (_: java.util.concurrent.CancellationException) { cancelled = true }
            assertTrue(cancelled)
        }
    }
}

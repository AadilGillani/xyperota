package com.aadil.novaupdater.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ManagedAppsTest {
    private fun row(pkg: String, label: String = pkg, system: Boolean = false, updated: Boolean = false,
                    enabled: Boolean = true, last: Long? = null, first: Long? = null, split: Int = 0,
                    sdk: Int? = 33) =
        ManagedApp(pkg, label, "one", 1L, system, updated, enabled, 31, sdk, first, last, split)

    @Test fun filtersDistinguishUserUpdatedSystemAndDisabledApps() {
        val a = row("a", "Zulu")
        val b = row("b", "Alpha", updated = true, enabled = false)
        val c = row("c", "Mid", system = true, split = 1)
        val rows = listOf(a,b,c)
        fun shown(f: ManagedFilter) = ManagedAppLogic.filterAndSort(rows, f, ManagedSort.LABEL, "").map { it.pkg }
        assertEquals(listOf("b","c","a"), shown(ManagedFilter.ALL))
        assertEquals(listOf("a"), shown(ManagedFilter.USER))
        assertEquals(listOf("b","c"), shown(ManagedFilter.SYSTEM))
        assertEquals(listOf("b"), shown(ManagedFilter.DISABLED))
        assertEquals(listOf("c"), shown(ManagedFilter.SPLIT))
    }

    @Test fun searchMatchesVersionLabelAndPackageIgnoringCase() {
        val rows = listOf(row("com.example.alpha", "Zebra"), row("beta", "Other"))
        fun found(q: String) = ManagedAppLogic.filterAndSort(rows, ManagedFilter.ALL, ManagedSort.PACKAGE, q).map { it.pkg }
        assertEquals(listOf("com.example.alpha"), found(" ALPHA "))
        assertEquals(listOf("com.example.alpha"), found("ZEBRA"))
        assertEquals(2, found("ONE").size)
    }

    @Test fun timestampAndSdkSortPutUnknownLastAndBreakTies() {
        val rows = listOf(row("z", last = 50L, first = null, sdk = 34),
            row("a", last = 50L, first = 50L, sdk = null), row("m", last = null, first = 100L, sdk = 35))
        fun sorted(s: ManagedSort) = ManagedAppLogic.filterAndSort(rows, ManagedFilter.ALL, s, "").map { it.pkg }
        assertEquals(listOf("a","z","m"), sorted(ManagedSort.UPDATED))
        assertEquals(listOf("m","a","z"), sorted(ManagedSort.INSTALLED))
        assertEquals(listOf("m","z","a"), sorted(ManagedSort.SDK))
    }

    @Test fun selectionCanSpanFiltersButNeverIncludesMissingPackages() {
        val a = row("a"); val b = row("b")
        assertEquals(listOf(a,b), ManagedAppLogic.selection(listOf(a,b,a), setOf("a","b","missing")))
        assertTrue(ManagedAppLogic.selection(listOf(a), setOf("missing")).isEmpty())
    }

    @Test fun permissionsDoNotFabricateGrantWhenFlagsMissingOrMisaligned() {
        val names = arrayOf("z","a")
        assertEquals(listOf(ManagedPermission("a",false), ManagedPermission("z",true)),
            ManagedAppLogic.permissions(names, intArrayOf(2, 0),2))
        assertTrue(ManagedAppLogic.permissions(names, intArrayOf(2),2).all { it.granted == null })
        assertTrue(ManagedAppLogic.permissions(names, null,2).all { it.granted == null })
    }

    @Test fun fullOnlyBackupEligibilityIsBoundedAndDeduplicated() {
        val a = row("a")
        assertTrue(ManagedAppLogic.shouldBackup(listOf(a),true))
        assertFalse(ManagedAppLogic.shouldBackup(listOf(a),false))
        assertFalse(ManagedAppLogic.shouldBackup(emptyList(),true))
        assertFalse(ManagedAppLogic.shouldBackup(listOf(a,a),true))
        assertFalse(ManagedAppLogic.shouldBackup((1..21).map { row("a$it") },true))
    }

    @Test fun archiveEntryNamesAreNumericAndCannotUseUserPaths() {
        assertEquals("apps/app-000/base.apk", ManagedAppLogic.entryName(0,0))
        assertEquals("apps/app-019/split-127.apk", ManagedAppLogic.entryName(19,127))
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.entryName(-1,0) }
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.entryName(20,0) }
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.entryName(0,128) }
    }

    @Test fun sizeLimitRejectsZeroOrOverflow() {
        assertEquals(100L, ManagedAppLogic.checkedSize(10,90,100))
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.checkedSize(10,91,100) }
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.checkedSize(0,0) }
        assertThrows(IllegalArgumentException::class.java) { ManagedAppLogic.checkedSize(Long.MAX_VALUE,1) }
    }

    @Test fun streamingHashMatchesKnownFixtureAndRejectsOversize() {
        val out = ByteArrayOutputStream()
        val bytes = "abc".toByteArray()
        val digest = streamDigest(bytes.inputStream(), out, 3) {}
        assertEquals(BackupDigest(3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"), digest)
        assertArrayEquals(bytes, out.toByteArray())
        assertThrows(IllegalArgumentException::class.java) { streamDigest(bytes.inputStream(), null, 2) {} }
    }

    @Test fun streamingChecksCancellation() {
        val bytes = "abc".toByteArray()
        assertThrows(IllegalStateException::class.java) {
            streamDigest(bytes.inputStream(), null, 3) { error("cancel fixture") }
        }
    }

    @Test fun archiveVerificationRejectsWrongContentAndUnexpectedEntry() {
        val file = File.createTempFile("managed-fixture", ".zip")
        try {
            val bytes = "apkfixture".toByteArray()
            val manifest = "{}"
            val name = ManagedAppLogic.entryName(0,0)
            val expected = streamDigest(bytes.inputStream(),null,100) {}
            fun write(extra: Boolean = false) = ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry(name)); it.write(bytes); it.closeEntry()
                it.putNextEntry(ZipEntry("manifest.json")); it.write(manifest.toByteArray()); it.closeEntry()
                if (extra) { it.putNextEntry(ZipEntry("../unexpected")); it.write(1); it.closeEntry() }
            }
            write()
            verifyArchive(file, mapOf(name to expected), manifest) {}
            assertThrows(IllegalArgumentException::class.java) {
                verifyArchive(file, mapOf(name to expected.copy(sha256 = "bad")), manifest) {}
            }
            assertThrows(IllegalArgumentException::class.java) {
                verifyArchive(file, mapOf(name to expected), "[]") {}
            }
            write(extra = true)
            assertThrows(IllegalArgumentException::class.java) {
                verifyArchive(file, mapOf(name to expected), manifest) {}
            }
        } finally { file.delete() }
    }

    @Test fun metadataContainsOnlySelectedSnapshotAndNullUnknowns() {
        val row = row("x", sdk = null)
        val json = JSONObject(ManagedAppLogic.metadata(listOf(row)))
        assertEquals(1, json.getInt("count"))
        val data = json.getJSONArray("apps").getJSONObject(0)
        assertEquals("x",data.getString("package"))
        assertTrue(data.isNull("targetSdk"))
        assertTrue(data.isNull("firstInstalledMs"))
        assertFalse(data.has("sourceDir"))
        assertFalse(data.has("androidId"))
    }
}

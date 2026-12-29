package com.aadil.novaupdater

import com.aadil.novaupdater.tools.PermissionHistory
import com.aadil.novaupdater.tools.PermissionSample
import com.aadil.novaupdater.tools.auditGrants
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Isolated JVM fixtures. No installed app inventory or permission changes. */
class PermissionHistoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val root get() = folder.root
    private val pkg = "sample.one"
    private val camera = "android.permission.CAMERA"
    private val mic = "android.permission.RECORD_AUDIO"
    private val sample = PermissionSample(200, 100, 4294967297L, mapOf(camera to false))

    @Test fun readingDoesNotCreateFilesOrScan() {
        assertTrue(PermissionHistory.read(root, pkg).isEmpty())
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test fun grantFlagsAreDistinctFromRequestedOrImplicitFlags() {
        assertEquals(mapOf(camera to true, mic to false), auditGrants(
            arrayOf(camera, mic, "android.permission.INTERNET", "custom.CAMERA"),
            intArrayOf(2 or 4, 4, 2, 2)))
        assertTrue(auditGrants(null, null).isEmpty())
    }

    @Test fun incompleteOrDuplicateEvidenceCannotBecomeRevocation() {
        assertThrows(IllegalArgumentException::class.java) { auditGrants(arrayOf(camera), null) }
        assertThrows(IllegalArgumentException::class.java) { auditGrants(null, intArrayOf(2)) }
        assertThrows(IllegalArgumentException::class.java) { auditGrants(arrayOf(camera), intArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { auditGrants(arrayOf(camera, camera), intArrayOf(2, 0)) }
    }

    @Test fun sameVersionGrantAndLossBothShowWithoutAnUpdate() {
        val granted = sample.copy(observed = 300, grants = mapOf(camera to true))
        assertEquals(listOf(camera), granted.changesFrom(sample))
        assertEquals(listOf(camera), sample.copy(observed = 400).changesFrom(granted))
        assertTrue(granted.copy(versionCode = 123).changesFrom(granted).isEmpty())
    }

    @Test fun absentAndNotGrantedStayDistinct() {
        val newer = sample.copy(grants = mapOf(mic to false))
        assertEquals(listOf(camera, mic), newer.changesFrom(sample))
        assertNull(newer.grants[camera])
        assertEquals(false, newer.grants[mic])
    }

    @Test fun noComparisonAcrossReinstallOrUnknownInstallTimes() {
        assertFalse(sample.comparableWith(null))
        for (time in listOf(0L, 999L)) {
            val next = sample.copy(firstInstall = time, grants = mapOf(camera to true))
            assertFalse(next.comparableWith(sample))
            assertTrue(next.changesFrom(sample).isEmpty())
        }
        assertFalse(sample.copy(firstInstall = 0).comparableWith(sample.copy(firstInstall = 0)))
    }

    @Test fun diskRoundTripKeepsFiveNewestInCaptureOrderEvenWithClockChange() {
        val input = listOf(220L, 225L, 230L, 200L, 200L, 240L).map { sample.copy(observed = it) }
        input.forEach { row -> PermissionHistory.capture(root, pkg) { row } }
        assertEquals(input.takeLast(5).reversed(), PermissionHistory.read(root, pkg))
    }

    @Test fun clearingOnePackageLeavesOtherRecordsIntact() {
        for (id in listOf(pkg, "sample.two")) PermissionHistory.capture(root, id) { sample }
        PermissionHistory.clear(root, pkg)
        assertTrue(PermissionHistory.read(root, pkg).isEmpty())
        assertEquals(listOf(sample), PermissionHistory.read(root, "sample.two"))
    }

    @Test fun failedScanLeavesPriorDataIntact() {
        PermissionHistory.capture(root, pkg) { sample }
        assertThrows(IOException::class.java) { PermissionHistory.capture(root, pkg) { throw IOException() } }
        assertThrows(IllegalArgumentException::class.java) {
            PermissionHistory.capture(root, pkg) { sample.copy(grants = mapOf("private.custom" to true)) }
        }
        assertEquals(listOf(sample), PermissionHistory.read(root, pkg))
    }

    @Test fun damagedHistoryIsNeverReplacedByAnotherScan() {
        PermissionHistory.capture(root, pkg) { sample }
        val file = root.walkTopDown().single { it.isFile }
        val broken = file.readBytes().dropLast(1).toByteArray()
        file.writeBytes(broken)
        assertThrows(IOException::class.java) { PermissionHistory.capture(root, pkg) { sample } }
        assertArrayEquals(broken, file.readBytes())
    }

    @Test fun noPathOutsideTheSelectedPackage() {
        for (id in listOf("", "..", "../sample", "sample/one", "/tmp/fake")) {
            assertThrows(IllegalArgumentException::class.java) { PermissionHistory.capture(root, id) { sample } }
            assertThrows(IllegalArgumentException::class.java) { PermissionHistory.clear(root, id) }
        }
        assertTrue(root.listFiles()!!.isEmpty())
    }
}

package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import java.io.ByteArrayInputStream
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Synthetic package records. No signing, install, device or network. */
class InspectionStateTest {
    private val pkg = "com.aadil.turboenhancer.full"
    private val one = "11".repeat(32)
    private val two = "22".repeat(32)
    private val three = "33".repeat(32)
    private fun layout(path: String = "/sample/split.apk", code: Int = 1) =
        InstalledApks.snapshot("/sample/base.apk", 0, arrayOf("config"), arrayOf(path),
            arrayOf("config"), intArrayOf(code))
    private val identity = UpdateReview.Installed(pkg, 18L, 10L, 20L, setOf(two), listOf(one, two), layout())
    private val original = InspectionState(identity, "1.5.0-test.3", mapOf("demo" to true))

    private fun reject(replacement: InspectionState?, first: InspectionState? = original) {
        var reads = 0
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                stableInspection(pkg, false, { if (++reads == 1) first else replacement }, { it }) { "stale" }
            }
        }
        assertEquals(2, reads)
        assertFalse(error.message.orEmpty().contains(pkg))
        assertFalse(error.message.orEmpty().contains(two))
        assertFalse(error.message.orEmpty().contains("/sample"))
    }

    @Test fun stableRecordReturnsOnlyTheFirstObservation() = runBlocking {
        val later = original.copy(identity = identity.copy(layout = layout()))
        var reads = 0
        val result = stableInspection(pkg, true, { if (++reads == 1) original else later }, { it }) {
            assertEquals(1, reads)
            it
        }
        assertSame(original, result)
        assertEquals(2, reads)
    }

    @Test fun pickedFileCanRemainWithoutAVisibleBaseline() = runBlocking {
        var calls = 0
        val absent: () -> InspectionState? = { calls++; null }
        val value = stableInspection(pkg, false, absent, { it }) { it == null }
        assertTrue(value)
        assertEquals(2, calls)
    }

    @Test fun installedOnlyRequiresVisibilityBeforeAnalysis() {
        val absent: () -> InspectionState? = { null }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { stableInspection(pkg, true, absent, { it }) { fail("Unexpected scan") } }
        }
    }

    @Test fun differentEditionCannotStartAReport() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                stableInspection("com.aadil.turboenhancer", true, { original }, { it }) { fail("Wrong edition") }
            }
        }
    }

    @Test fun changingVisibilityInvalidatesPickedComparisons() {
        reject(null)
        reject(original, null)
    }

    @Test fun signerRotationOrChangedHistoryInvalidatesAReport() {
        reject(original.copy(identity = identity.copy(current = setOf(three), history = listOf(one, two, three))))
        reject(original.copy(identity = identity.copy(history = listOf(two))))
        reject(original.copy(identity = identity.copy(current = setOf(two, three), history = emptyList())))
        reject(original.copy(identity = identity.copy(current = emptySet(), history = emptyList())))
    }

    @Test fun versionOrInstallTimeChangeInvalidatesAReport() {
        reject(original.copy(identity = identity.copy(code = (1L shl 32) + 18)))
        reject(original.copy(versionName = "changed"))
        reject(original.copy(identity = identity.copy(firstInstall = 11)))
        reject(original.copy(identity = identity.copy(lastUpdate = 21)))
    }

    @Test fun changedGrantOrLostFlagsCannotBeShownAsCurrent() {
        reject(original.copy(grants = mapOf("demo" to false)))
        reject(original.copy(grants = null))
        assertEquals("InspectionState(redacted)", original.toString())
    }

    @Test fun sameCodeSplitReplacementOrRevisionInvalidatesAReport() {
        reject(original.copy(identity = identity.copy(layout = layout("/sample/replaced.apk"))))
        reject(original.copy(identity = identity.copy(layout = layout(code = 2))))
    }

    @Test fun cancellationDuringScanSkipsTheSecondLookup() = runBlocking {
        var calls = 0
        var delivered = false
        val job = launch {
            stableInspection(pkg, false, { calls++; original }, { it }) {
                currentCoroutineContext().job.cancel(CancellationException("fixture"))
            }
            delivered = true
        }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(delivered)
        assertEquals(1, calls)
    }

    @Test fun changedBaselineDiscardsThePrivateFileCopy() {
        val dir = Files.createTempDirectory("apk-check").toFile()
        try {
            var next = original
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    withInspectionCopy(dir, { ByteArrayInputStream(byteArrayOf(1, 2)) }) { file, _ ->
                        stableInspection(pkg, false, { next }, { it }) {
                            assertTrue(file.isFile)
                            next = original.copy(versionName = "different")
                        }
                    }
                }
            }
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally {
            dir.delete()
        }
    }
}

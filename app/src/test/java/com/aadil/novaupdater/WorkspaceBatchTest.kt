package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class WorkspaceBatchTest {
    @Test fun selectionCapsAndInvertsShownOnly() {
        val ids = (1..40).map { it.toString() }
        assertEquals(ids.take(20).toSet(), WorkspaceBatch.selectVisible(emptySet(), ids, false))
        assertEquals(setOf("2", "4"), WorkspaceBatch.selectVisible(setOf("1", "3", "hidden"), ids.take(4), true))
        assertEquals(emptySet<String>(), WorkspaceBatch.selectVisible(setOf("1"), listOf("1"), true))
    }

    @Test fun extensionAndNumberingPreserveOriginalCase() {
        assertNull(WorkspaceBatch.extension(".hidden"))
        assertNull(WorkspaceBatch.extension("noext"))
        assertEquals("apk", WorkspaceBatch.extension("foo.APK"))
        val files = listOf(BatchName("a", "foo.APK"), BatchName("b", "notes"))
        val plan = WorkspaceBatch.renamePlan(files, files, BatchRenameMode.NUMBERED, prefix = "item_", start = 9)
        assertTrue(WorkspaceBatch.canExecute(plan))
        assertEquals(listOf("item_009.APK", "item_010"), plan.map { it.newName })
    }

    @Test fun literalRejectsMissingChangesAndInvalidNames() {
        val files = listOf(BatchName("a", "foo.txt"))
        val unchanged = WorkspaceBatch.renamePlan(files, files, BatchRenameMode.LITERAL, "absent", "safe")
        assertFalse(WorkspaceBatch.canExecute(unchanged))
        assertEquals(BatchNameStatus.UNCHANGED, unchanged.single().status)
        val invalid = WorkspaceBatch.renamePlan(files, files, BatchRenameMode.LITERAL, "foo", "../bad")
        assertEquals(BatchNameStatus.INVALID, invalid.single().status)
    }

    @Test fun collisionsAndChainedTargetsAreRejected() {
        val files = listOf(BatchName("a", "file.txt"), BatchName("b", "file1.txt"))
        val chain = WorkspaceBatch.renamePlan(files, files, BatchRenameMode.LITERAL, "file", "file1")
        assertEquals(BatchNameStatus.CONFLICT, chain.first().status)
        assertFalse(WorkspaceBatch.canExecute(chain))
        val selected = listOf(BatchName("a", "foo.txt"), BatchName("b", "bar.txt"))
        val collision = WorkspaceBatch.renamePlan(selected, selected + BatchName("c", "P001.TXT"), BatchRenameMode.NUMBERED, prefix = "p")
        assertEquals(BatchNameStatus.CONFLICT, collision.first().status)
        val dup = WorkspaceBatch.renamePlan(listOf(BatchName("x", "a1.txt"), BatchName("y", "a11.txt")), emptyList(),
            BatchRenameMode.LITERAL, "1", "")
        assertTrue(dup.all { it.status == BatchNameStatus.CONFLICT })
    }

    @Test fun transferPreflightRequiresKnownSizeAndRejectsCollisions() {
        val good = listOf(BatchName("a", "x.txt", 10), BatchName("b", "y.txt", 20))
        assertTrue(WorkspaceBatch.canExecute(WorkspaceBatch.transferPlan(good, emptyList())))
        assertFalse(WorkspaceBatch.canExecute(WorkspaceBatch.transferPlan(good, listOf("X.TXT"))))
        assertFalse(WorkspaceBatch.canExecute(WorkspaceBatch.transferPlan(listOf(BatchName("a", "x.txt")), emptyList())))
        val tooLarge = (1..20).map { BatchName(it.toString(), "x$it.txt", 32L * 1024 * 1024) }
        assertFalse(WorkspaceBatch.canExecute(WorkspaceBatch.transferPlan(tooLarge, emptyList())))
    }

    @Test fun queueReportsFailuresThenContinues() = runBlocking {
        val names = listOf(BatchName("a", "a", 1), BatchName("b", "b", 1), BatchName("c", "c", 1))
        val plan = WorkspaceBatch.transferPlan(names, emptyList())
        val results = mutableListOf<BatchResult>()
        val progress = mutableListOf<Int>()
        WorkspaceBatch.runQueue(plan, {}, { i, total, _ -> assertEquals(3, total); progress.add(i) }, { results.add(it) }) { row ->
            if (row.id == "b") throw IllegalStateException()
            BatchResult(row.oldName, true, "Verified")
        }
        assertEquals(listOf(true, false, true), results.map { it.success })
        assertEquals(listOf(1, 2, 3), progress)
    }

    @Test fun cancellationRetainsCompletedResultsAndHalts() = runBlocking {
        val plan = WorkspaceBatch.transferPlan(listOf(BatchName("a", "a", 1), BatchName("b", "b", 1)), emptyList())
        val results = mutableListOf<BatchResult>()
        try {
            WorkspaceBatch.runQueue(plan, {}, { _, _, _ -> }, { results.add(it) }) { row ->
                if (row.id == "b") throw CancellationException()
                BatchResult(row.oldName, true, "Verified")
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertEquals(listOf("a"), results.map { it.name })
        }
    }
}

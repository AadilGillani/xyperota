package com.aadil.novaupdater

import com.aadil.novaupdater.ui.StorageHome
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class StorageHomeTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun panesStartTogetherThenNavigateIndependently() {
        val root = temp.root
        temp.newFolder("Download")
        temp.newFolder("DCIM")
        temp.newFile("Download/file.txt")
        val a = StorageHome.list(root, emptyList())!!
        val b = StorageHome.list(root, emptyList())!!
        assertEquals(a, b)
        assertEquals(listOf("DCIM", "Download"), a.entries.map { it.name })
        assertEquals("file.txt", StorageHome.list(root, listOf("Download"))!!.entries.single().name)
        assertEquals(2, b.entries.size)
        assertEquals(0, StorageHome.list(root, listOf("DCIM"))!!.entries.size)
    }

    @Test fun navigationDoesNotFollowLinksOrEscapes() {
        val base = temp.newFolder("shared")
        val other = temp.newFolder("elsewhere")
        Files.createSymbolicLink(base.toPath().resolve("escape"), other.toPath())
        assertTrue(StorageHome.list(base, emptyList())!!.entries.isEmpty())
        for (part in listOf("..", "a/b", "/path", ".", "escape")) {
            assertTrue(runCatching { StorageHome.resolve(base, listOf(part)) }.isFailure)
        }
    }
}

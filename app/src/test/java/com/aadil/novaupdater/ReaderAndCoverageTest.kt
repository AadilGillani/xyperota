package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.community.*
import com.aadil.novaupdater.data.*
import com.aadil.novaupdater.ui.*
import org.junit.Assert.*
import org.junit.Test

class ReaderAndCoverageTest {
    private val room = DirectoryGroup("a", "roms", "Updates", false, null, null)
    private val a = FeedEntry(room, RoomPost("one", "Battery", "Details", "2026-09-01"))
    private val b = FeedEntry(room, RoomPost("two", "Android", "Release", "2026-12-01"))
    private val all = listOf(a, b, b)
    @Test fun feedSortAndSearch() {
        assertEquals(listOf(b, a), readerEntries(all, "Latest", "", emptySet(), emptySet(), true))
        assertEquals(listOf(a), readerEntries(all, "Latest", "DETails", emptySet(), emptySet(), false))
        assertEquals(listOf(a,b), readerEntries(all, "Latest", "updates", emptySet(), emptySet(), false))
    }
    @Test fun savedAndHiddenAreSeparate() {
        assertEquals(listOf(a), readerEntries(all, "Saved posts", "", setOf(a.key), emptySet(), true))
        assertEquals(listOf(b), readerEntries(all, "Hidden", "", emptySet(), setOf(b.key), true))
        assertEquals(listOf(a), readerEntries(all, "Latest", "", emptySet(), setOf(b.key), true))
        assertTrue(readerEntries(all, "Saved posts", "", setOf(a.key), setOf(a.key), true).isEmpty())
    }
    @Test fun largeInventoryHasNoTenItemLimit() {
        val apps = (1..435).map { InstalledApp("app.$it", "App $it", "1", 1L, it > 50, false) }
        assertEquals(435, AppCoverage.plan(apps, false) { "/apk/developer/$it/" }.size)
        assertEquals(4, AppCoverage.plan(apps.take(43), false) {
            if (it.substringAfter('.').toInt() <= 4) "/apk/developer/app/" else null
        }.size)
        assertTrue(AppCoverage.plan(apps, false) { null }.isEmpty())
    }
    @Test fun rolloutRequiresExplicitDeviceEvidence() {
        val data = """[{"base_codename":"moon","is_eligible":true},{"base_codename":"sapphire","is_eligible":false}]"""
        assertEquals(true, FirmwareRules.rolloutListing(data, "moon"))
        assertEquals(false, FirmwareRules.rolloutListing(data, "sapphire"))
        assertNull(FirmwareRules.rolloutListing(data, "sapphireN"))
        assertNull(FirmwareRules.rolloutListing("[]", "moon"))
        assertNull(FirmwareRules.rolloutListing("<html>moon</html>", "moon"))
    }
}

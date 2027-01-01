package com.aadil.novaupdater

import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.core.RomRow
import com.aadil.novaupdater.tools.RegionHistory
import com.aadil.novaupdater.tools.afterDelivery
import org.junit.Assert.*
import org.junit.Test

class RegionalWatchTest {
    private val phone = RomBuild("OS2.0.213.0.VNGMIXM")
    private val newer = "OS2.0.215.0.VNGMIXM"
    private val next = "OS2.0.216.0.VNGMIXM"
    private val eea = "OS2.0.19.0.VNGEUXM"
    private fun row(build: String, beta: Boolean = false, date: String? = null) =
        RomRow(build, null, date, beta, "https://example.invalid")

    @Test fun allTenRegionsAreCountedOnce() {
        val codes = listOf("MI", "EU", "IN", "CN", "RU", "ID", "TR", "TW", "JP", "KR")
        val rows = codes.map { row("OS2.0.215.0.VNG${it}XM") }
        val latest = RegionHistory.stableByRegion(rows + rows.reversed(), phone)
        assertEquals(10, latest.size)
        val all = RegionHistory.snapshot(latest, latest.keys)
        assertEquals(10, all.size)
        assertTrue(RegionHistory.advances(emptySet(), all).isEmpty())
        assertEquals(setOf("Global|$newer"), RegionHistory.snapshot(latest, setOf("Global")))
    }

    @Test fun newestStableUsesVersionRatherThanDate() {
        val rows = listOf(row(newer, date = "2027-01-01"), row(next), row(phone.raw, date = "2027-01-02"))
        for (order in listOf(rows, rows.reversed())) {
            assertEquals(mapOf("Global" to next), RegionHistory.stableByRegion(order, phone))
        }
    }

    @Test fun betaForeignInvalidAndMiuiRowsCannotTriggerHyperOsAlerts() {
        val excluded = listOf(row(next, beta = true), row("OS4.0.1.0.XNTMIXM"), row("bad"),
            row("OS3.0.1.0.WNGMIDC"), row("V14.0.10.0.TNGMIXM"), row("$next.PRE", beta = true))
        assertTrue(RegionHistory.stableByRegion(excluded, phone).isEmpty())
        assertEquals(mapOf("Global" to newer), RegionHistory.stableByRegion(excluded + row(newer), phone))
    }

    @Test fun partialSourceAndRestorationCannotReplayAnAlert() {
        val before = setOf("Global|$next", "EEA|$eea")
        assertTrue(RegionHistory.advances(before, emptySet()).isEmpty())
        assertTrue(RegionHistory.advances(before, setOf("Global|$newer")).isEmpty())
        assertTrue(RegionHistory.advances(before, before).isEmpty())
    }

    @Test fun addedRegionSeedsWhileExistingRegionCanAlert() {
        val seen = setOf("Global|$newer")
        val now = setOf("Global|$next", "EEA|$eea")
        assertEquals(listOf("Global|$next"), RegionHistory.advances(seen, now))
        assertTrue(RegionHistory.advances(seen + now, now).isEmpty())
    }

    @Test fun blockedDeliveryKeepsAlertPending() {
        val seen = setOf(phone.raw)
        val step = FirmwareRules.watchStep(seen, seen + newer, newer, true, true)
        assertEquals(newer, step.alertBuild)
        assertNull(step.afterDelivery(false))
        assertNull(step.afterDelivery(null))
        assertEquals(seen + newer, step.afterDelivery(true))
    }

    @Test fun baselineDoesNotRequireNotificationPermission() {
        val first = FirmwareRules.watchStep(null, setOf(newer), newer, true, true)
        assertNull(first.alertBuild)
        assertEquals(setOf(newer), first.afterDelivery(null))
    }
}

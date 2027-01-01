package com.aadil.novaupdater

import com.aadil.novaupdater.core.*
import com.aadil.novaupdater.tools.DeviceCheck
import org.junit.Assert.*
import org.junit.Test

class FirmwareRegressionTest {
    private val sapphire = RomBuild("OS2.0.213.0.VNGMIXM")
    private val moon = RomBuild("OS3.0.304.0.WNTMIXM")
    private val old = RomBuild("V14.0.10.0.TNGMIXM")
    @Test fun firmwareEraBeforeDigits() {
        assertFalse(old.isNewerThan(sapphire))
        assertTrue(sapphire.isNewerThan(old))
        assertEquals(sapphire, listOf(old, sapphire, RomBuild("OS1.0.19.0.UNGMIXM")).maxWith(FirmwareRules.order))
        assertNull(FirmwareRules.latest(listOf(old), sapphire, true))
        assertTrue(compareNumbers(listOf(14), listOf(2)) > 0)
    }
    @Test fun twoDigitPatchesAndAndroidUpgrades() {
        assertTrue(RomBuild("OS2.0.213.0.VNGMIXM").isNewerThan(RomBuild("OS2.0.21.0.VNGMIXM")))
        assertFalse(sapphire.isNewerThan(sapphire))
        assertFalse(RomBuild("OS2.0.230.0.UNGMIXM").isNewerThan(sapphire))
        assertTrue(RomBuild("OS3.0.1.0.WNGMIXM").isNewerThan(sapphire))
    }
    @Test fun neverOfferOtherDeviceRegionBetaOrUnknown() {
        val other = listOf("OS4.0.1.0.XNGEUXM", "OS4.0.1.0.XNTMIXM", "OS3.0.1.0.WNGMIDC", "bad").map(::RomBuild)
        assertNull(FirmwareRules.latest(other, sapphire, true))
        assertTrue(other.none { it.isNewerThan(sapphire) })
        assertEquals(other.first(), FirmwareRules.latest(other, sapphire, false))
        assertNull(FirmwareRules.latest(other, RomBuild("unknown"), true))
    }
    @Test fun tidesIsAnAliasOnlyForKnownNtFamily() {
        assertEquals("moon", FirmwareRules.lookupCode("tides", "2404ARN45A", moon))
        assertEquals("tides", FirmwareRules.lookupCode("tides", "2404ARN45A", sapphire))
        assertEquals("tides", FirmwareRules.lookupCode("tides", "unrelated", moon))
        assertEquals("sapphire", FirmwareRules.lookupCode("sapphire", "23129RAA4G", sapphire))
        assertNull(FirmwareRules.usableName(" N/A "))
    }
    @Test fun globalMoonUsesOnlyItsOwnStableRows() {
        val html = """
        <a href="/hyperos/moon/version/OS3.0.306.0.WNTMIXM">Global 2026-11-01</a>
        <a href="/hyperos/moon/version/OS3.0.308.0.WNTMIXM">Global Beta</a>
        <a href="/hyperos/moon/version/OS3.0.309.0.WNTMIXM.PRE">Global</a>
        <a href="/hyperos/other/version/OS3.0.399.0.WNTMIXM">Global</a>
        """
        val newest = FirmwareRules.latest(FirmwareRules.firmware(html, "moon"), moon, true)
        assertEquals("OS3.0.306.0.WNTMIXM", newest?.raw)
        assertTrue(newest!!.isNewerThan(moon))
    }
    @Test fun trackerRequiresRealEntries() {
        assertNull(FirmwareRules.listed("<div>moon</div> no data", "moon"))
        val page = (1..12).joinToString { "<a href=\"/hyperos/model$it\">Redmi 13 5G</a>" }
        assertEquals(false, FirmwareRules.listed(page, "moon"))
        assertEquals(true, FirmwareRules.listed(page + "<a href='/hyperos/moon/'>Device</a>", "moon"))
    }
    @Test fun biometricEnrollmentUsesUnambiguousStatus() {
        assertEquals("Enrolled", DeviceCheck.biometricStatus(0))
        assertEquals("None enrolled", DeviceCheck.biometricStatus(11))
        assertEquals("Temporarily unavailable", DeviceCheck.biometricStatus(1))
        assertEquals("Couldn’t verify", DeviceCheck.biometricStatus(null))
    }

    @Test fun wrongDeviceReplayIsEmpty() {
        val trap = "e.g. OS3.0.1.0.WOCCNXM, V14.0.1.0.TLFMIXM"
        val moonPage = trap + "<a href=\"/hyperos/moon/version/OS3.0.306.0.WNTMIXM\">Global</a>"
        assertTrue(FirmwareRules.firmware(moonPage, "sapphire").isEmpty())
        assertFalse(FirmwareRules.listing(moonPage, "sapphire").deviceScoped)
        val mine = FirmwareRules.firmware(moonPage, "moon").map { it.raw }
        assertEquals(listOf("OS3.0.306.0.WNTMIXM"), mine)
        val foreign = (1..12).joinToString("") { "<a href=\"/hyperos/sapphire/version/OS2.0.$it.0.VNGMIXM\">Global</a>" }
        assertTrue(FirmwareRules.firmware(foreign, "moon").isEmpty())
    }
    @Test fun scriptExamplesAreNotPlainBuilds() {
        val html = "<script>e.g. OS3.0.1.0.WOCCNXM, V14.0.1.0.TLFMIXM</script> OS2.0.213.0.VNGMIXM"
        assertEquals(listOf("OS2.0.213.0.VNGMIXM"), FirmwareRules.firmware(html, "sapphire").map { it.raw })
    }
    @Test fun betaRowIsNotTheRollout() {
        val rows = listOf(
            RomRow("OS3.0.308.0.WNTMIXM", "Global", null, true, "https://example.invalid/beta"),
            RomRow("OS3.0.306.0.WNTMIXM", "Global", null, false, "https://example.invalid/stable"),
        )
        assertEquals("OS3.0.306.0.WNTMIXM", FirmwareRules.rolloutPick(rows, true)?.build)
        assertNull(FirmwareRules.rolloutPick(listOf(rows.first()), true))
    }
    @Test fun failedRefreshIsNotFresh() {
        val stale = FirmwareRules.confirmedRead(503, null, "cached-page", allowStale = true)
        assertEquals("cached-page", stale.body)
        assertFalse(stale.fresh)
        val forced = FirmwareRules.confirmedRead(503, null, "cached-page", allowStale = false)
        assertNull(forced.body)
        assertFalse(forced.fresh)
        val ok = FirmwareRules.confirmedRead(200, "new-page", "cached-page", allowStale = false)
        assertTrue(ok.fresh)
        assertEquals("new-page", ok.body)
    }
    @Test fun incompleteListingDoesNotReplayTheAlert() {
        val seen = setOf("OS2.0.213.0.VNGMIXM", "OS2.0.200.0.VNGMIXM")
        val short = FirmwareRules.watchStep(seen, setOf("OS2.0.213.0.VNGMIXM"), "OS2.0.213.0.VNGMIXM", true, fresh = true)
        assertNull(short.alertBuild)
        assertEquals(seen + setOf("OS2.0.213.0.VNGMIXM"), short.remember)
        val again = FirmwareRules.watchStep(short.remember, seen, "OS2.0.213.0.VNGMIXM", true, fresh = true)
        assertNull(again.alertBuild)
        val empty = FirmwareRules.watchStep(seen, emptySet(), "OS2.0.220.0.VNGMIXM", true, fresh = true)
        assertEquals(seen, empty.remember)
        assertNull(empty.alertBuild)
        val offline = FirmwareRules.watchStep(seen, seen + setOf("OS2.0.220.0.VNGMIXM"), "OS2.0.220.0.VNGMIXM", true, fresh = false)
        assertNull(offline.alertBuild)
        assertEquals(seen, offline.remember)
        val newer = FirmwareRules.watchStep(seen, seen + setOf("OS2.0.220.0.VNGMIXM"), "OS2.0.220.0.VNGMIXM", true, fresh = true)
        assertEquals("OS2.0.220.0.VNGMIXM", newer.alertBuild)
        assertTrue(newer.remember!!.containsAll(seen + setOf("OS2.0.220.0.VNGMIXM")))
    }

}

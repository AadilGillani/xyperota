package com.aadil.novaupdater

import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.Parsers
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.data.FirmwareStatus
import org.junit.Assert.*
import org.junit.Test

/** Synthetic device rows only. No remote lookup, phone, or firmware file. */
class FirmwareBoundaryTest {
    private val stable = "OS3.0.306.0.WNTMIXM"
    private val newer = "OS3.0.308.0.WNTMIXM"
    private val foreign = "OS2.0.213.0.VNGMIXM"
    private fun link(build: String, device: String = "moon", label: String = "Global") =
        """<a href="/hyperos/$device/version/$build">$label</a>"""
    private fun confirmed(html: String, device: String = "moon") =
        FirmwareRules.listing(html, device).builds.map { it.raw }

    @Test fun scriptCannotSupplyAPhoneLink() {
        val html = "<script>const sample = '${link(newer)}'</script>" + link(stable)
        assertEquals(listOf(stable), confirmed(html))
        assertEquals(listOf(stable), Parsers.parseRomRows(html, "moon").map { it.build })
    }

    @Test fun commentAndTemplateAreInert() {
        val html = "<!-- ${link(stable)} --><template>${link(newer)}</template>"
        assertTrue(confirmed(html).isEmpty())
        assertFalse(FirmwareRules.listing(html, "moon").deviceScoped)
    }

    @Test fun foreignHostAndQueryTextAreNotBuildLinks() {
        for (prefix in listOf("https://example.invalid", "/lookup?next=", "//example.invalid")) {
            val html = """<a href="$prefix/hyperos/moon/version/$stable">Global</a>"""
            assertTrue(confirmed(html).isEmpty())
            assertTrue(Parsers.parseRomRows(html, "moon").isEmpty())
        }
    }

    @Test fun attributesAndPlainPathsCannotImpersonateDeviceRows() {
        val path = "/hyperos/moon/version/$stable"
        for (html in listOf(path, """<a data-href="$path">Global</a>""",
            """<a title="href='$path'" href="/help">Global</a>""", """<div data-url="$path">Global</div>""")) {
            assertFalse(FirmwareRules.listing(html, "moon").deviceScoped)
            assertTrue(confirmed(html).isEmpty())
        }
    }

    @Test fun blankOrMalformedRowsCannotConfirmThePhone() {
        for (html in listOf("", " ", "<html>try later</html>", link("not-a-version"))) {
            assertFalse(FirmwareRules.listing(html, "moon").deviceScoped)
            assertTrue(confirmed(html).isEmpty())
        }
    }

    @Test fun plainTextRemainsDiagnosticOnly() {
        val html = "<script>example: $foreign</script> $stable"
        assertEquals(listOf(stable), FirmwareRules.firmware(html, "moon").map { it.raw })
        assertFalse(FirmwareRules.listing(html, "moon").deviceScoped)
        assertTrue(confirmed(html).isEmpty())
        assertTrue(FirmwareRules.firmware(html, "  ").isEmpty())
    }

    @Test fun anotherDevicesBetaCannotHideStable() {
        val html = link(stable, label = "Global 2026-12-01") + link(foreign, "sapphire", "India Beta 2026-12-02")
        assertEquals(listOf(stable), confirmed(html))
        assertEquals("2026-12-01", Parsers.parseRomRows(html, "moon").single().date)
        assertTrue(confirmed(html, "sapphire").isEmpty())
    }

    @Test fun conflictingChannelsCannotPromoteBetaInEitherOrder() {
        val first = link(newer)
        val second = link(newer, label = "Global Beta")
        for (html in listOf(first + second, second + first)) {
            assertTrue(confirmed(html).isEmpty())
            assertTrue(Parsers.parseRomRows(html, "moon").single().beta)
        }
    }

    @Test fun footerCannotChangeTheLastTableRow() {
        val html = "<tr><td>${link(stable)}</td><td>Global</td></tr><footer>Beta FAQ</footer>"
        assertEquals(listOf(stable), confirmed(html))
    }

    @Test fun emptyFirstReadDoesNotSeedAReplay() {
        val empty = FirmwareRules.watchStep(null, emptySet(), null, false, true)
        assertNull(empty.remember)
        val first = FirmwareRules.watchStep(empty.remember, setOf(stable), stable, true, true)
        assertNull(first.alertBuild)
        assertEquals(setOf(stable), first.remember)
    }

    @Test fun previouslySavedEmptySetNeedsAnInitialSnapshot() {
        val first = FirmwareRules.watchStep(emptySet(), setOf(stable), stable, true, true)
        assertNull(first.alertBuild)
        val next = FirmwareRules.watchStep(first.remember, setOf(stable, newer), newer, true, true)
        assertEquals(newer, next.alertBuild)
        assertNull(FirmwareRules.watchStep(next.remember, setOf(newer), newer, true, true).alertBuild)
    }

    @Test fun incompleteCardNeverAnnouncesAnUpdate() {
        val candidate = RomBuild(newer)
        val status = FirmwareStatus(RomBuild(stable), candidate, candidate, listOf(candidate),
            "https://example.invalid", evidenceComplete = false)
        assertFalse(status.updateAvailable)
        assertTrue(status.copy(evidenceComplete = true).updateAvailable)
    }

    @Test fun stableDeviceRowsRemainActionable() {
        val html = """<A class='release' HREF = 'https://mobileosupdates.com/hyperos/moon/version/$stable/?a=1'>Global</A>"""
        assertEquals(listOf(stable), confirmed(html, " MOON "))
        assertTrue(confirmed(html, "moonx").isEmpty())
        assertEquals(listOf(stable), confirmed(link(stable) + link(stable)))
    }

    @Test fun previewAndBetaAreVisibleButIneligible() {
        val html = link("$stable.PRE") + link(newer, label = "Beta")
        val rows = Parsers.parseRomRows(html, "moon")
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.beta })
        assertNull(FirmwareRules.rolloutPick(rows, true))
        assertTrue(confirmed(html).isEmpty())
    }

    @Test fun missingThenRestoredListingDoesNotNotifyTwice() {
        val seen = setOf(stable, newer)
        val short = FirmwareRules.watchStep(seen, setOf(stable), stable, true, true)
        assertNull(short.alertBuild)
        val restored = FirmwareRules.watchStep(short.remember, seen, newer, true, true)
        assertNull(restored.alertBuild)
        assertEquals(seen, restored.remember)
    }

    @Test fun staleReadDoesNotConsumeANewAlert() {
        val previous = setOf(stable)
        val current = previous + newer
        val stale = FirmwareRules.watchStep(previous, current, newer, true, false)
        assertNull(stale.alertBuild)
        assertEquals(previous, stale.remember)
        assertEquals(newer, FirmwareRules.watchStep(stale.remember, current, newer, true, true).alertBuild)
    }
}

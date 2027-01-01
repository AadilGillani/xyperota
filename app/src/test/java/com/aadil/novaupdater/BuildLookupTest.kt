package com.aadil.novaupdater

import com.aadil.novaupdater.data.BuildLookup
import org.junit.Assert.*
import org.junit.Test

class BuildLookupTest {
    private val miui = "V14.0.10.0.TNGMIXM"
    private val hyper = "OS2.0.213.0.VNGMIXM"
    private val europe = "OS2.0.213.0.VNGEUXM"
    private val rows = listOf(miui, hyper, europe).joinToString("") {
        """<a href="/hyperos/sapphire/version/$it">Stable</a>"""
    }
    private fun lookup(name: String, android: String = "", region: String = "MI") =
        BuildLookup.create(" Sapphire ", name, android, region)!!.read(rows)

    @Test fun defaultSearchIncludesAndroidUpgradesForThisRegion() {
        val result = lookup("14.0.10.0")
        assertEquals(miui, result.matches.single().raw)
        assertEquals(hyper, result.newestInBranch?.raw)
        assertEquals(2, result.branchCount)
    }

    @Test fun explicitAndroidVersionIsRespected() {
        assertEquals(miui, lookup("14.0.10.0", "13").newestInBranch?.raw)
        assertTrue(lookup("2.0.213.0", "13").matches.isEmpty())
        assertNull(BuildLookup.create("sapphire", "2.0.213.0", "100", "MI"))
        assertNull(BuildLookup.create("sapphire", "2.0.213.0", "bad", "MI"))
    }

    @Test fun prefixCannotCrossFirmwareFamilies() {
        assertTrue(lookup("OS14.0.10.0").matches.isEmpty())
        assertTrue(lookup("V2.0.213.0").matches.isEmpty())
        assertEquals(hyper, lookup("os2.0.213.0").matches.single().raw)
    }

    @Test fun fullIdRequiresTheCorrectDeviceAndRegion() {
        assertEquals(europe, lookup(europe.lowercase(), region = "").matches.single().raw)
        assertNull(BuildLookup.create("sapphire", europe, "", "MI"))
        assertNull(BuildLookup.create("sapphire", hyper, "13", "MI"))
        assertTrue(lookup("OS2.0.213.0.VNTMIXM").matches.isEmpty())
        assertEquals(2, lookup("2.0.213.0", region = "").matches.size)
    }

    @Test fun unrelatedPageIsNotNegativeEvidence() {
        val result = BuildLookup.create("moon", "2.0.213.0", "", "")!!.read(rows)
        assertFalse(result.deviceScoped)
        assertNull(result.newestInBranch)
    }

    @Test fun incompleteValuesAreNotSilentlyChangedIntoValidSearches() {
        for (bad in listOf("", "OS", "2.0", "2.0.213.0 Beta", "$hyper.PRE", "OS2.0.213.0.VNGMIDC")) {
            assertNull(BuildLookup.create("sapphire", bad, "", "MI"))
        }
        assertNull(BuildLookup.create("sapphire/other", hyper, "", ""))
        assertNull(BuildLookup.create("sapphire", hyper, "", "MIXM"))
    }
}

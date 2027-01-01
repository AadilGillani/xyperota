package com.aadil.novaupdater

import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.data.*
import org.junit.Assert.*
import org.junit.Test

class FirmwareVerdictTest {
    private val installed = RomBuild("OS2.0.213.0.VNGMIXM")
    private val next = RomBuild("OS2.0.215.0.VNGMIXM")
    private val old = RomBuild("OS2.0.211.0.VNGMIXM")
    private val miui = RomBuild("V14.0.10.0.TNGMIXM")
    private val otherRegion = RomBuild("OS3.0.1.0.WNGEUXM")
    private val otherDevice = RomBuild("OS3.0.1.0.WNTMIXM")
    private val beta = RomBuild("OS3.0.1.0.WNGMIDC")

    private fun state(vararg builds: RomBuild, current: RomBuild = installed): SystemUiState {
        val list = builds.toList()
        return SystemUiState(firmware = FirmwareStatus(
            current, FirmwareRules.latest(list, current, true), FirmwareRules.latest(list, current, false),
            list, "https://example.invalid"
        ))
    }

    @Test fun idleHasNoAction() {
        assertEquals(FirmwareVerdict.IDLE, SystemUiState().verdict)
        assertNull(SystemUiState().confirmedFirmware)
    }

    @Test fun previousUpdateIsHiddenDuringRefresh() {
        val busy = state(next).copy(loading = true)
        assertEquals(FirmwareVerdict.CHECKING, busy.verdict)
        assertNull(busy.confirmedFirmware)
    }

    @Test fun failedRefreshHidesPreviousUpdate() {
        val failure = state(next).copy(error = "offline")
        assertNull(failure.confirmedFirmware)
        assertEquals(FirmwareVerdict.FAILED, failure.verdict)
    }

    @Test fun missingEvidenceCannotConfirmAnUpdateOrAnExactMatch() {
        for (row in listOf(installed, next)) {
            val status = state(row).firmware!!.copy(evidenceComplete = false)
            val result = SystemUiState(firmware = status)
            assertEquals(FirmwareVerdict.UNVERIFIED, result.verdict)
            assertFalse(status.updateAvailable)
            assertNull(result.confirmedFirmware)
        }
    }

    @Test fun anOlderListingIsNotProofOfBeingCurrent() {
        assertEquals(FirmwareVerdict.BEHIND_PHONE, state(old).verdict)
        assertEquals(FirmwareVerdict.NO_MATCH, state(miui).verdict)
    }

    @Test fun exactMatchIsRegional() {
        assertEquals(FirmwareVerdict.CURRENT, state(installed, otherRegion).verdict)
        assertEquals(FirmwareVerdict.NO_MATCH, state(otherRegion, otherDevice, beta).verdict)
    }

    @Test fun miuiMovesToHyperOsWithoutTreatingFourteenAsNewer() {
        val reading = state(miui, installed, current = miui)
        assertEquals(FirmwareVerdict.UPDATE, reading.verdict)
        assertEquals("HyperOS 2.0", reading.confirmedFirmware?.latestForMyBranch?.osLabel)
        assertEquals("MIUI 14", state(miui, current = miui).confirmedFirmware?.latestForMyBranch?.osLabel)
    }

    @Test fun betaOrUnrecognisedPhoneNeverShowsCurrent() {
        for (build in listOf(beta, RomBuild("unknown"))) {
            assertEquals(FirmwareVerdict.UNKNOWN_BRANCH, state(next, current = build).verdict)
        }
    }

    @Test fun missingCandidateCannotTriggerAnAlert() {
        val status = state(next).firmware!!.copy(builds = listOf(old))
        assertFalse(status.updateAvailable)
        assertEquals(FirmwareVerdict.UNVERIFIED, SystemUiState(firmware = status).verdict)
    }

    @Test fun equalNumbersWithDifferentAndroidSuffixAreNotAnExactMatch() {
        val another = RomBuild("OS2.0.213.0.WNGMIXM")
        assertEquals(FirmwareVerdict.UNVERIFIED, state(another).verdict)
    }

    @Test fun newerStableRegionalBuildHasAnAction() {
        assertEquals(FirmwareVerdict.UPDATE, state(next, old, otherRegion).verdict)
    }
}

package com.aadil.novaupdater.data

import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.FirmwareRules

/** Only a successful comparison with the installed regional build may show a check mark. */
internal enum class FirmwareVerdict(val titleRes: Int) {
    IDLE(R.string.unchecked),
    CHECKING(R.string.checking_updates),
    FAILED(R.string.fw_check_failed),
    UNVERIFIED(R.string.fw_unverified),
    UNKNOWN_BRANCH(R.string.fw_unknown_branch),
    NO_MATCH(R.string.fw_no_match),
    BEHIND_PHONE(R.string.fw_behind),
    CURRENT(R.string.up_to_date),
    UPDATE(R.string.new_version),
}

internal val SystemUiState.confirmedFirmware: FirmwareStatus?
    get() = firmware?.takeIf { !loading && error == null && it.evidenceComplete }

internal val SystemUiState.verdict: FirmwareVerdict
    get() {
        if (loading) return FirmwareVerdict.CHECKING
        if (error != null) return FirmwareVerdict.FAILED
        if (firmware == null) return FirmwareVerdict.IDLE
        val checked = confirmedFirmware ?: return FirmwareVerdict.UNVERIFIED
        val installed = checked.current
        if (!installed.isValid || !installed.isStable) return FirmwareVerdict.UNKNOWN_BRANCH
        val candidate = checked.latestForMyBranch ?: return FirmwareVerdict.NO_MATCH
        if (candidate !in checked.builds || candidate.deviceCode != installed.deviceCode ||
            candidate.regionCode != installed.regionCode || !candidate.isStable || !candidate.isValid) {
            return FirmwareVerdict.UNVERIFIED
        }
        return when {
            checked.updateAvailable -> FirmwareVerdict.UPDATE
            candidate.raw.trim() == installed.raw.trim() -> FirmwareVerdict.CURRENT
            FirmwareRules.order.compare(candidate, installed) < 0 -> FirmwareVerdict.BEHIND_PHONE
            else -> FirmwareVerdict.UNVERIFIED
        }
    }

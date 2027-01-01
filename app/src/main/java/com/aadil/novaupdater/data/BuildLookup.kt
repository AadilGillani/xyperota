package com.aadil.novaupdater.data

import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.Parsers
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.core.compareNumbers

/** Preserve an explicit OS family and device suffix instead of comparing bare digits. */
internal class BuildLookup private constructor(
    private val code: String,
    private val version: String,
    private val android: Int?,
    private val region: String,
) {
    val page = "${Parsers.MOBILEOS_BASE}/hyperos/$code"

    fun read(html: String): BuildCheckResult {
        val listing = FirmwareRules.listing(html, code)
        val full = RomBuild(version).takeIf { it.isValid }
        val wanted = version.removePrefix("OS").removePrefix("V").split('.').mapNotNull { it.toIntOrNull() }
        val branch = listing.builds.filter { row ->
            (region.isEmpty() || row.regionCode == region) &&
                (android == null || row.androidVersion == android) &&
                (full == null || (full.deviceCode == row.deviceCode && full.regionCode == row.regionCode))
        }
        val exact = branch.filter { row ->
            when {
                full != null -> row.raw == full.raw
                version.startsWith("OS") && !row.isHyperOs -> false
                version.startsWith("V") && row.isHyperOs -> false
                else -> compareNumbers(row.numbers, wanted) == 0
            }
        }
        return BuildCheckResult(page, listing.builds.size, exact, branch.maxWithOrNull(FirmwareRules.order),
            branch.size, listing.deviceScoped)
    }

    companion object {
        private val device = Regex("[a-z0-9_-]{1,64}")
        private val numeric = Regex("""(?:OS|V)?[0-9]{1,9}(?:\.[0-9]{1,9}){2,3}""")
        private val branch = Regex("[A-Z]{2}")

        fun create(codename: String, version: String, android: String, region: String): BuildLookup? {
            val code = codename.trim().lowercase()
            val name = version.trim().uppercase()
            val reg = region.trim().uppercase()
            if (!device.matches(code) || (reg.isNotEmpty() && !branch.matches(reg))) return null
            val api = android.trim().toIntOrNull()
            if (android.isNotBlank() && (api == null || api !in RomBuild.ANDROID_LETTERS.values)) return null
            val full = RomBuild(name)
            if (full.isValid) {
                if (!full.isStable || (reg.isNotEmpty() && full.regionCode != reg) ||
                    (api != null && full.androidVersion != api)) return null
            } else if (!numeric.matches(name)) return null
            return BuildLookup(code, name, api, reg)
        }
    }
}

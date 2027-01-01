package com.aadil.novaupdater.tools

import com.aadil.novaupdater.core.FirmwareRules
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.core.RomRow

/** Keep a separate baseline for each region. Missing rows never clear earlier sightings. */
internal object RegionHistory {
    fun keep(seen: Set<String>, chosen: Set<String>) =
        seen.filterTo(mutableSetOf()) { it.substringBefore('|') in chosen }

    fun additions(seen: Set<String>, now: Set<String>): List<String> {
        val known = seen.mapTo(hashSetOf()) { it.substringBefore('|') }
        return now.filter { it !in seen && it.substringBefore('|') in known }.sorted()
    }

    /** The picker and the worker must agree, even when tracker dates are missing or out of order. */
    fun stableByRegion(rows: List<RomRow>, installed: RomBuild): Map<String, String> =
        rows.asSequence()
            .filter { !installed.isValid || it.rom.deviceCode == installed.deviceCode }
            .filter { it.region.isNotBlank() && it.region != "Unknown" }
            .groupBy { it.region }
            .mapNotNull { (region, group) ->
                FirmwareRules.rolloutPick(group, installed.isHyperOs)?.let { region to it.build }
            }.toMap()

    fun snapshot(latest: Map<String, String>, selected: Set<String>): Set<String> =
        latest.filterKeys { it in selected }.mapTo(mutableSetOf()) { (region, build) -> "$region|$build" }

    /** Restoring an older row or dropping the newest row is not a new rollout. */
    fun advances(seen: Set<String>, now: Set<String>): List<String> {
        val previous = seen.groupBy { it.substringBefore('|') }
        return additions(seen, now).filter { key ->
            val next = RomBuild(key.substringAfter('|'))
            val old = previous[key.substringBefore('|')].orEmpty().map { RomBuild(it.substringAfter('|')) }
                .filter { it.isValid && it.isStable && it.deviceCode == next.deviceCode && it.regionCode == next.regionCode }
                .maxWithOrNull(FirmwareRules.order)
            old != null && next.isNewerThan(old)
        }
    }

    fun mayPost(permission: Boolean, enabled: Boolean, channelEnabled: Boolean) =
        permission && enabled && channelEnabled
}

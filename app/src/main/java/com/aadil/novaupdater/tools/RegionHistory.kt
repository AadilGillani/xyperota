package com.aadil.novaupdater.tools

/** Keep a separate baseline for each region. Missing rows never clear earlier sightings. */
internal object RegionHistory {
    fun keep(seen: Set<String>, chosen: Set<String>) =
        seen.filterTo(mutableSetOf()) { it.substringBefore('|') in chosen }

    fun additions(seen: Set<String>, now: Set<String>): List<String> {
        val known = seen.mapTo(hashSetOf()) { it.substringBefore('|') }
        return now.filter { it !in seen && it.substringBefore('|') in known }.sorted()
    }

    fun mayPost(permission: Boolean, enabled: Boolean, channelEnabled: Boolean) =
        permission && enabled && channelEnabled
}

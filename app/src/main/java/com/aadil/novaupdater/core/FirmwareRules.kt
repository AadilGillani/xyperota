package com.aadil.novaupdater.core

/** Keep the hardware identifier for diagnostics. Map only verified firmware families for lookups. */
internal data class FirmwareListing(val builds: List<RomBuild>, val deviceScoped: Boolean)
internal data class ConfirmedRead(val body: String?, val fresh: Boolean)
internal data class WatchStep(val remember: Set<String>?, val alertBuild: String?)

internal object FirmwareRules {
    fun lookupCode(raw: String, model: String, installed: RomBuild): String {
        val code = raw.trim().lowercase()
        return if (code == "tides" && installed.deviceCode == "NT" &&
            (model.isBlank() || model.equals("2404ARN45A", true) || model.equals("Redmi 13", true))) "moon"
        else code
    }

    fun usableName(value: String?): String? = value?.trim()?.takeUnless {
        it.isBlank() || it.lowercase() in setOf("n/a", "na", "unknown", "null", "none", "-", "?")
    }

    // Xiaomi restarted its numbering at OS1 after V14. Never apply this comparator to app versions.
    val order = Comparator<RomBuild> { a, b ->
        when {
            a.isValid != b.isValid -> a.isValid.compareTo(b.isValid)
            a.isHyperOs != b.isHyperOs -> a.isHyperOs.compareTo(b.isHyperOs)
            else -> compareNumbers(a.numbers, b.numbers)
        }
    }

    fun latest(builds: List<RomBuild>, installed: RomBuild, regional: Boolean): RomBuild? {
        if (regional && (!installed.isValid || !installed.isStable)) return null
        return builds.asSequence().filter { b ->
            b.isValid && b.isStable &&
                (!installed.isValid || b.deviceCode == installed.deviceCode) &&
                (!regional || b.regionCode == installed.regionCode) &&
                (!installed.isHyperOs || b.isHyperOs) &&
                (b.androidVersion ?: Int.MAX_VALUE) >= (installed.androidVersion ?: 0)
        }.maxWithOrNull(order)
    }

    fun firmware(html: String, code: String): List<RomBuild> = listing(html, code).builds

    /**
     * Device pages link each build at /hyperos/{codename}/version/{build}.
     * A replay of another phone's page, or the site's script examples, is not evidence.
     * Unscoped text is used only when the document has no device links at all.
     */
    fun listing(html: String, code: String): FirmwareListing {
        val wanted = code.trim().lowercase()
        val linked = DEVICE_LINKS.findAll(html).map { it.groupValues[1].lowercase() }.toSet()
        val rows = if (wanted.isEmpty()) emptyList() else Parsers.parseRomRows(html, wanted)
        if (linked.isNotEmpty()) {
            val builds = rows.filter { !it.beta && it.rom.isValid }.map { it.rom }.distinctBy { it.raw }
            return FirmwareListing(builds, deviceScoped = wanted in linked)
        }
        val plain = html.replace(SCRIPT_BLOCK, " ")
        return FirmwareListing(Parsers.parseFirmware(plain), deviceScoped = true)
    }

    /** A non-2xx response is never a fresh read. Forced refresh must pass allowStale = false. */
    fun confirmedRead(status: Int, body: String?, cached: String?, allowStale: Boolean): ConfirmedRead {
        if (status in 200..299 && body != null) return ConfirmedRead(body, fresh = true)
        if (allowStale && !cached.isNullOrEmpty()) return ConfirmedRead(cached, fresh = false)
        return ConfirmedRead(null, fresh = false)
    }

    /**
     * An incomplete or unconfirmed listing must not erase builds already seen.
     * Otherwise the next full page looks new and the same build is alerted again.
     */
    fun watchStep(
        previous: Set<String>?,
        current: Set<String>,
        candidate: String?,
        updateAvailable: Boolean,
        fresh: Boolean,
    ): WatchStep {
        if (!fresh || (previous != null && current.isEmpty())) return WatchStep(previous, null)
        if (previous == null) return WatchStep(current, null)
        val alert = candidate?.takeIf { updateAvailable && it in (current - previous) }
        return WatchStep(previous + current, alert)
    }

    /** Newest stable, non-beta row. HyperOS phones are not offered an older MIUI build. */
    fun rolloutPick(rows: List<RomRow>, requireHyperOs: Boolean): RomRow? =
        rows.filter { !it.beta && it.rom.isValid && it.rom.isStable && (!requireHyperOs || it.rom.isHyperOs) }
        .maxWithOrNull { a, b -> order.compare(a.rom, b.rom) }

    private val DEVICE_LINKS = Regex("""(?i)/hyperos/([a-z0-9_]+)/version/""")
    private val SCRIPT_BLOCK = Regex("(?is)<script\\b[^>]*>.*?</script>")
    }

    /** A script-only template is not negative evidence. Match exact links, never partial model names. */
    fun rolloutListing(payload: String, code: String): Boolean? = runCatching {
        val rows = org.json.JSONArray(payload)
        require(rows.length() in 1..5000)
        val entries = (0 until rows.length()).map { i ->
            val item = rows.getJSONObject(i)
            val id = item.getString("base_codename").trim().lowercase()
            require(id.matches(Regex("[a-z0-9_-]{2,60}")))
            id to (item.opt("is_eligible") as? Boolean)
        }
        val matches = entries.filter { it.first == code.trim().lowercase() }.map { it.second }.distinct()
        when {
            matches.isNotEmpty() -> matches.singleOrNull()
            entries.size >= 10 && entries.any { it.second == true } -> false
            else -> null
        }
    }.getOrNull()

    fun listed(html: String, code: String): Boolean? {
        val codes = Regex("""(?i)href=["'][^"']*/hyperos/([a-z0-9_]+)/?["']""")
            .findAll(html).map { it.groupValues[1].lowercase() }.toSet()
        return when {
            code.lowercase() in codes -> true
            codes.size >= 10 -> false
            else -> null
        }
    }
}

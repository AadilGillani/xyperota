package com.aadil.novaupdater.core

/** Keep the hardware identifier for diagnostics. Map only verified firmware families for lookups. */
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

    fun firmware(html: String, code: String): List<RomBuild> {
        val rows = Parsers.parseRomRows(html, code)
        // Prefer device-scoped links. Raw HTML may contain related devices and prerelease strings.
        if (rows.isEmpty()) return Parsers.parseFirmware(html)
        return rows.filter { !it.beta && it.rom.isValid }.map { it.rom }.distinctBy { it.raw }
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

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

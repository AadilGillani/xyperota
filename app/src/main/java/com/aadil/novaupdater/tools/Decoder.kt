package com.aadil.novaupdater.tools

import com.aadil.novaupdater.core.RomBuild

/** Explains Xiaomi model numbers and build numbers in plain words. Works offline. */
object Decoder {

    private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August",
        "September", "October", "November", "December")

    private val MODEL_REGIONS = mapOf('C' to "China", 'G' to "Global", 'I' to "India", 'J' to "Japan")

    private val SERIES = mapOf(
        "PN" to "Xiaomi number series", "PY" to "Xiaomi Civi", "PX" to "Xiaomi MIX Fold", "PC" to "POCO",
        "RA" to "Redmi Note", "RK" to "Redmi K (and POCO F rebrands)", "RN" to "Redmi number and A series",
        "RP" to "Tablet (Xiaomi, Redmi or POCO Pad)", "RT" to "Redmi Turbo",
    )
    private val LAST = mapOf(
        'G' to "Global", 'C' to "China", 'I' to "India", 'L' to "Latin America", 'R' to "Japan",
        'Y' to "Global with NFC", 'O' to "Global with NFC", 'T' to "China Mobile (older) or Thailand", 'E' to "China or Europe (older models)",
        'A' to "China and Global combined (2018 models)",
    )

    /** Phone, codename and device code for a model number, from the bundled device code list. */
    var lookup: (String) -> Triple<String, String, String>? = { null }

    fun model(input: String): List<Pair<String, String>>? {
        val m = input.trim().uppercase().replace(" ", "")
        val found = lookup(m)?.let { (phone, codename, code) -> listOf(m to "$phone ($codename), device code $code") }.orEmpty()
        // Japan carrier models: SoftBank uses A + 3 digits + XM, au (KDDI) uses XIG + 2 digits.
        Regex("""^A(\d)(\d{2})XM$""").matchEntire(m)?.let { r ->
            return found + listOf(
                "A${r.groupValues[1]}${r.groupValues[2]}" to "SoftBank (Japan) carrier model number",
                "XM" to "Maker code for Xiaomi in SoftBank's naming",
                "Region" to "Japan, sold by SoftBank",
            )
        }
        Regex("""^XIG(\d{2})$""").matchEntire(m)?.let { r ->
            return found + listOf(
                "XIG" to "au (KDDI, Japan) carrier model for Xiaomi",
                r.groupValues[1] to "Number in au's Xiaomi series",
                "Region" to "Japan, sold by au",
            )
        }
        // New style with series letters: 2407FPN8EG = 24/07 + F + PN + 8E + G
        Regex("""^(\d{2})(\d{2})([0-9A-F])(PN|PY|PX|PC|RA|RK|RN|RP|RT)([0-9A-Z]{1,2})([A-Z])$""").matchEntire(m)?.let { r ->
            val (yy, mm, hex, series, tail, reg) = r.destructured
            if (mm.toInt() in 1..12) return found + listOf(
                "$yy$mm" to monthYear(yy, mm),
                hex to "Internal number",
                series to (SERIES[series] ?: "Series"),
                tail to "Internal model number",
                reg to (LAST[reg[0]] ?: "Region or carrier letter"),
            )
        }
        // Older style: M2012K11AG
        Regex("""^M(\d{2})(\d{2})([A-Z0-9]+?)([A-Z])$""").matchEntire(m)?.let { r ->
            val (yy, mm, code, reg) = r.destructured
            return found + listOfNotNull(
                "M" to "Mobile phone",
                "$yy$mm" to monthYear(yy, mm),
                code to "Xiaomi's internal model code",
                reg to (LAST[reg[0]] ?: "Region or carrier letter"),
            ).let { found + it }
        }
        // Newer style: 2407FPN8EG or 23078PND5G
        Regex("""^(\d{2})(\d{2})([A-Z0-9]{3,6}?)([A-Z])$""").matchEntire(m)?.let { r ->
            val (yy, mm, code, reg) = r.destructured
            if (mm.toInt() !in 1..12) return null
            return found + listOf(
                "$yy$mm" to monthYear(yy, mm),
                code to "Xiaomi's internal model code",
                reg to (LAST[reg[0]] ?: "Region or carrier letter"),
            )
        }
        return found.ifEmpty { null }
    }

    private fun monthYear(yy: String, mm: String): String {
        val month = mm.toIntOrNull()?.takeIf { it in 1..12 }?.let { MONTHS[it - 1] } ?: "month $mm"
        return "Certified around $month 20$yy"
    }

    fun build(input: String): List<Pair<String, String>>? {
        val b = RomBuild(input.trim().uppercase().substringBefore(".PRE"))
        if (!b.isValid) return null
        val s = b.suffix
        val nums = b.numbers.joinToString(".")
        return listOfNotNull(
            (if (b.isHyperOs) "OS" else "V") to (if (b.isHyperOs) "HyperOS" else "MIUI"),
            nums to "${b.osLabel}, build $nums",
            s.getOrNull(0)?.let { "$it" to (b.androidVersion?.let { a -> "Android $a" } ?: "Android version letter") },
            b.deviceCode.takeIf { it.isNotEmpty() }?.let { it to "Device code (the same for every build of one phone)" },
            b.regionCode.takeIf { it.isNotEmpty() }?.let { it to (RomBuild.REGION_NAMES[it] ?: "Region code") },
            s.drop(5).takeIf { it.isNotEmpty() }?.let {
                it to when (it) { "XM" -> "Stable build from Xiaomi"; "DC", "DX" -> "Beta or development build"; else -> "Special or carrier build" }
            },
        )
    }
}

package com.aadil.novaupdater.tools

import com.aadil.novaupdater.core.RomBuild

/** Explains Xiaomi model numbers and build numbers in plain words. Works offline. */
object Decoder {

    private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August",
        "September", "October", "November", "December")

    private val MODEL_REGIONS = mapOf('C' to "China", 'G' to "Global", 'I' to "India", 'J' to "Japan")

    fun model(input: String): List<Pair<String, String>>? {
        val m = input.trim().uppercase().replace(" ", "")
        // Older style: M2012K11AG
        Regex("""^M(\d{2})(\d{2})([A-Z0-9]+?)([A-Z])$""").matchEntire(m)?.let { r ->
            val (yy, mm, code, reg) = r.destructured
            return listOfNotNull(
                "M" to "Mobile phone",
                "$yy$mm" to monthYear(yy, mm),
                code to "Xiaomi's internal model code",
                reg to (MODEL_REGIONS[reg[0]]?.let { "$it version" } ?: "Region or carrier letter"),
            )
        }
        // Newer style: 2407FPN8EG or 23078PND5G
        Regex("""^(\d{2})(\d{2})([A-Z0-9]{3,6}?)([A-Z])$""").matchEntire(m)?.let { r ->
            val (yy, mm, code, reg) = r.destructured
            if (mm.toInt() !in 1..12) return null
            return listOf(
                "$yy$mm" to monthYear(yy, mm),
                code to "Xiaomi's internal model code",
                reg to (MODEL_REGIONS[reg[0]]?.let { "$it version" } ?: "Region or carrier letter"),
            )
        }
        return null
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

package com.aadil.novaupdater.tools

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Only explicitly allowlisted numeric battery fields are retained. The source report is never saved. */
data class BugreportBattery(
    val level: Int?,
    val temperatureC: Float?,
    val voltageMv: Int?,
    val condition: String?,
    val status: String?,
    val chargeCounterMicroAh: Long?,
    val cycles: Int?,
    val chargeFullMicroAh: Long?,
    val chargeDesignMicroAh: Long?,
    val wearHealth: Int?,
    val wearSource: String?,
    val source: String,
    val limited: Boolean,
) {
    val hasData: Boolean get() = listOf(level, temperatureC, voltageMv, condition, status, chargeCounterMicroAh,
        cycles, chargeFullMicroAh, chargeDesignMicroAh, wearHealth).any { it != null }
}

/**
 * Local, read-only Android/MIUI bugreport TXT or ZIP import. Never stores lines, paths, report names,
 * device IDs or other raw content. Only a recognized "Current Battery Service state" or battery
 * service header is accepted. Driver files require exact battery/bms paths and known units.
 * Unrecognized OEM fields (e.g. MIUI MB_/MF_ codes) are intentionally ignored.
 */
object BugreportBatteryParser {
    private const val MAX_BYTES = 32L * 1024 * 1024
    private const val MAX_ENTRIES = 64
    private const val MAX_LINE = 4096
    private val batteryHeader = Regex("(?i)^DUMP OF SERVICE battery:\\s*$")
    private val keys = setOf("level", "scale", "temperature", "voltage", "health", "status", "charge counter", "cycle count", "cycle_count")
    private val numeric = Regex("^([A-Za-z _]+):\\s*(-?\\d{1,12})\\s*$")
    private val driver = Regex("^(/sys/class/power_supply/(battery|bms)/(charge_full|charge_full_design|cycle_count|soh))\\s*[:=]\\s*(\\d{1,12})\\s*$")

    private class Fields {
        val values = mutableMapOf<String, Long>()
        val sysfs = mutableMapOf<String, MutableMap<String, Long>>()
        var inBattery = false
        var sectionLines = 0
        var recognized = false
        var limited = false
        fun line(line: String) {
            val t = line.trim()
            if (t == "Current Battery Service state:" ||
                batteryHeader.matches(t)) {
                inBattery = true
                sectionLines = 0
                recognized = true
                return
            }
            if (t.startsWith("DUMP OF SERVICE", true) || t.startsWith("------")) inBattery = false
            if (inBattery && ++sectionLines > 100) inBattery = false
            if (inBattery) {
                val m = numeric.matchEntire(t)
                val key = m?.groupValues?.get(1)?.lowercase()?.trim()
                if (key != null && key in keys) {
                    val parsed = m?.groupValues?.get(2)?.toLongOrNull()
                    if (parsed != null) values.putIfAbsent(key, parsed)
                }
            }
            val d = driver.matchEntire(t)
            if (d != null) {
                val value = d.groupValues[4].toLongOrNull() ?: return
                sysfs.getOrPut(d.groupValues[2]) { mutableMapOf() }.putIfAbsent(d.groupValues[3], value)
                recognized = true
            }
        }
        fun result(): BugreportBattery {
            fun int(k: String, range: IntRange): Int? = values[k]?.takeIf { it in range.first.toLong()..range.last.toLong() }?.toInt()
            val fullPair = listOf("battery", "bms").mapNotNull { dir ->
                val f = sysfs[dir]?.get("charge_full")?.takeIf { it in 1..100_000_000L }
                val d = sysfs[dir]?.get("charge_full_design")?.takeIf { it in 1..100_000_000L }
                if (f != null && d != null) Triple(dir, f, d) else null
            }.firstOrNull()
            val soh = listOf("battery", "bms").firstNotNullOfOrNull { sysfs[it]?.get("soh")?.takeIf { v -> v in 1..120 }?.toInt() }
            val ratio = fullPair?.let { BatteryStats.healthRatio(it.second.toDouble(), it.third.toDouble()) }
            val level = int("level", 0..10000)
            val scale = int("scale", 1..10000)
            return BugreportBattery(
                level = if (level != null && scale != null) BatteryDiagnostics.level(level, scale) else null,
                temperatureC = int("temperature", -400..1200)?.let { BatteryDiagnostics.temperature(it) },
                voltageMv = int("voltage", 1..20000),
                condition = when (int("health", 1..7)) {
                    1 -> "Unknown"; 2 -> "Good"; 3 -> "Overheating"; 4 -> "Dead"
                    5 -> "Over voltage"; 6 -> "Unspecified failure"; 7 -> "Cold"; else -> null
                },
                status = when (int("status", 1..5)) {
                    1 -> "Unknown"; 2 -> "Charging"; 3 -> "Discharging"; 4 -> "Not charging"; 5 -> "Full"; else -> null
                },
                chargeCounterMicroAh = values["charge counter"]?.takeIf { it in 0..100_000_000L },
                cycles = int("cycle count", 0..100_000) ?: int("cycle_count", 0..100_000)
                    ?: listOf("battery", "bms").firstNotNullOfOrNull { sysfs[it]?.get("cycle_count")?.takeIf { v -> v in 0..100_000 }?.toInt() },
                chargeFullMicroAh = fullPair?.second,
                chargeDesignMicroAh = fullPair?.third,
                wearHealth = soh ?: ratio,
                wearSource = if (soh != null) "Driver state of health (soh)" else if (ratio != null) "Full / design charge from the same driver" else null,
                source = if (sysfs.isNotEmpty()) "Explicit battery/bms driver fields; Battery Service state when present"
                    else if (recognized) "Android Battery Service snapshot in selected report" else "No recognized battery section",
                limited = limited,
            )
        }
    }

    fun parse(raw: InputStream, maxBytes: Long = MAX_BYTES, checkpoint: () -> Unit = {}): BugreportBattery {
        require(maxBytes in 1..MAX_BYTES)
        val input = BufferedInputStream(raw)
        var fields = Fields()
        var remaining = maxBytes
        fun scan(stream: InputStream, collect: Boolean): Boolean {
            val buffer = ByteArray(16 * 1024)
            val line = StringBuilder()
            var discard = false
            while (remaining > 0) {
                checkpoint()
                val n = stream.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                if (n < 0) {
                    if (collect && !discard && line.isNotEmpty()) fields.line(line.toString())
                    return true
                }
                if (n == 0) return false
                remaining -= n
                if (!collect) continue
                for (i in 0 until n) {
                    val ch = buffer[i].toInt() and 0xff
                    if (ch == 10) {
                        if (!discard) fields.line(line.toString())
                        line.setLength(0)
                        discard = false
                    } else if (!discard) {
                        if (line.length >= MAX_LINE) {
                            line.setLength(0)
                            discard = true
                        } else if (ch != 13) line.append(if (ch in 32..126 || ch == 9) ch.toChar() else '\uFFFD')
                    }
                }
            }
            return false
        }
        input.mark(4)
        val a = input.read()
        val b = input.read()
        input.reset()
        if (a == 'P'.code && b == 'K'.code) {
            ZipInputStream(input).use { zip ->
                var count = 0
                while (remaining > 0 && count < MAX_ENTRIES) {
                    checkpoint()
                    val entry = zip.nextEntry ?: return@use
                    count++
                    // Check only report TXT files, not unrelated log entries. Never extract paths.
                    val name = entry.name.substringAfterLast('/').lowercase()
                    val isReport = !entry.isDirectory && name.endsWith(".txt") &&
                        (name.startsWith("bugreport") || name.startsWith("dumpstate") || name == "battery.txt")
                    if (isReport) fields = Fields()
                    if (!scan(zip, isReport)) { fields.limited = true; return@use }
                    zip.closeEntry()
                    // Use one self-contained report snapshot; never mix files or battery drivers.
                    if (isReport && fields.result().hasData) return@use
                }
                fields.limited = true
            }
        } else {
            input.use { fields.limited = !scan(it, true) }
        }
        return fields.result()
    }
}

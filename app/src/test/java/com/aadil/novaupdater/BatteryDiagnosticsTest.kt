package com.aadil.novaupdater

import com.aadil.novaupdater.tools.BatteryDiagnostics
import com.aadil.novaupdater.tools.BatteryStats
import com.aadil.novaupdater.tools.BugreportBatteryParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class BatteryDiagnosticsTest {
    private fun parse(text: String) = BugreportBatteryParser.parse(ByteArrayInputStream(text.toByteArray()))
    private val sample = """
        DUMP OF SERVICE battery:
          Current Battery Service state:
          AC powered: false
          status: 2
          health: 2
          level: 8
          scale: 100
          voltage: 4310
          temperature: 303
          charge counter: 450000
          cycle count: 163
        DUMP OF SERVICE batterystats:
          level: 999
    """.trimIndent()

    @Test fun levelCalculatesScaleAndRejectsBadData() {
        assertEquals(8, BatteryDiagnostics.level(8, 100))
        assertEquals(50, BatteryDiagnostics.level(500, 1000))
        assertNull(BatteryDiagnostics.level(-1, 100))
        assertNull(BatteryDiagnostics.level(1, 0))
        assertNull(BatteryDiagnostics.level(101, 100))
        assertEquals(100, BatteryDiagnostics.level(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun temperatureAndMissingValues() {
        assertEquals(30.3f, BatteryDiagnostics.temperature(303)!!, 0.01f)
        assertNull(BatteryDiagnostics.temperature(Int.MIN_VALUE))
        assertNull(BatteryDiagnostics.temperature(999999))
        assertNull(BatteryDiagnostics.integerProperty(Int.MIN_VALUE))
        assertEquals(-300000, BatteryDiagnostics.integerProperty(-300000))
        assertNull(BatteryDiagnostics.longProperty(Long.MIN_VALUE))
        assertNull(BatteryDiagnostics.eta(-1))
        assertEquals(0L, BatteryDiagnostics.eta(0))
    }

    @Test fun explicitUnits() {
        assertEquals(-325.50f, BatteryDiagnostics.milliamps(-325500), 0.01f)
        assertEquals(450f, BatteryDiagnostics.milliampHours(450000), 0.01f)
        assertEquals(2.5, BatteryDiagnostics.wattHours(2500000000L), 0.001)
    }

    @Test fun ratioRequiresRealFiniteCapacities() {
        assertEquals(80, BatteryStats.healthRatio(4000000.0, 5000000.0))
        assertNull(BatteryStats.healthRatio(0.0, 5000000.0))
        assertNull(BatteryStats.healthRatio(5000000.0, 0.0))
        assertNull(BatteryStats.healthRatio(Double.NaN, 100.0))
        assertNull(BatteryStats.healthRatio(200.0, 100.0))
    }

    @Test fun parsesRecognizedSnapshotWithoutInferringWearHealth() {
        val r = parse(sample)
        assertEquals(8, r.level)
        assertEquals(30.3f, r.temperatureC!!, 0.01f)
        assertEquals(4310, r.voltageMv)
        assertEquals("Good", r.condition)
        assertEquals("Charging", r.status)
        assertEquals(450000L, r.chargeCounterMicroAh)
        assertEquals(163, r.cycles)
        assertNull(r.wearHealth)
        assertFalse(r.limited)
    }

    @Test fun ignoresUnrelatedLogsAndUnverifiedOemCodes() {
        val r = parse("log level: 80\nhealth: 2\ncharge counter: 900\nMF_05: 99\nMB_06: 2\nauth_token: secret")
        assertFalse(r.hasData)
        assertEquals("No recognized battery section", r.source)
        assertFalse(r.toString().contains("secret"))
    }

    @Test fun explicitSameDriverCapacitiesAndStateOfHealth() {
        val r = parse(sample + "\n/sys/class/power_supply/battery/charge_full: 4200000\n/sys/class/power_supply/battery/charge_full_design: 5000000")
        assertEquals(84, r.wearHealth)
        assertEquals(4200000L, r.chargeFullMicroAh)
        assertEquals(5000000L, r.chargeDesignMicroAh)
        assertNotNull(r.wearSource)
        val soh = parse("/sys/class/power_supply/bms/soh: 88")
        assertEquals(88, soh.wearHealth)
        val mixed = parse("/sys/class/power_supply/battery/charge_full: 4200000\n/sys/class/power_supply/bms/charge_full_design: 5000000")
        assertNull(mixed.wearHealth)
    }

    @Test fun invalidScaleAndInvalidTemperatureStayUnknown() {
        val r = parse("Current Battery Service state:\nlevel: 75\nscale: 0\ntemperature: -99999\nvoltage: -1\ncharge counter: -100")
        assertNull(r.level)
        assertNull(r.temperatureC)
        assertNull(r.voltageMv)
        assertNull(r.chargeCounterMicroAh)
    }

    @Test fun zipIteratesAllowedReportEntriesOnly() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { z ->
            z.putNextEntry(ZipEntry("../unrelated.txt"))
            z.write("Current Battery Service state:\nlevel: 100\nscale: 100\n".toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("bugreport-test.txt"))
            z.write(sample.toByteArray())
            z.closeEntry()
        }
        val r = BugreportBatteryParser.parse(ByteArrayInputStream(bytes.toByteArray()))
        assertEquals(8, r.level)
    }

    @Test fun maxBytesAndOversizedLineAreBounded() {
        val r = BugreportBatteryParser.parse(ByteArrayInputStream(sample.toByteArray()), maxBytes = 16)
        assertTrue(r.limited)
        assertFalse(r.hasData)
        val long = parse("Current Battery Service state:\n" + "x".repeat(9000) + "\nlevel: 50\nscale: 100\n")
        assertEquals(50, long.level)
    }

    @Test fun cancellationCheckpointStopsImport() {
        var hit = false
        try {
            BugreportBatteryParser.parse(ByteArrayInputStream(sample.toByteArray())) {
                throw java.util.concurrent.CancellationException("cancel")
            }
        } catch (_: java.util.concurrent.CancellationException) { hit = true }
        assertTrue(hit)
    }
}

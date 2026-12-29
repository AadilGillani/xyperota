package com.aadil.novaupdater

import com.aadil.novaupdater.core.ScreenMeasure
import org.junit.Assert.*
import org.junit.Test

class ScreenMeasureTest {
    @Test fun threeFourFivePanel() {
        assertEquals(500.0, ScreenMeasure.ppi("1500", "2000", "5")!!, 0.0001)
    }

    @Test fun portraitAndLandscapeAgree() {
        val normal = ScreenMeasure.ppi("1080", "2400", "6.67")!!
        assertTrue(normal in 394.0..395.0)
        assertEquals(normal, ScreenMeasure.ppi("2400", "1080", "6.67")!!, 1e-10)
    }

    @Test fun localDigitsAndSeparators() {
        val known = ScreenMeasure.ppi("1080", "2400", "6.67")
        assertEquals(known, ScreenMeasure.ppi("۱۰۸۰", "۲۴۰۰", "۶٫۶۷"))
        assertEquals(known, ScreenMeasure.ppi("१०८०", "२४००", "6,67"))
        assertEquals(known, ScreenMeasure.ppi(" ١٠٨٠ ", "٢٤٠٠", "٦٫٦٧"))
        assertEquals(known, ScreenMeasure.ppi("１０８０", "２４００", "6.67"))
    }

    @Test fun pixelCountsAreWholeNumbers() {
        for (bad in listOf("1,080", "10.5", "۱۰٫۵", "١٬٠٨٠", "1 080", "0", "-4", "1080px", "")) {
            assertNull(ScreenMeasure.ppi(bad, "1920", "5.5"))
            assertNull(ScreenMeasure.ppi("1080", bad, "5.5"))
        }
    }

    @Test fun badDiagonalDoesNotYieldAnEstimate() {
        for (bad in listOf("0", "-1", "2.", "1.001", "0.00", "1,2.3", "6in", "1e5", "+1", "NaN",
                "Infinity", "  ", "1".repeat(512))) {
            assertNull(ScreenMeasure.ppi("1080", "2400", bad))
        }
    }

    @Test fun noIntegerOverflowOnHighResolution() {
        assertEquals(50000.0, ScreenMeasure.ppi("300000", "400000", "10")!!, 0.001)
    }

    @Test fun calibrationHasAFiniteTickBudget() {
        for (bad in listOf("-1", "0", "0.99", "500.01", "501", "1.0.0", "10mm", "NaN", "")) {
            assertNull(ScreenMeasure.span(bad))
        }
        assertEquals(1.0, ScreenMeasure.span("1")!!, 0.0)
        assertEquals(500.0, ScreenMeasure.span("۵۰۰")!!, 0.0)
    }

    @Test fun invalidOrMissingCalibrationHidesTheMarker() {
        for (length in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 501.0)) {
            assertNull(ScreenMeasure.marker("1", length))
        }
    }

    @Test fun noClampingOrPartialParsing() {
        for (bad in listOf("0", " ", "70.01", "-5", "5.6.7", "mm", "99e-2", "12mm")) {
            assertNull(ScreenMeasure.marker(bad, 70.0))
        }
        assertEquals(1f, ScreenMeasure.marker("70", 70.0)!!, 0f)
    }

    @Test fun fractionalSpanScalesToPhysicalGap() {
        val span = ScreenMeasure.span("62,5")
        val ratio = ScreenMeasure.marker("۱۲٫۵", span)!!
        assertEquals(.2f, ratio, 0.00001f)
        assertEquals(230f, ScreenMeasure.position(1000f, ratio, false), 0.001f)
    }

    @Test fun endpointsAndRtlMirror() {
        assertEquals(50f, ScreenMeasure.position(1000f, 0f, false), 0.001f)
        assertEquals(950f, ScreenMeasure.position(1000f, 1f, false), 0.001f)
        for (i in 0..100) {
            val ltr = ScreenMeasure.position(720f, i / 100f, false)
            val rtl = ScreenMeasure.position(720f, i / 100f, true)
            assertEquals(720f, ltr + rtl, .001f)
        }
    }

    @Test fun invalidGeometryStopsBeforeDrawing() {
        for (fraction in listOf(-.001f, 1.001f, Float.NaN)) {
            assertThrows(IllegalArgumentException::class.java) { ScreenMeasure.position(360f, fraction, false) }
        }
        for (width in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { ScreenMeasure.position(width, 0f, false) }
        }
    }
}

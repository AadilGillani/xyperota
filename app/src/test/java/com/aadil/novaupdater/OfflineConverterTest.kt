package com.aadil.novaupdater

import com.aadil.novaupdater.core.OfflineConverter as C
import com.aadil.novaupdater.core.OfflineConverter.Kind.*
import com.aadil.novaupdater.core.OfflineConverter.Rate
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OfflineConverterTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val date = "2026-12-28"
    private val rate = Rate.create("USD", "PKR", "3.25", date, today)!!

    @Test fun lengthStandards() {
        assertEquals("1.609344", C.display(C.convert(LENGTH, "1", "mi", "km")!!))
        assertEquals("12", C.display(C.convert(LENGTH, "1", "ft", "in")!!))
    }

    @Test fun massStandards() {
        assertEquals("453.59237", C.display(C.convert(MASS, "1", "lb", "g")!!))
        assertEquals("16", C.display(C.convert(MASS, "1", "lb", "oz")!!))
    }

    @Test fun speedStandards() {
        assertEquals("10", C.display(C.convert(SPEED, "36", "km/h", "m/s")!!))
        assertEquals("0.44704", C.display(C.convert(SPEED, "1", "mph", "m/s")!!))
    }

    @Test fun binaryAndDecimalAreDistinct() {
        assertEquals("1.073741824", C.display(C.convert(STORAGE, "1", "GiB", "GB")!!))
        assertEquals("1024", C.display(C.convert(STORAGE, "1", "KiB", "B")!!))
    }

    @Test fun waterFreezingPointAndNegativeCrossover() {
        assertEquals("0", C.display(C.convert(TEMPERATURE, "32", "°F", "°C")!!))
        assertEquals("32", C.display(C.convert(TEMPERATURE, "0", "°C", "°F")!!))
        assertEquals("-40", C.display(C.convert(TEMPERATURE, "−40", "°C", "°F")!!))
    }

    @Test fun absoluteZeroIsInclusiveAndExact() {
        assertEquals("0", C.display(C.convert(TEMPERATURE, "-459.67", "°F", "K")!!))
        assertEquals("-273.15", C.display(C.convert(TEMPERATURE, "0", "K", "°C")!!))
        assertNull(C.convert(TEMPERATURE, "-459.670001", "°F", "K"))
        assertNull(C.convert(TEMPERATURE, "-273.150001", "°C", "K"))
        assertNull(C.convert(TEMPERATURE, "-0.00001", "K", "°C"))
    }

    @Test fun categoriesAreIsolatedAndNonnegative() {
        assertNull(C.convert(LENGTH, "1", "m", "kg"))
        assertNull(C.convert(MASS, "-1", "g", "kg"))
        assertNull(C.convert(STORAGE, "1", "mb", "B"))
        assertNull(C.convert(SPEED, "-5", "mph", "km/h"))
    }

    @Test fun localDigitsAndDecimalMarks() {
        for (v in listOf("۱٫۵", "١٫٥", "१.५", "1,5", " 1.5 ")) {
            assertEquals("150", C.display(C.convert(LENGTH, v, "m", "cm")!!))
        }
    }

    @Test fun refuseNonfiniteOrMixedInputs() {
        for (v in listOf("", ".", "1.", "NaN", "∞", "1e9", "--2", "+1", "1,200.5", "1 000", "1".repeat(40), "0.1234567890123")) {
            assertNull(C.convert(LENGTH, v, "m", "cm"))
        }
    }

    @Test fun tinyConversionsDoNotDisappear() {
        assertEquals("0.000000000000000001", C.display(C.convert(LENGTH, "0.000000000001", "mm", "km")!!))
    }

    @Test fun rateMustBeExplicitAndPaired() {
        assertNull(C.convert(CURRENCY, "1", "USD", "PKR", null, today))
        assertNull(C.convert(CURRENCY, "1", "USD", "EUR", rate, today))
        assertNull(C.convert(CURRENCY, "-1", "USD", "PKR", rate, today))
        assertNull(Rate.create("USD", "USD", "1", date, today))
        assertNull(Rate.create("XYZ", "USD", "1", date, today))
    }

    @Test fun forwardAndReverseUseSameQuote() {
        assertEquals("13", C.display(C.convert(CURRENCY, "4", "USD", "PKR", rate, today)!!))
        assertEquals("4", C.display(C.convert(CURRENCY, "13", "PKR", "USD", rate, today)!!))
    }

    @Test fun onlyPositiveRates() {
        for (v in listOf("0", "-1", "0.00", "NaN", "2e3")) assertNull(Rate.create("USD", "PKR", v, date, today))
    }

    @Test fun rateDateIsMandatoryAndValidatedAgain() {
        for (v in listOf("", "2026-02-29", "2026-12-31", "0000-01-01", "26-12-28")) {
            assertNull(Rate.create("USD", "PKR", "1", v, today))
        }
        assertNull(C.convert(CURRENCY, "1", "USD", "PKR", rate, today.minusDays(3)))
    }

    @Test fun storedPricePreservesEarlierDateAndDirection() {
        assertEquals("USD|PKR|3.25|2026-12-28", rate.encode())
        val restored = Rate.decode(rate.encode(), today)!!
        assertTrue(restored.date < today)
        assertTrue(restored.matches("PKR", "USD"))
        assertEquals(rate.encode(), restored.encode())
    }

    @Test fun invalidCacheIsNeverUsed() {
        for (v in listOf(null, "", "USD|PKR|1", "USD|PKR|0|2026-01-01", rate.encode() + "|4", "x".repeat(99))) {
            assertNull(Rate.decode(v, today))
        }
        assertNull(Rate.decode(rate.encode(), today.minusDays(3)))
    }

    @Test fun quoteAcceptsLocalDigitsAndNormalizesForStorage() {
        val entered = Rate.create("USD", "PKR", "۳٫۲۵", "۲۰۲۶-۱۲-۲۸", today)!!
        assertEquals(rate.encode(), entered.encode())
    }
}

package com.aadil.novaupdater

import com.aadil.novaupdater.core.PasswordGenerator
import org.junit.Assert.*
import org.junit.Test

/** Synthetic indices only. Never generate, read or print real credentials in a test. */
class PasswordGeneratorTest {
    private val basic = listOf(0, 25, 49)
    private val all = basic + 57

    private fun fixture(length: Int, symbols: Boolean, indices: List<Int>): String {
        var n = 0
        return PasswordGenerator.sample(length, symbols) { bound ->
            assertEquals(if (symbols) 69 else 57, bound)
            indices[n++ % indices.size]
        }.also { assertEquals(length, n) }
    }

    @Test fun allLengthChoicesUseTheRequestedCharacterGroups() {
        assertEquals(listOf(16, 20, 24, 32), PasswordGenerator.lengths)
        for (size in PasswordGenerator.lengths) for (symbols in listOf(false, true)) {
            val value = fixture(size, symbols, if (symbols) all else basic)
            assertEquals(size, value.length)
            assertTrue(value.any { it.isLowerCase() })
            assertTrue(value.any { it.isUpperCase() })
            assertTrue(value.any { it.isDigit() })
            assertEquals(symbols, value.any { !it.isLetterOrDigit() })
        }
    }

    @Test fun allPoolPositionsAreDistinctAndReadable() {
        for (symbols in listOf(false, true)) {
            val count = if (symbols) 69 else 57
            val values = (0 until count).map { fixture(16, symbols, listOf(it) + (if (symbols) all else basic)).first() }
            assertEquals(count, values.distinct().size)
            assertTrue(values.none { it in "lI01O" || it.isWhitespace() })
            if (!symbols) assertTrue(values.all { it.isLetterOrDigit() })
        }
    }

    @Test fun noFixedOrderIsImposed() {
        val v = fixture(16, true, all.reversed())
        assertTrue(!v[0].isLetterOrDigit() && v[1].isDigit() && v[2].isUpperCase() && v[3].isLowerCase())
    }

    @Test fun missingGroupDiscardsTheEntireDraw() {
        for (missing in all) {
            val bad = all - missing
            var n = 0
            val result = PasswordGenerator.sample(16, true) {
                val i = n++
                if (i < 16) bad[i % bad.size] else all[(i - 16) % all.size]
            }
            assertEquals(32, n)
            assertTrue(result == fixture(16, true, all))
        }
    }

    @Test fun unsupportedLengthsStopBeforeSampling() {
        for (size in listOf(-1, 0, 1, 15, 17, 33, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                PasswordGenerator.sample(size, false) { throw AssertionError("Unexpected draw") }
            }
        }
    }

    @Test fun invalidIndexCannotBeFoldedIntoRange() {
        for (index in listOf(-1, 57, Int.MAX_VALUE)) {
            assertThrows(IllegalStateException::class.java) { PasswordGenerator.sample(16, false) { index } }
        }
    }

    @Test fun unavailableRandomnessHasNoFallback() {
        var calls = 0
        assertThrows(UnsupportedOperationException::class.java) {
            PasswordGenerator.sample(20, true) { calls++; throw UnsupportedOperationException() }
        }
        assertEquals(1, calls)
    }

    @Test fun repeatedSingleClassStopsAtTheRetryBound() {
        var calls = 0
        assertThrows(IllegalStateException::class.java) { PasswordGenerator.sample(16, false) { calls++; 0 } }
        assertEquals(16 * 128, calls)
    }
}

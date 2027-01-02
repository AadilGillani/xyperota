package com.aadil.novaupdater

import com.aadil.novaupdater.core.CompassLevel
import com.aadil.novaupdater.core.CompassLevel.Sample
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CompassLevelTest {
    private val now = 2_000_000_000L
    private val flat = Sample(0.0, 0.0, 9.81, now)
    private val north = Sample(0.0, 40.0, -18.0, now)
    private fun read(a: Sample? = flat, m: Sample? = north, rotation: Int = 0) =
        CompassLevel.read(a, m, rotation, now)

    @Test fun flatNorthIsCentered() {
        val state = read()!!
        assertEquals(0, state.tiltTenths)
        assertEquals(0f, state.bubbleX, 0.00001f)
        assertEquals(0f, state.bubbleY, 0.00001f)
        assertEquals(0, state.heading)
    }

    @Test fun fullCircleAndRoundingWrap() {
        for (angle in 0..359) {
            val radians = Math.toRadians(angle.toDouble())
            val m = north.copy(x = -40 * sin(radians), y = 40 * cos(radians))
            for (rotation in 0..3) {
                assertEquals((angle + rotation * 90) % 360, read(m = m, rotation = rotation)!!.heading)
            }
        }
        assertEquals(0, read(m = north.copy(x = 0.2))!!.heading)
    }

    @Test fun clockwiseAndCounterclockwiseSidesPointEastAndWest() {
        assertEquals(90, read(m = north.copy(x = -40.0, y = 0.0))!!.heading)
        assertEquals(270, read(m = north.copy(x = 40.0, y = 0.0))!!.heading)
        assertEquals(180, read(m = north.copy(y = -40.0))!!.heading)
    }

    @Test fun pitchDoesNotChangeHeading() {
        for (degrees in listOf(-55, -30, 0, 25, 55)) {
            val rad = Math.toRadians(degrees.toDouble())
            val s = sin(rad)
            val c = cos(rad)
            val a = Sample(0.0, 9.81 * s, 9.81 * c, now)
            // 45 degrees clockwise from north, with a downward magnetic component.
            val field = Sample(-20.0, 20 * c - 40 * s, -20 * s - 40 * c, now)
            val state = read(a, field)!!
            assertEquals(45, state.heading)
            assertEquals(abs(degrees) * 10, state.tiltTenths)
        }
    }

    @Test fun highRightEdgeFollowsTheRotatedDisplay() {
        val angle = Math.toRadians(5.0)
        val a = Sample(9.81 * sin(angle), 0.0, 9.81 * cos(angle), now)
        for ((r, point) in listOf(0.5f to 0f, 0f to -0.5f, -0.5f to 0f, 0f to 0.5f).withIndex()) {
            val state = read(a, rotation = r)!!
            assertEquals(point.first, state.bubbleX, 0.00001f)
            assertEquals(point.second, state.bubbleY, 0.00001f)
            assertEquals(50, state.tiltTenths)
        }
    }

    @Test fun steepTiltClampsDotAndHidesHeading() {
        val state = read(Sample(6.0, -7.0, 2.0, now))!!
        assertTrue(state.tiltTenths > 600)
        assertEquals(1f, hypot(state.bubbleX, state.bubbleY), 0.00001f)
        assertNull(state.heading)
    }

    @Test fun magneticSensorIsOptional() {
        val state = read(m = null)!!
        assertNull(state.heading)
        assertEquals(0, state.tiltTenths)
    }

    @Test fun headingNeedsHorizontalField() {
        assertNull(read(m = Sample(0.0, 0.0, 50.0, now))!!.heading)
        assertNull(read(m = Sample(1.0, 1.0, -50.0, now))!!.heading)
    }

    @Test fun implausibleFieldDoesNotHideLevel() {
        for (y in listOf(0.0, 9.0, 125.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(read(m = Sample(0.0, y, 0.0, now))!!.heading)
        }
    }

    @Test fun noLevelOnMissingOrUnusableAcceleration() {
        assertNull(read(a = null))
        for (z in listOf(-9.81, 0.0, 5.0, 13.0, Double.NaN, Double.NEGATIVE_INFINITY)) {
            assertNull(read(flat.copy(z = z)))
        }
        assertNull(read(Sample(9.81, 0.0, 0.0, now)))
    }

    @Test fun staleFutureOrInvalidSampleCannotSurviveResume() {
        for (time in listOf(-1L, now - 1_000_000_001L, now + 1L)) {
            assertNull(read(flat.copy(nanos = time)))
            assertNull(read(m = north.copy(nanos = time))!!.heading)
        }
    }

    @Test fun asynchronousSamplesHaveLimitedSkew() {
        assertEquals(0, read(m = north.copy(nanos = now - 350_000_000L))!!.heading)
        assertNull(read(m = north.copy(nanos = now - 350_000_001L))!!.heading)
        assertNull(read(flat.copy(nanos = now - 400_000_000L))!!.heading)
    }

    @Test fun noGuessForUnknownDisplayRotation() {
        assertNull(read(rotation = -1))
        assertNull(read(rotation = 4))
    }
}

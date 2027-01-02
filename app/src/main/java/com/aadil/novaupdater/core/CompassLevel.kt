package com.aadil.novaupdater.core

import kotlin.math.*

/** A face-up inclinometer and tilt-compensated magnetic compass. No location or true north. */
internal object CompassLevel {
    data class Sample(val x: Double, val y: Double, val z: Double, val nanos: Long) {
        fun fresh(now: Long) = nanos >= 0 && now >= nanos && now - nanos <= 1_000_000_000L

        // Surface.ROTATION_90 places the hardware +X axis at the top of the display.
        fun screen(rotation: Int): Sample? = when (rotation) {
            0 -> this
            1 -> copy(x = -y, y = x)
            2 -> copy(x = -x, y = -y)
            3 -> copy(x = y, y = -x)
            else -> null
        }

        val length: Double get() = sqrt(x * x + y * y + z * z)
        fun unit() = length.let { Sample(x / it, y / it, z / it, nanos) }
        fun cross(b: Sample) = Sample(y * b.z - z * b.y, z * b.x - x * b.z, x * b.y - y * b.x, nanos)
    }

    data class Reading(
        val tiltTenths: Int,
        val bubbleX: Float,
        val bubbleY: Float,
        val heading: Int?,
    )

    /** Acceleration in m/s² and calibrated field in µT. Both timestamps use elapsed realtime. */
    fun read(acceleration: Sample?, field: Sample?, rotation: Int, now: Long): Reading? {
        val a = acceleration?.screen(rotation) ?: return null
        if (!a.fresh(now) || a.length !in 8.0..11.5 || a.z <= 0.0) return null
        val up = a.unit()
        val radius = hypot(up.x, up.y)
        val tilt = Math.toDegrees(atan2(radius, up.z))
        // Bubble follows the high edge and reaches the rim at ten degrees.
        val scale = if (radius == 0.0) 0.0 else min(1.0, tilt / 10.0) / radius
        val heading = if (tilt <= 60.0) heading(up, field?.screen(rotation), now) else null
        return Reading((tilt * 10).roundToInt(), (up.x * scale).toFloat(), (-up.y * scale).toFloat(), heading)
    }

    private fun heading(up: Sample, field: Sample?, now: Long): Int? {
        if (field == null || !field.fresh(now) || abs(up.nanos - field.nanos) > 350_000_000L) return null
        if (field.length !in 10.0..100.0) return null
        val horizontal = field.cross(up)
        if (horizontal.length < 5.0) return null
        val east = horizontal.unit()
        val north = up.cross(east)
        // Project the top edge of the display onto the horizontal east/north plane.
        return (Math.toDegrees(atan2(east.y, north.y)).roundToInt() + 360) % 360
    }
}

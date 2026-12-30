package com.aadil.novaupdater.core

import kotlin.math.hypot

/** Physical panel density and a separately calibrated ruler. Neither uses Android's logical DPI. */
internal object ScreenMeasure {
    private val number = Regex("""[0-9]{1,6}(?:\.[0-9]{1,2})?""")

    // Permit local decimal digits and a decimal point, decimal comma or Arabic decimal separator.
    // Never silently strip a sign, grouping character, exponent or trailing unit.
    private fun parse(input: String, whole: Boolean = false): Double? {
        if (input.length > 12) return null
        val token = buildString {
            for (c in input.trim()) when {
                c.isDigit() -> append(c.digitToInt())
                !whole && c in ".,٫" -> append('.')
                else -> return null
            }
        }
        return token.takeIf(number::matches)?.toDoubleOrNull()?.takeIf { it > 0 }
    }

    fun ppi(width: String, height: String, inches: String): Double? {
        val w = parse(width, whole = true) ?: return null
        val h = parse(height, whole = true) ?: return null
        val d = parse(inches) ?: return null
        return hypot(w, h) / d
    }

    fun span(input: String): Double? = parse(input)?.takeIf { it in 1.0..500.0 }

    /** Position as a fraction of the space between the reference marks. */
    fun marker(input: String, length: Double?): Float? {
        if (length == null || length !in 1.0..500.0) return null
        val mm = parse(input)?.takeIf { it <= length } ?: return null
        return (mm / length).toFloat()
    }

    fun position(width: Float, fraction: Float, rtl: Boolean): Float {
        require(width.isFinite() && width > 0 && fraction in 0f..1f)
        val offset = width * (0.05f + 0.9f * fraction)
        return if (rtl) width - offset else offset
    }
}

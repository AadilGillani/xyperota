package com.aadil.novaupdater.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** On-device conversions. No bundled prices, remote calls or automatic exchange rate. */
internal object OfflineConverter {
    private val precision = MathContext(14, RoundingMode.HALF_EVEN)
    private val decimal = Regex("""-?[0-9]{1,14}(?:\.[0-9]{1,12})?""")

    private fun digits(raw: String) = buildString {
        for (c in raw) if (c.isDigit()) append(c.digitToInt()) else append(c)
    }

    private fun parse(raw: String): BigDecimal? {
        if (raw.length > 32) return null
        val value = digits(raw.trim()).replace(',', '.').replace('٫', '.').replace('−', '-')
        return value.takeIf(decimal::matches)?.toBigDecimalOrNull()
    }

    fun display(value: BigDecimal): String = value.round(precision).stripTrailingZeros().toPlainString()

    // A linear unit maps to (amount + offset) * factor. The temperature base is
    // nine times Kelvin so all input conversions stay exact, even at absolute zero.
    private class Scale(multiplier: String, shift: String = "0") {
        val factor = BigDecimal(multiplier)
        val offset = BigDecimal(shift)
    }

    enum class Kind { LENGTH, MASS, TEMPERATURE, STORAGE, SPEED, CURRENCY }

    private val scales = mapOf(
        Kind.LENGTH to linkedMapOf(
            "km" to Scale("1000"), "mi" to Scale("1609.344"), "m" to Scale("1"),
            "cm" to Scale("0.01"), "mm" to Scale("0.001"), "ft" to Scale("0.3048"), "in" to Scale("0.0254"),
        ),
        Kind.MASS to linkedMapOf(
            "kg" to Scale("1000"), "lb" to Scale("453.59237"), "g" to Scale("1"),
            "mg" to Scale("0.001"), "oz" to Scale("28.349523125"),
        ),
        Kind.TEMPERATURE to linkedMapOf(
            "°C" to Scale("9", "273.15"), "°F" to Scale("5", "459.67"), "K" to Scale("9"),
        ),
        Kind.STORAGE to linkedMapOf(
            "GB" to Scale("1000000000"), "GiB" to Scale("1073741824"), "MB" to Scale("1000000"),
            "MiB" to Scale("1048576"), "kB" to Scale("1000"), "KiB" to Scale("1024"), "B" to Scale("1"),
        ),
        Kind.SPEED to linkedMapOf(
            "km/h" to Scale("1000"), "mph" to Scale("1609.344"), "m/s" to Scale("3600"),
        ),
    )
    private val currencies = listOf("USD", "PKR", "AED", "SAR", "EUR", "GBP", "CNY", "INR", "TRY", "JPY", "CAD", "AUD")

    fun units(kind: Kind): List<String> = scales[kind]?.keys?.toList() ?: currencies

    class Rate private constructor(val from: String, val to: String, val value: BigDecimal, val date: LocalDate) {
        fun encode() = listOf(from, to, value.toPlainString(), date.toString()).joinToString("|")

        fun matches(source: String, destination: String) =
            (from == source && to == destination) || (to == source && from == destination)

        companion object {
            fun create(from: String, to: String, raw: String, asOf: String, today: LocalDate): Rate? {
                if (from !in currencies || to !in currencies || from == to || asOf.length != 10) return null
                val number = parse(raw)?.takeIf { it.signum() > 0 } ?: return null
                val date = try {
                    LocalDate.parse(digits(asOf))
                } catch (_: DateTimeParseException) {
                    return null
                }
                if (date.year < 1 || date > today) return null
                return Rate(from, to, number, date)
            }

            fun decode(raw: String?, today: LocalDate): Rate? {
                if (raw == null || raw.length > 64) return null
                val items = raw.split('|')
                if (items.size != 4) return null
                return create(items[0], items[1], items[2], items[3], today)
            }
        }
    }

    fun convert(kind: Kind, raw: String, from: String, to: String,
                rate: Rate? = null, today: LocalDate = LocalDate.now()): BigDecimal? {
        val amount = parse(raw) ?: return null
        if (kind == Kind.CURRENCY) {
            if (rate == null || rate.date > today || !rate.matches(from, to) || amount.signum() < 0) return null
            return if (rate.from == from) amount.multiply(rate.value) else amount.divide(rate.value, precision)
        }
        val units = scales[kind] ?: return null
        val source = units[from] ?: return null
        val target = units[to] ?: return null
        val base = (amount + source.offset) * source.factor
        if (base.signum() < 0) return null
        return (base - target.offset * target.factor).divide(target.factor, precision)
    }
}

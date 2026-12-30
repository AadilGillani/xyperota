package com.aadil.novaupdater.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.*

/** Offline city estimates in PKT. No device location, alarms, saved coordinates or network. */
internal object PakistanPrayers {
    // GeoNames city centres (CC BY), rounded to 0.001°. See docs/PRAYER_TIMES.md.
    enum class City(val latitude: Double, val longitude: Double) {
        LAHORE(31.558, 74.351), KARACHI(24.861, 67.010), ISLAMABAD(33.721, 73.043),
        RAWALPINDI(33.597, 73.048), FAISALABAD(31.416, 73.090), PESHAWAR(34.008, 71.578),
        QUETTA(30.184, 67.001), MULTAN(30.197, 71.478), HYDERABAD(25.397, 68.377),
        GUJRANWALA(32.156, 74.187), SIALKOT(32.493, 74.531), SARGODHA(32.086, 72.674),
        BANNU(32.985, 70.604),
    }

    enum class Event { FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA }

    data class Day(val times: Map<Event, LocalTime>) {
        fun next(at: LocalTime): Event? = Event.entries.firstOrNull {
            it != Event.SUNRISE && times.getValue(it).isAfter(at)
        }
    }

    private val pkt = ZoneOffset.ofHours(5)
    private val epoch = LocalDate.of(2000, 1, 1).toEpochDay()

    fun pakistanTime(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, pkt)

    fun bearing(city: City): Double {
        val here = Math.toRadians(city.latitude)
        val kaaba = Math.toRadians(21.4225)
        val delta = Math.toRadians(39.8262 - city.longitude)
        val angle = atan2(sin(delta), cos(here) * tan(kaaba) - sin(here) * cos(delta))
        return (Math.toDegrees(angle) + 360.0) % 360.0
    }

    private data class Sun(val declination: Double, val equationMinutes: Double)

    // US Naval Observatory approximate solar coordinates. Input is fractional days since J2000 noon UT.
    private fun sun(days: Double): Sun {
        val anomaly = Math.toRadians(357.529 + 0.98560028 * days)
        val mean = 280.459 + 0.98564736 * days
        val ecliptic = Math.toRadians(mean + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val tilt = Math.toRadians(23.439 - 0.00000036 * days)
        val ascension = atan2(cos(tilt) * sin(ecliptic), cos(ecliptic))
        val delta = Math.IEEEremainder(mean - Math.toDegrees(ascension), 360.0)
        return Sun(asin(sin(tilt) * sin(ecliptic)), 4 * delta)
    }

    /** Karachi convention. Bounded to these Pakistan presets, where all six crossings exist. */
    fun day(city: City, date: LocalDate, hanafi: Boolean): Day {
        val latitude = Math.toRadians(city.latitude)
        val offset = pkt.totalSeconds / 60
        val midnight = date.toEpochDay() - epoch - 0.5 - offset / 1440.0
        val meanNoon = 720.0 + offset - 4 * city.longitude
        val factor = if (hanafi) 2.0 else 1.0
        fun eventTime(event: Event): LocalTime {
            var minute = meanNoon
            repeat(3) {
                val solar = sun(midnight + minute / 1440.0)
                val noon = meanNoon - solar.equationMinutes
                val dec = solar.declination
                val altitude = when (event) {
                    Event.DHUHR -> {
                        minute = noon
                        return@repeat
                    }
                    Event.FAJR, Event.ISHA -> Math.toRadians(-18.0)
                    Event.SUNRISE, Event.MAGHRIB -> Math.toRadians(-0.833)
                    Event.ASR -> atan(1.0 / (factor + tan(abs(latitude - dec))))
                }
                val cosine = (sin(altitude) - sin(latitude) * sin(dec)) / (cos(latitude) * cos(dec))
                require(cosine in -1.0..1.0)
                val arc = 4 * Math.toDegrees(acos(cosine))
                minute = if (event == Event.FAJR || event == Event.SUNRISE) noon - arc else noon + arc
            }
            // Show the end of the Fajr window rounded down and prayer starts rounded up.
            val m = if (event == Event.SUNRISE) floor(minute) else floor(minute) + 1
            return LocalTime.ofSecondOfDay(m.toLong() * 60)
        }
        return Day(Event.entries.associateWith(::eventTime))
    }
}

package com.aadil.novaupdater

import com.aadil.novaupdater.core.PakistanPrayers
import com.aadil.novaupdater.core.PakistanPrayers.City
import com.aadil.novaupdater.core.PakistanPrayers.Event
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.*

/** Public city controls and method definitions are linked in docs/PRAYER_TIMES.md. */
class PakistanPrayersTest {
    private val winter = LocalDate.of(2026, 12, 30)
    private val summer = LocalDate.of(2026, 6, 21)
    private val lahore = PakistanPrayers.day(City.LAHORE, winter, true)

    private fun closeTo(day: PakistanPrayers.Day, event: Event, reference: String) {
        val actual = day.times.getValue(event)
        val delta = ChronoUnit.MINUTES.between(LocalTime.parse(reference), actual)
        assertTrue("$event should be near $reference, got $actual", abs(delta) <= 2)
    }

    @Test fun lahoreWinterHanafiControls() {
        closeTo(lahore, Event.FAJR, "05:35")
        closeTo(lahore, Event.SUNRISE, "07:01")
        closeTo(lahore, Event.DHUHR, "12:05")
        closeTo(lahore, Event.ASR, "15:31")
        closeTo(lahore, Event.MAGHRIB, "17:09")
        closeTo(lahore, Event.ISHA, "18:36")
    }

    @Test fun standardAsrOnlyMovesTheAfternoonPrayer() {
        val other = PakistanPrayers.day(City.LAHORE, winter, false)
        closeTo(other, Event.ASR, "14:50")
        assertEquals(listOf(Event.ASR), Event.entries.filter { lahore.times[it] != other.times[it] })
    }

    @Test fun karachiSolsticeControls() {
        val day = PakistanPrayers.day(City.KARACHI, summer, true)
        closeTo(day, Event.FAJR, "04:13")
        closeTo(day, Event.SUNRISE, "05:43")
        closeTo(day, Event.DHUHR, "12:33")
        closeTo(day, Event.MAGHRIB, "19:24")
        closeTo(day, Event.ISHA, "20:53")
    }

    @Test fun islamabadMarchControls() {
        val day = PakistanPrayers.day(City.ISLAMABAD, LocalDate.of(2026, 3, 1), true)
        closeTo(day, Event.FAJR, "05:13")
        closeTo(day, Event.SUNRISE, "06:36")
        closeTo(day, Event.DHUHR, "12:20")
        closeTo(day, Event.MAGHRIB, "18:04")
        closeTo(day, Event.ISHA, "19:26")
    }

    @Test fun allPresetsAcrossALeapYearStayOrderedInBothModes() {
        assertEquals(13, City.entries.size)
        for (city in City.entries) for (day in 1..366) {
            val date = LocalDate.ofYearDay(2028, day)
            val late = PakistanPrayers.day(city, date, true)
            val early = PakistanPrayers.day(city, date, false)
            assertTrue(early.times.getValue(Event.ASR) < late.times.getValue(Event.ASR))
            for (schedule in listOf(late, early)) {
                val times = Event.entries.map { schedule.times.getValue(it) }
                assertTrue(times.zipWithNext().all { (a, b) -> a < b })
                assertTrue(times.all { it.second == 0 && it.nano == 0 })
            }
        }
    }

    @Test fun pakistanMidnightIsIndependentOfDeviceZone() {
        val before = PakistanPrayers.pakistanTime(Instant.parse("2026-12-31T18:59:59Z"))
        val after = PakistanPrayers.pakistanTime(Instant.parse("2026-12-31T19:00:00Z"))
        assertEquals("2026-12-31T23:59:59", before.toString())
        assertEquals("2027-01-01T00:00", after.toString())
    }

    @Test fun sunriseIsNeverShownAsTheNextPrayer() {
        val dawn = lahore.times.getValue(Event.FAJR)
        assertEquals(Event.FAJR, lahore.next(dawn.minusSeconds(1)))
        assertEquals(Event.DHUHR, lahore.next(dawn))
        assertEquals(Event.DHUHR, lahore.next(lahore.times.getValue(Event.SUNRISE)))
    }

    @Test fun nightBoundarySwitchesToTomorrow() {
        val night = lahore.times.getValue(Event.ISHA)
        assertEquals(Event.ISHA, lahore.next(night.minusSeconds(1)))
        assertNull(lahore.next(night))
        assertNull(lahore.next(LocalTime.MAX))
        val newDay = PakistanPrayers.day(City.LAHORE, winter.plusDays(1), true)
        assertEquals(Event.FAJR, newDay.next(LocalTime.MIDNIGHT))
    }

    @Test fun localSeasonChangesDaylightAtEveryPreset() {
        for (city in City.entries) {
            val june = PakistanPrayers.day(city, summer, true)
            val december = PakistanPrayers.day(city, winter, true)
            assertTrue(june.times.getValue(Event.SUNRISE) < december.times.getValue(Event.SUNRISE))
            assertTrue(june.times.getValue(Event.MAGHRIB) > december.times.getValue(Event.MAGHRIB))
        }
    }

    @Test fun lahoreAndKarachiBearingsPointWestOfSouth() {
        assertEquals(260.4, PakistanPrayers.bearing(City.LAHORE), 0.2)
        assertEquals(268.0, PakistanPrayers.bearing(City.KARACHI), 0.5)
    }

    @Test fun travelAlongBearingReachesKaabaForEveryCity() {
        val lat = Math.toRadians(21.4225)
        val lon = Math.toRadians(39.8262)
        for (city in City.entries) {
            val a = Math.toRadians(city.latitude)
            val b = Math.toRadians(city.longitude)
            val bearing = PakistanPrayers.bearing(city)
            assertTrue(bearing in 0.0..<360.0)
            val course = Math.toRadians(bearing)
            val distance = acos(sin(a) * sin(lat) + cos(a) * cos(lat) * cos(b - lon))
            val endLat = asin(sin(a) * cos(distance) + cos(a) * sin(distance) * cos(course))
            val endLon = b + atan2(sin(course) * sin(distance) * cos(a), cos(distance) - sin(a) * sin(endLat))
            assertEquals(lat, endLat, 1e-9)
            assertEquals(lon, endLon, 1e-9)
        }
    }

    @Test fun equinoxWrapDoesNotJumpADay() {
        for (city in City.entries) {
            val noons = (16..25).map {
                PakistanPrayers.day(city, LocalDate.of(2026, 3, it), true).times.getValue(Event.DHUHR)
            }
            assertTrue(noons.zipWithNext().all { (a, b) -> abs(ChronoUnit.MINUTES.between(a, b)) <= 1 })
        }
    }
}

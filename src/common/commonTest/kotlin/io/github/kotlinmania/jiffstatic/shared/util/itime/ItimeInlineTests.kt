// port-lint: tests shared/util/itime.rs
package io.github.kotlinmania.jiffstatic.shared.util.itime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ItimeInlineTests {
    @Test
    fun roundtripEpochdayDate() {
        for (y in -9999..9999) {
            val year = y.toShort()
            for (m in 1..12) {
                val month = m.toByte()
                val maxDay = daysInMonth(year, month).toInt()
                for (d in 1..maxDay) {
                    val date = IDate(year = year, month = month, day = d.toByte())
                    val epochDay = date.toEpochDay()
                    val dateRoundtrip = epochDay.toDate()
                    assertEquals(date, dateRoundtrip)
                }
            }
        }
    }

    @Test
    fun roundtripSecondTime() {
        for (sec in 0..86_399) {
            val second = ITimeSecond(second = sec)
            val time = second.toTime()
            val secondRoundtrip = time.toSecond()
            assertEquals(second, secondRoundtrip)
        }
    }

    @Test
    fun roundtripNanosecondTime() {
        val subsecSamples = intArrayOf(0, 250_000_000, 500_000_000, 750_000_000, 900_000_000)
        for (second in 0..86_399) {
            for (subsec in subsecSamples) {
                val nanosecond = ITimeNanosecond(nanosecond = second * 1_000_000_000L + subsec.toLong())
                val time = nanosecond.toTime()
                val nanosecondRoundtrip = time.toNanosecond()
                assertEquals(nanosecond, nanosecondRoundtrip)
            }
        }
    }

    @Test
    fun nthWeekday() {
        val d1 = IDate(year = 2017, month = 3, day = 1)
        val wday = IWeekday.fromSundayZeroOffset(5)
        val d2 = d1.nthWeekdayOfMonth(2, wday).unwrap()
        assertEquals(IDate(year = 2017, month = 3, day = 10), d2)

        val d1b = IDate(year = 2024, month = 3, day = 1)
        val wdayB = IWeekday.fromSundayZeroOffset(4)
        val d2b = d1b.nthWeekdayOfMonth(-1, wdayB).unwrap()
        assertEquals(IDate(year = 2024, month = 3, day = 28), d2b)

        val d1c = IDate(year = 2024, month = 3, day = 25)
        val wdayC = IWeekday.fromSundayZeroOffset(1)
        assertTrue(d1c.nthWeekdayOfMonth(5, wdayC).isErr)
        assertTrue(d1c.nthWeekdayOfMonth(-5, wdayC).isErr)
    }

    @Test
    fun weekday() {
        val wday1 = IWeekday.fromSundayZeroOffset(0)
        assertEquals(7.toByte(), wday1.toMondayOneOffset())

        val wday2 = IWeekday.fromMondayOneOffset(7)
        assertEquals(0.toByte(), wday2.toSundayZeroOffset())

        val wday3 = IWeekday.fromSundayOneOffset(1)
        assertEquals(6.toByte(), wday3.toMondayZeroOffset())

        val wday4 = IWeekday.fromMondayZeroOffset(6)
        assertEquals(1.toByte(), wday4.toSundayOneOffset())
    }

    @Test
    fun weekdaySince() {
        val wday1 = IWeekday.fromSundayZeroOffset(0)
        val wday2 = IWeekday.fromSundayZeroOffset(6)
        assertEquals(6.toByte(), wday2.since(wday1))
        assertEquals(1.toByte(), wday1.since(wday2))
    }

    @Test
    fun leapYear() {
        assertFalse(isLeapYear(1900))
        assertTrue(isLeapYear(2000))
        assertFalse(isLeapYear(2001))
        assertFalse(isLeapYear(2002))
        assertFalse(isLeapYear(2003))
        assertTrue(isLeapYear(2004))
    }

    @Test
    fun numberOfDaysInMonth() {
        assertEquals(31.toByte(), daysInMonth(2024, 1))
        assertEquals(29.toByte(), daysInMonth(2024, 2))
        assertEquals(31.toByte(), daysInMonth(2024, 3))
        assertEquals(30.toByte(), daysInMonth(2024, 4))
        assertEquals(31.toByte(), daysInMonth(2024, 5))
        assertEquals(30.toByte(), daysInMonth(2024, 6))
        assertEquals(31.toByte(), daysInMonth(2024, 7))
        assertEquals(31.toByte(), daysInMonth(2024, 8))
        assertEquals(30.toByte(), daysInMonth(2024, 9))
        assertEquals(31.toByte(), daysInMonth(2024, 10))
        assertEquals(30.toByte(), daysInMonth(2024, 11))
        assertEquals(31.toByte(), daysInMonth(2024, 12))

        assertEquals(31.toByte(), daysInMonth(2025, 1))
        assertEquals(28.toByte(), daysInMonth(2025, 2))
        assertEquals(31.toByte(), daysInMonth(2025, 3))
        assertEquals(30.toByte(), daysInMonth(2025, 4))
        assertEquals(31.toByte(), daysInMonth(2025, 5))
        assertEquals(30.toByte(), daysInMonth(2025, 6))
        assertEquals(31.toByte(), daysInMonth(2025, 7))
        assertEquals(31.toByte(), daysInMonth(2025, 8))
        assertEquals(30.toByte(), daysInMonth(2025, 9))
        assertEquals(31.toByte(), daysInMonth(2025, 10))
        assertEquals(30.toByte(), daysInMonth(2025, 11))
        assertEquals(31.toByte(), daysInMonth(2025, 12))

        assertEquals(28.toByte(), daysInMonth(1900, 2))
        assertEquals(29.toByte(), daysInMonth(2000, 2))
    }
}

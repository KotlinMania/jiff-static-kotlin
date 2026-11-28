// port-lint: tests shared/posix.rs
package io.github.kotlinmania.jiffstatic.shared.posix

import io.github.kotlinmania.jiffstatic.shared.PosixDay
import io.github.kotlinmania.jiffstatic.shared.PosixDayTime
import io.github.kotlinmania.jiffstatic.shared.PosixDst
import io.github.kotlinmania.jiffstatic.shared.PosixOffset
import io.github.kotlinmania.jiffstatic.shared.PosixRule
import io.github.kotlinmania.jiffstatic.shared.PosixTime
import io.github.kotlinmania.jiffstatic.shared.PosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.Abbreviation
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.abbreviationFrom
import io.github.kotlinmania.jiffstatic.shared.util.itime.IDate
import io.github.kotlinmania.jiffstatic.shared.util.itime.IOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun posixTimeZone(input: String): PosixTimeZone<Abbreviation> {
    val tz = parsePosixTimeZone(input).unwrap()
    val reparsed = parsePosixTimeZone(tz.toString()).unwrap()
    assertEquals(tz, reparsed)
    assertEquals(tz.toString(), reparsed.toString())
    return tz
}

private fun parser(s: String): Parser = Parser(s)

private fun date(year: Int, month: Int, day: Int): IDate =
    IDate(year = year.toShort(), month = month.toByte(), day = day.toByte())

class PosixInlineTests {
    @Test
    fun parse() {
        val p = parser("NZST-12NZDT,J60,J300")
        assertEquals(
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("NZST"),
                stdOffset = PosixOffset(second = 12 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("NZDT"),
                        offset = PosixOffset(second = 13 * 60 * 60),
                        rule =
                            PosixRule(
                                start =
                                    PosixDayTime(
                                        date = PosixDay.JulianOne(60),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                                end =
                                    PosixDayTime(
                                        date = PosixDay.JulianOne(300),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                            ),
                    ),
            ),
            p.parse().unwrap(),
        )

        val p2 = Parser("NZST-12NZDT,J60,J300WAT")
        assertTrue(p2.parse().isErr)
    }

    @Test
    fun parsePosixTimeZone() {
        val expectedWeekday =
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("NZST"),
                stdOffset = PosixOffset(second = 12 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("NZDT"),
                        offset = PosixOffset(second = 13 * 60 * 60),
                        rule =
                            PosixRule(
                                start =
                                    PosixDayTime(
                                        date = PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 0),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                                end =
                                    PosixDayTime(
                                        date = PosixDay.WeekdayOfMonth(month = 4, week = 1, weekday = 0),
                                        time = PosixTime(second = 3 * 60 * 60),
                                    ),
                            ),
                    ),
            )
        assertEquals(expectedWeekday, Parser("NZST-12NZDT,M9.5.0,M4.1.0/3").parsePosixTimeZone().unwrap())
        assertEquals(expectedWeekday, Parser("NZST-12NZDT,M9.5.0,M4.1.0/3WAT").parsePosixTimeZone().unwrap())

        val expectedJulian =
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("NZST"),
                stdOffset = PosixOffset(second = 12 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("NZDT"),
                        offset = PosixOffset(second = 13 * 60 * 60),
                        rule =
                            PosixRule(
                                start =
                                    PosixDayTime(
                                        date = PosixDay.JulianOne(60),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                                end =
                                    PosixDayTime(
                                        date = PosixDay.JulianOne(300),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                            ),
                    ),
            )
        assertEquals(expectedJulian, Parser("NZST-12NZDT,J60,J300").parsePosixTimeZone().unwrap())
        assertEquals(expectedJulian, Parser("NZST-12NZDT,J60,J300WAT").parsePosixTimeZone().unwrap())
    }

    @Test
    fun parsePosixDst() {
        val std12 = PosixOffset(second = 12 * 60 * 60)
        assertEquals(
            PosixDst(
                abbrev = abbreviationFrom("NZDT"),
                offset = PosixOffset(second = 13 * 60 * 60),
                rule =
                    PosixRule(
                        start =
                            PosixDayTime(
                                date = PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 0),
                                time = PosixTime(second = 2 * 60 * 60),
                            ),
                        end =
                            PosixDayTime(
                                date = PosixDay.WeekdayOfMonth(month = 4, week = 1, weekday = 0),
                                time = PosixTime(second = 3 * 60 * 60),
                            ),
                    ),
            ),
            Parser("NZDT,M9.5.0,M4.1.0/3").parsePosixDst(std12).unwrap(),
        )

        val julianRule =
            PosixRule(
                start = PosixDayTime(date = PosixDay.JulianOne(60), time = PosixTime(second = 2 * 60 * 60)),
                end = PosixDayTime(date = PosixDay.JulianOne(300), time = PosixTime(second = 2 * 60 * 60)),
            )
        assertEquals(
            PosixDst(abbrev = abbreviationFrom("NZDT"), offset = PosixOffset(second = 13 * 60 * 60), rule = julianRule),
            Parser("NZDT,J60,J300").parsePosixDst(std12).unwrap(),
        )
        assertEquals(
            PosixDst(abbrev = abbreviationFrom("NZDT"), offset = PosixOffset(second = 7 * 60 * 60), rule = julianRule),
            Parser("NZDT-7,J60,J300").parsePosixDst(std12).unwrap(),
        )
        assertEquals(
            PosixDst(abbrev = abbreviationFrom("NZDT"), offset = PosixOffset(second = -7 * 60 * 60), rule = julianRule),
            Parser("NZDT+7,J60,J300").parsePosixDst(std12).unwrap(),
        )
        assertEquals(
            PosixDst(abbrev = abbreviationFrom("NZDT"), offset = PosixOffset(second = -7 * 60 * 60), rule = julianRule),
            Parser("NZDT7,J60,J300").parsePosixDst(std12).unwrap(),
        )

        assertTrue(Parser("NZDT7,").parsePosixDst(std12).isErr)
        assertTrue(Parser("NZDT7!").parsePosixDst(std12).isErr)
    }

    @Test
    fun parseAbbreviation() {
        assertEquals("ABC", Parser("ABC").parseAbbreviation().unwrap().asStr())
        assertEquals("ABC", Parser("<ABC>").parseAbbreviation().unwrap().asStr())
        assertEquals("+09", Parser("<+09>").parseAbbreviation().unwrap().asStr())
        assertTrue(Parser("+09").parseAbbreviation().isErr)
    }

    @Test
    fun parseUnquotedAbbreviation() {
        assertEquals("ABC", Parser("ABC").parseUnquotedAbbreviation().unwrap().asStr())
        assertEquals("ABCXYZ", Parser("ABCXYZ").parseUnquotedAbbreviation().unwrap().asStr())
        assertEquals("ABC", Parser("ABC123").parseUnquotedAbbreviation().unwrap().asStr())

        val tz30 = "a".repeat(30)
        assertEquals(tz30, Parser(tz30).parseUnquotedAbbreviation().unwrap().asStr())

        assertTrue(Parser("a").parseUnquotedAbbreviation().isErr)
        assertTrue(Parser("ab").parseUnquotedAbbreviation().isErr)
        assertTrue(Parser("ab1").parseUnquotedAbbreviation().isErr)
        assertTrue(Parser("a".repeat(31)).parseUnquotedAbbreviation().isErr)

        val invalidUtf8 =
            byteArrayOf(
                'a'.code.toByte(),
                'b'.code.toByte(),
                0xFF.toByte(),
                'c'.code.toByte(),
                'd'.code.toByte(),
            )
        assertTrue(Parser(invalidUtf8).parseUnquotedAbbreviation().isErr)
    }

    @Test
    fun parseQuotedAbbreviation() {
        assertEquals("ABC", Parser("ABC>").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("ABCXYZ", Parser("ABCXYZ>").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("ABC", Parser("ABC>123").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("ABC123", Parser("ABC123>").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("ab1", Parser("ab1>").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("+09", Parser("+09>").parseQuotedAbbreviation().unwrap().asStr())
        assertEquals("-09", Parser("-09>").parseQuotedAbbreviation().unwrap().asStr())

        val tz30 = "a".repeat(30) + ">"
        assertEquals(tz30.removeSuffix(">"), Parser(tz30).parseQuotedAbbreviation().unwrap().asStr())

        assertTrue(Parser("a>").parseQuotedAbbreviation().isErr)
        assertTrue(Parser("ab>").parseQuotedAbbreviation().isErr)
        assertTrue(Parser("a".repeat(31) + ">").parseQuotedAbbreviation().isErr)

        val invalidUtf8 =
            byteArrayOf(
                'a'.code.toByte(),
                'b'.code.toByte(),
                0xFF.toByte(),
                'c'.code.toByte(),
                'd'.code.toByte(),
                '>'.code.toByte(),
            )
        assertTrue(Parser(invalidUtf8).parseQuotedAbbreviation().isErr)
        assertTrue(Parser("ABC").parseQuotedAbbreviation().isErr)
        assertTrue(Parser("ABC!>").parseQuotedAbbreviation().isErr)
    }

    @Test
    fun parsePosixOffset() {
        assertEquals(-5 * 60 * 60, Parser("5").parsePosixOffset().unwrap().second)
        assertEquals(-5 * 60 * 60, Parser("+5").parsePosixOffset().unwrap().second)
        assertEquals(5 * 60 * 60, Parser("-5").parsePosixOffset().unwrap().second)
        assertEquals(12 * 60 * 60 + 34 * 60 + 56, Parser("-12:34:56").parsePosixOffset().unwrap().second)

        assertTrue(Parser("a").parsePosixOffset().isErr)
        assertTrue(Parser("-").parsePosixOffset().isErr)
        assertTrue(Parser("+").parsePosixOffset().isErr)
        assertTrue(Parser("-a").parsePosixOffset().isErr)
        assertTrue(Parser("+a").parsePosixOffset().isErr)
        assertTrue(Parser("-25").parsePosixOffset().isErr)
        assertTrue(Parser("+25").parsePosixOffset().isErr)

        assertTrue(Parser("25", ianav3plus = true).parsePosixOffset().isErr)
        assertTrue(Parser("+25", ianav3plus = true).parsePosixOffset().isErr)
        assertTrue(Parser("-25", ianav3plus = true).parsePosixOffset().isErr)
    }

    @Test
    fun parseRule() {
        assertEquals(
            PosixRule(
                start =
                    PosixDayTime(
                        date = PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 0),
                        time = PosixTime(second = 2 * 60 * 60),
                    ),
                end =
                    PosixDayTime(
                        date = PosixDay.WeekdayOfMonth(month = 4, week = 1, weekday = 0),
                        time = PosixTime(second = 3 * 60 * 60),
                    ),
            ),
            Parser("M9.5.0,M4.1.0/3").parseRule().unwrap(),
        )

        assertTrue(Parser("M9.5.0").parseRule().isErr)
        assertTrue(Parser(",M9.5.0,M4.1.0/3").parseRule().isErr)
        assertTrue(Parser("M9.5.0/").parseRule().isErr)
        assertTrue(Parser("M9.5.0,M4.1.0/").parseRule().isErr)
    }

    @Test
    fun parsePosixDatetime() {
        assertEquals(
            PosixDayTime(date = PosixDay.JulianOne(1), time = PosixTime(second = 2 * 60 * 60)),
            Parser("J1").parsePosixDatetime().unwrap(),
        )
        assertEquals(
            PosixDayTime(date = PosixDay.JulianOne(1), time = PosixTime(second = 3 * 60 * 60)),
            Parser("J1/3").parsePosixDatetime().unwrap(),
        )
        assertEquals(
            PosixDayTime(
                date = PosixDay.WeekdayOfMonth(month = 4, week = 1, weekday = 0),
                time = PosixTime(second = 3 * 60 * 60),
            ),
            Parser("M4.1.0/3").parsePosixDatetime().unwrap(),
        )
        assertEquals(
            PosixDayTime(
                date = PosixDay.JulianZero(1),
                time = PosixTime(second = 3 * 60 * 60 + 45 * 60 + 5),
            ),
            Parser("1/3:45:05").parsePosixDatetime().unwrap(),
        )

        assertTrue(Parser("a").parsePosixDatetime().isErr)
        assertTrue(Parser("J1/").parsePosixDatetime().isErr)
        assertTrue(Parser("1/").parsePosixDatetime().isErr)
        assertTrue(Parser("M4.1.0/").parsePosixDatetime().isErr)
    }

    @Test
    fun parsePosixDate() {
        assertEquals(PosixDay.JulianOne(1), Parser("J1").parsePosixDate().unwrap())
        assertEquals(PosixDay.JulianOne(365), Parser("J365").parsePosixDate().unwrap())

        assertEquals(PosixDay.JulianZero(0), Parser("0").parsePosixDate().unwrap())
        assertEquals(PosixDay.JulianZero(1), Parser("1").parsePosixDate().unwrap())
        assertEquals(PosixDay.JulianZero(365), Parser("365").parsePosixDate().unwrap())

        assertEquals(
            PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 0),
            Parser("M9.5.0").parsePosixDate().unwrap(),
        )
        assertEquals(
            PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 6),
            Parser("M9.5.6").parsePosixDate().unwrap(),
        )
        assertEquals(
            PosixDay.WeekdayOfMonth(month = 9, week = 5, weekday = 6),
            Parser("M09.5.6").parsePosixDate().unwrap(),
        )
        assertEquals(
            PosixDay.WeekdayOfMonth(month = 12, week = 1, weekday = 1),
            Parser("M12.1.1").parsePosixDate().unwrap(),
        )

        assertTrue(Parser("a").parsePosixDate().isErr)
        assertTrue(Parser("j").parsePosixDate().isErr)
        assertTrue(Parser("m").parsePosixDate().isErr)
        assertTrue(Parser("n").parsePosixDate().isErr)
        assertTrue(Parser("J366").parsePosixDate().isErr)
        assertTrue(Parser("366").parsePosixDate().isErr)
    }

    @Test
    fun parsePosixJulianDayNoLeap() {
        assertEquals(1.toShort(), Parser("1").parsePosixJulianDayNoLeap().unwrap())
        assertEquals(1.toShort(), Parser("001").parsePosixJulianDayNoLeap().unwrap())
        assertEquals(365.toShort(), Parser("365").parsePosixJulianDayNoLeap().unwrap())
        assertEquals(365.toShort(), Parser("3655").parsePosixJulianDayNoLeap().unwrap())
        assertTrue(Parser("0").parsePosixJulianDayNoLeap().isErr)
        assertTrue(Parser("366").parsePosixJulianDayNoLeap().isErr)
    }

    @Test
    fun parsePosixJulianDayWithLeap() {
        assertEquals(0.toShort(), Parser("0").parsePosixJulianDayWithLeap().unwrap())
        assertEquals(1.toShort(), Parser("1").parsePosixJulianDayWithLeap().unwrap())
        assertEquals(1.toShort(), Parser("001").parsePosixJulianDayWithLeap().unwrap())
        assertEquals(365.toShort(), Parser("365").parsePosixJulianDayWithLeap().unwrap())
        assertEquals(365.toShort(), Parser("3655").parsePosixJulianDayWithLeap().unwrap())
        assertTrue(Parser("366").parsePosixJulianDayWithLeap().isErr)
    }

    @Test
    fun parseWeekdayOfMonth() {
        assertEquals(WeekdayOfMonthSpec(9, 5, 0), Parser("9.5.0").parseWeekdayOfMonth().unwrap())
        assertEquals(WeekdayOfMonthSpec(9, 1, 6), Parser("9.1.6").parseWeekdayOfMonth().unwrap())
        assertEquals(WeekdayOfMonthSpec(9, 1, 6), Parser("09.1.6").parseWeekdayOfMonth().unwrap())

        assertTrue(Parser("9").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.5").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.5.").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("0.5.0").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("13.5.0").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.0.0").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.6.0").parseWeekdayOfMonth().isErr)
        assertTrue(Parser("9.5.7").parseWeekdayOfMonth().isErr)
    }

    @Test
    fun parsePosixTime() {
        assertEquals(5 * 60 * 60, Parser("5").parsePosixTime().unwrap().second)
        assertEquals(22 * 60 * 60, Parser("22").parsePosixTime().unwrap().second)
        assertEquals(2 * 60 * 60, Parser("02").parsePosixTime().unwrap().second)
        assertEquals(5 * 60 * 60 + 45 * 60, Parser("5:45").parsePosixTime().unwrap().second)
        assertEquals(5 * 60 * 60 + 45 * 60 + 12, Parser("5:45:12").parsePosixTime().unwrap().second)
        assertEquals(5 * 60 * 60 + 45 * 60 + 12, Parser("5:45:129").parsePosixTime().unwrap().second)
        assertEquals(5 * 60 * 60 + 45 * 60 + 12, Parser("5:45:12:").parsePosixTime().unwrap().second)
        assertEquals(
            5 * 60 * 60 + 45 * 60 + 12,
            Parser("+5:45:12", ianav3plus = true).parsePosixTime().unwrap().second,
        )
        assertEquals(
            -(5 * 60 * 60 + 45 * 60 + 12),
            Parser("-5:45:12", ianav3plus = true).parsePosixTime().unwrap().second,
        )
        assertEquals(
            -(167 * 60 * 60 + 45 * 60 + 12),
            Parser("-167:45:12", ianav3plus = true).parsePosixTime().unwrap().second,
        )

        assertTrue(Parser("25").parsePosixTime().isErr)
        assertTrue(Parser("12:2").parsePosixTime().isErr)
        assertTrue(Parser("12:").parsePosixTime().isErr)
        assertTrue(Parser("12:23:5").parsePosixTime().isErr)
        assertTrue(Parser("12:23:").parsePosixTime().isErr)
        assertTrue(Parser("168", ianav3plus = true).parsePosixTime().isErr)
        assertTrue(Parser("-168", ianav3plus = true).parsePosixTime().isErr)
        assertTrue(Parser("+168", ianav3plus = true).parsePosixTime().isErr)
    }

    @Test
    fun parseMonth() {
        assertEquals(1.toByte(), Parser("1").parseMonth().unwrap())
        assertEquals(1.toByte(), Parser("01").parseMonth().unwrap())
        assertEquals(12.toByte(), Parser("12").parseMonth().unwrap())

        assertTrue(Parser("0").parseMonth().isErr)
        assertTrue(Parser("00").parseMonth().isErr)
        assertTrue(Parser("001").parseMonth().isErr)
        assertTrue(Parser("13").parseMonth().isErr)
    }

    @Test
    fun parseWeek() {
        assertEquals(1.toByte(), Parser("1").parseWeek().unwrap())
        assertEquals(5.toByte(), Parser("5").parseWeek().unwrap())
        assertEquals(5.toByte(), Parser("55").parseWeek().unwrap())

        assertTrue(Parser("0").parseWeek().isErr)
        assertTrue(Parser("6").parseWeek().isErr)
        assertTrue(Parser("00").parseWeek().isErr)
        assertTrue(Parser("01").parseWeek().isErr)
        assertTrue(Parser("05").parseWeek().isErr)
    }

    @Test
    fun parseWeekday() {
        assertEquals(0.toByte(), Parser("0").parseWeekday().unwrap())
        assertEquals(1.toByte(), Parser("1").parseWeekday().unwrap())
        assertEquals(6.toByte(), Parser("6").parseWeekday().unwrap())
        assertEquals(0.toByte(), Parser("00").parseWeekday().unwrap())
        assertEquals(0.toByte(), Parser("06").parseWeekday().unwrap())
        assertEquals(6.toByte(), Parser("60").parseWeekday().unwrap())

        assertTrue(Parser("7").parseWeekday().isErr)
    }

    @Test
    fun parseHourPosix() {
        assertEquals(5.toByte(), Parser("5").parseHourPosix().unwrap())
        assertEquals(0.toByte(), Parser("0").parseHourPosix().unwrap())
        assertEquals(0.toByte(), Parser("00").parseHourPosix().unwrap())
        assertEquals(24.toByte(), Parser("24").parseHourPosix().unwrap())
        assertEquals(10.toByte(), Parser("100").parseHourPosix().unwrap())

        assertTrue(Parser("25").parseHourPosix().isErr)
        assertTrue(Parser("99").parseHourPosix().isErr)
    }

    @Test
    fun parseHourIanav3plus() {
        fun newParser(input: String): Parser = Parser(input, ianav3plus = true)

        assertEquals(5.toShort(), newParser("5").parseHourIanav3plus().unwrap())
        assertEquals(0.toShort(), newParser("0").parseHourIanav3plus().unwrap())
        assertEquals(0.toShort(), newParser("00").parseHourIanav3plus().unwrap())
        assertEquals(0.toShort(), newParser("000").parseHourIanav3plus().unwrap())
        assertEquals(24.toShort(), newParser("24").parseHourIanav3plus().unwrap())
        assertEquals(100.toShort(), newParser("100").parseHourIanav3plus().unwrap())
        assertEquals(100.toShort(), newParser("1000").parseHourIanav3plus().unwrap())
        assertEquals(167.toShort(), newParser("167").parseHourIanav3plus().unwrap())

        assertTrue(newParser("168").parseHourIanav3plus().isErr)
        assertTrue(newParser("999").parseHourIanav3plus().isErr)
    }

    @Test
    fun parseMinute() {
        assertEquals(0.toByte(), Parser("00").parseMinute().unwrap())
        assertEquals(24.toByte(), Parser("24").parseMinute().unwrap())
        assertEquals(59.toByte(), Parser("59").parseMinute().unwrap())
        assertEquals(59.toByte(), Parser("599").parseMinute().unwrap())

        assertTrue(Parser("0").parseMinute().isErr)
        assertTrue(Parser("1").parseMinute().isErr)
        assertTrue(Parser("9").parseMinute().isErr)
        assertTrue(Parser("60").parseMinute().isErr)
    }

    @Test
    fun parseSecond() {
        assertEquals(0.toByte(), Parser("00").parseSecond().unwrap())
        assertEquals(24.toByte(), Parser("24").parseSecond().unwrap())
        assertEquals(59.toByte(), Parser("59").parseSecond().unwrap())
        assertEquals(59.toByte(), Parser("599").parseSecond().unwrap())

        assertTrue(Parser("0").parseSecond().isErr)
        assertTrue(Parser("1").parseSecond().isErr)
        assertTrue(Parser("9").parseSecond().isErr)
        assertTrue(Parser("60").parseSecond().isErr)
    }

    @Test
    fun parseNumberWithExactlyNDigits() {
        assertEquals(1, Parser("1").parseNumberWithExactlyNDigits(1).unwrap())
        assertEquals(12, Parser("12").parseNumberWithExactlyNDigits(2).unwrap())
        assertEquals(12, Parser("123").parseNumberWithExactlyNDigits(2).unwrap())

        assertTrue(Parser("").parseNumberWithExactlyNDigits(1).isErr)
        assertTrue(Parser("1").parseNumberWithExactlyNDigits(2).isErr)
        assertTrue(Parser("12").parseNumberWithExactlyNDigits(3).isErr)
    }

    @Test
    fun parseNumberWithUptoNDigits() {
        assertEquals(1, Parser("1").parseNumberWithUptoNDigits(1).unwrap())
        assertEquals(1, Parser("1").parseNumberWithUptoNDigits(2).unwrap())
        assertEquals(12, Parser("12").parseNumberWithUptoNDigits(2).unwrap())
        assertEquals(12, Parser("12").parseNumberWithUptoNDigits(3).unwrap())
        assertEquals(12, Parser("123").parseNumberWithUptoNDigits(2).unwrap())

        assertTrue(Parser("").parseNumberWithUptoNDigits(1).isErr)
        assertTrue(Parser("a").parseNumberWithUptoNDigits(1).isErr)
    }

    @Test
    fun toDstCivilDatetimeUtcRange() {
        val tz = posixTimeZone("WART4WARST,J1/-3,J365/20")
        assertEquals(
            DstInfo(
                dst = checkNotNull(tz.dst),
                start = date(2024, 1, 1).at(1, 0, 0, 0),
                end = date(2024, 12, 31).at(23, 0, 0, 0),
            ),
            tz.dstInfoUtc(2024),
        )

        val tz2 = posixTimeZone("WART4WARST,J1/-4,J365/21")
        assertEquals(
            DstInfo(
                dst = checkNotNull(tz2.dst),
                start = date(2024, 1, 1).at(0, 0, 0, 0),
                end = date(2024, 12, 31).at(23, 59, 59, 999_999_999),
            ),
            tz2.dstInfoUtc(2024),
        )

        val tz3 = posixTimeZone("EST5EDT,M3.2.0,M11.1.0")
        assertEquals(
            DstInfo(
                dst = checkNotNull(tz3.dst),
                start = date(2024, 3, 10).at(7, 0, 0, 0),
                end = date(2024, 11, 3).at(6, 0, 0, 0),
            ),
            tz3.dstInfoUtc(2024),
        )
    }

    @Test
    fun reasonable() {
        assertTrue(parsePosixTimeZone("EST5").isOk)
        assertTrue(parsePosixTimeZone("EST5EDT").isErr)
        assertTrue(parsePosixTimeZone("EST5EDT,J1,J365").isOk)

        val tz = posixTimeZone("EST24EDT,J1,J365")
        assertEquals(
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("EST"),
                stdOffset = PosixOffset(second = -24 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("EDT"),
                        offset = PosixOffset(second = -23 * 60 * 60),
                        rule =
                            PosixRule(
                                start = PosixDayTime(date = PosixDay.JulianOne(1), time = PosixTime.DEFAULT),
                                end = PosixDayTime(date = PosixDay.JulianOne(365), time = PosixTime.DEFAULT),
                            ),
                    ),
            ),
            tz,
        )

        val tz2 = posixTimeZone("EST-24EDT,J1,J365")
        assertEquals(
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("EST"),
                stdOffset = PosixOffset(second = 24 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("EDT"),
                        offset = PosixOffset(second = 25 * 60 * 60),
                        rule =
                            PosixRule(
                                start = PosixDayTime(date = PosixDay.JulianOne(1), time = PosixTime.DEFAULT),
                                end = PosixDayTime(date = PosixDay.JulianOne(365), time = PosixTime.DEFAULT),
                            ),
                    ),
            ),
            tz2,
        )
    }

    @Test
    fun posixDateTimeSpecToDatetime() {
        fun toDatetime(daytime: PosixDayTime, year: Int) = daytime.toDatetime(year.toShort(), IOffset.UTC)

        val tz = posixTimeZone("EST5EDT,J1,J365/5:12:34")
        assertEquals(date(2023, 1, 1).at(2, 0, 0, 0), toDatetime(tz.rule().start, 2023))
        assertEquals(date(2023, 12, 31).at(5, 12, 34, 0), toDatetime(tz.rule().end, 2023))

        val tz2 = posixTimeZone("EST+5EDT,M3.2.0/2,M11.1.0/2")
        assertEquals(date(2024, 3, 10).at(2, 0, 0, 0), toDatetime(tz2.rule().start, 2024))
        assertEquals(date(2024, 11, 3).at(2, 0, 0, 0), toDatetime(tz2.rule().end, 2024))

        val tz3 = posixTimeZone("EST+5EDT,M1.1.1,M12.5.2")
        assertEquals(date(2024, 1, 1).at(2, 0, 0, 0), toDatetime(tz3.rule().start, 2024))
        assertEquals(date(2024, 12, 31).at(2, 0, 0, 0), toDatetime(tz3.rule().end, 2024))

        val tz4 = posixTimeZone("EST5EDT,0/0,J365/25")
        assertEquals(date(2024, 1, 1).at(0, 0, 0, 0), toDatetime(tz4.rule().start, 2024))
        assertEquals(date(2024, 12, 31).at(23, 59, 59, 999_999_999), toDatetime(tz4.rule().end, 2024))

        val tz5 = posixTimeZone("XXX3EDT4,0/0,J365/23")
        assertEquals(date(2024, 1, 1).at(0, 0, 0, 0), toDatetime(tz5.rule().start, 2024))
        assertEquals(date(2024, 12, 31).at(23, 0, 0, 0), toDatetime(tz5.rule().end, 2024))

        val tz6 = posixTimeZone("XXX3EDT4,0/0,365")
        assertEquals(date(2023, 12, 31).at(23, 59, 59, 999_999_999), toDatetime(tz6.rule().end, 2023))
        assertEquals(date(2024, 12, 31).at(2, 0, 0, 0), toDatetime(tz6.rule().end, 2024))

        val tz7 = posixTimeZone("XXX3EDT4,J1/-167:59:59,J365/167:59:59")
        assertEquals(date(2024, 1, 1).at(0, 0, 0, 0), toDatetime(tz7.rule().start, 2024))
        assertEquals(date(2024, 12, 31).at(23, 59, 59, 999_999_999), toDatetime(tz7.rule().end, 2024))
    }

    @Test
    fun posixDateTimeSpecTime() {
        val tz = posixTimeZone("EST5EDT,J1,J365/5:12:34")
        assertEquals(PosixTime.DEFAULT, tz.rule().start.time)
        assertEquals(PosixTime(second = 5 * 60 * 60 + 12 * 60 + 34), tz.rule().end.time)
    }

    @Test
    fun posixDateSpecToDate() {
        val tz = posixTimeZone("EST+5EDT,M3.2.0/2,M11.1.0/2")
        assertEquals(
            date(2023, 3, 12),
            tz
                .rule()
                .start.date
                .toDate(2023),
        )
        assertEquals(
            date(2023, 11, 5),
            tz
                .rule()
                .end.date
                .toDate(2023),
        )
        assertEquals(
            date(2024, 3, 10),
            tz
                .rule()
                .start.date
                .toDate(2024),
        )
        assertEquals(
            date(2024, 11, 3),
            tz
                .rule()
                .end.date
                .toDate(2024),
        )

        val tz2 = posixTimeZone("EST+5EDT,J60,J365")
        assertEquals(
            date(2023, 3, 1),
            tz2
                .rule()
                .start.date
                .toDate(2023),
        )
        assertEquals(
            date(2023, 12, 31),
            tz2
                .rule()
                .end.date
                .toDate(2023),
        )
        assertEquals(
            date(2024, 3, 1),
            tz2
                .rule()
                .start.date
                .toDate(2024),
        )
        assertEquals(
            date(2024, 12, 31),
            tz2
                .rule()
                .end.date
                .toDate(2024),
        )

        val tz3 = posixTimeZone("EST+5EDT,59,365")
        assertEquals(
            date(2023, 3, 1),
            tz3
                .rule()
                .start.date
                .toDate(2023),
        )
        assertNull(
            tz3
                .rule()
                .end.date
                .toDate(2023),
        )
        assertEquals(
            date(2024, 2, 29),
            tz3
                .rule()
                .start.date
                .toDate(2024),
        )
        assertEquals(
            date(2024, 12, 31),
            tz3
                .rule()
                .end.date
                .toDate(2024),
        )

        val tz4 = posixTimeZone("EST+5EDT,M1.1.1,M12.5.2")
        assertEquals(
            date(2024, 1, 1),
            tz4
                .rule()
                .start.date
                .toDate(2024),
        )
        assertEquals(
            date(2024, 12, 31),
            tz4
                .rule()
                .end.date
                .toDate(2024),
        )
    }

    @Test
    fun posixTimeSpecToCivilTime() {
        val tz = posixTimeZone("EST5EDT,J1,J365/5:12:34")
        assertEquals(
            2 * 60 * 60,
            checkNotNull(tz.dst)
                .rule.start.time.second,
        )
        assertEquals(
            5 * 60 * 60 + 12 * 60 + 34,
            checkNotNull(tz.dst)
                .rule.end.time.second,
        )

        val tz2 = posixTimeZone("EST5EDT,J1/23:59:59,J365/24:00:00")
        assertEquals(
            23 * 60 * 60 + 59 * 60 + 59,
            checkNotNull(tz2.dst)
                .rule.start.time.second,
        )
        assertEquals(
            24 * 60 * 60,
            checkNotNull(tz2.dst)
                .rule.end.time.second,
        )

        val tz3 = posixTimeZone("EST5EDT,J1/-1,J365/167:00:00")
        assertEquals(
            -1 * 60 * 60,
            checkNotNull(tz3.dst)
                .rule.start.time.second,
        )
        assertEquals(
            167 * 60 * 60,
            checkNotNull(tz3.dst)
                .rule.end.time.second,
        )
    }

    @Test
    fun parseIana() {
        val p = parsePosixTimeZone("CRAZY5SHORT,M12.5.0/50,0/2").unwrap()
        assertEquals(
            PosixTimeZone(
                stdAbbrev = abbreviationFrom("CRAZY"),
                stdOffset = PosixOffset(second = -5 * 60 * 60),
                dst =
                    PosixDst(
                        abbrev = abbreviationFrom("SHORT"),
                        offset = PosixOffset(second = -4 * 60 * 60),
                        rule =
                            PosixRule(
                                start =
                                    PosixDayTime(
                                        date = PosixDay.WeekdayOfMonth(month = 12, week = 5, weekday = 0),
                                        time = PosixTime(second = 50 * 60 * 60),
                                    ),
                                end =
                                    PosixDayTime(
                                        date = PosixDay.JulianZero(0),
                                        time = PosixTime(second = 2 * 60 * 60),
                                    ),
                            ),
                    ),
            ),
            p,
        )

        assertTrue(parsePosixTimeZone("America/New_York").isErr)
        assertTrue(parsePosixTimeZone(":America/New_York").isErr)
    }
}

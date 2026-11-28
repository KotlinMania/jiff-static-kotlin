// port-lint: source shared/posix.rs
package io.github.kotlinmania.jiffstatic.shared.posix

import io.github.kotlinmania.jiffstatic.shared.PosixDay
import io.github.kotlinmania.jiffstatic.shared.PosixDayTime
import io.github.kotlinmania.jiffstatic.shared.PosixDst
import io.github.kotlinmania.jiffstatic.shared.PosixOffset
import io.github.kotlinmania.jiffstatic.shared.PosixRule
import io.github.kotlinmania.jiffstatic.shared.PosixTime
import io.github.kotlinmania.jiffstatic.shared.PosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.ABBREVIATION_MAX
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.Abbreviation
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.abbreviationNew
import io.github.kotlinmania.jiffstatic.shared.util.error.Fallible
import io.github.kotlinmania.jiffstatic.shared.util.error.err
import io.github.kotlinmania.jiffstatic.shared.util.escape.debugQuoteString
import io.github.kotlinmania.jiffstatic.shared.util.itime.IAmbiguousOffset
import io.github.kotlinmania.jiffstatic.shared.util.itime.IDate
import io.github.kotlinmania.jiffstatic.shared.util.itime.IDateTime
import io.github.kotlinmania.jiffstatic.shared.util.itime.IOffset
import io.github.kotlinmania.jiffstatic.shared.util.itime.ITime
import io.github.kotlinmania.jiffstatic.shared.util.itime.ITimeSecond
import io.github.kotlinmania.jiffstatic.shared.util.itime.ITimestamp
import io.github.kotlinmania.jiffstatic.shared.util.itime.IWeekday
import io.github.kotlinmania.jiffstatic.shared.util.itime.divEuclid
import io.github.kotlinmania.jiffstatic.shared.util.itime.remEuclid
import io.github.kotlinmania.jiffstatic.shared.util.utf8.decodeUtf8Strict
import io.github.kotlinmania.jiffstatic.shared.util.escape.Byte as EscapeByte
import io.github.kotlinmania.jiffstatic.shared.util.escape.Bytes as EscapeBytes

internal data class PosixOffsetInfo(
    val offset: IOffset,
    val abbrev: String,
    val isDst: Boolean,
)

internal data class PosixTransition(
    val timestamp: ITimestamp,
    val offset: IOffset,
    val abbrev: String,
    val isDst: Boolean,
)

internal data class WeekdayOfMonthSpec(
    val month: Byte,
    val week: Byte,
    val weekday: Byte,
)

/**
 * Parses a POSIX `TZ` rule string with IANA v3+ extensions enabled.
 */
internal fun parsePosixTimeZone(
    bytes: ByteArray,
    offset: Int = 0,
    end: Int = bytes.size,
): Fallible<PosixTimeZone<Abbreviation>> {
    val parser = Parser(tz = bytes, baseOffset = offset, endOffset = end, ianav3plus = true)
    return parser.parse()
}

internal fun parsePosixTimeZone(input: String): Fallible<PosixTimeZone<Abbreviation>> =
    parsePosixTimeZone(input.encodeToByteArray())

/** Returns the appropriate time zone offset to use for [timestamp]. */
internal fun <ABBREV> PosixTimeZone<ABBREV>.toOffset(timestamp: ITimestamp): IOffset {
    val stdOff = stdOffset.toIoffset()
    if (dst == null) {
        return stdOff
    }
    val dt = timestamp.toDatetime(IOffset.UTC)
    val info = dstInfoUtc(dt.date.year)
    return if (info != null && info.inDst(dt)) {
        info.offset().toIoffset()
    } else {
        stdOff
    }
}

/**
 * Returns the offset, abbreviation, and DST indicator active at [timestamp].
 */
internal fun <ABBREV> PosixTimeZone<ABBREV>.toOffsetInfo(timestamp: ITimestamp): PosixOffsetInfo {
    val stdOff = stdOffset.toIoffset()
    if (dst == null) {
        return PosixOffsetInfo(stdOff, stdAbbrev.toString(), false)
    }
    val dt = timestamp.toDatetime(IOffset.UTC)
    val info = dstInfoUtc(dt.date.year)
    return if (info != null && info.inDst(dt)) {
        PosixOffsetInfo(info.offset().toIoffset(), info.dst.abbrev.toString(), true)
    } else {
        PosixOffsetInfo(stdOff, stdAbbrev.toString(), false)
    }
}

/**
 * Returns a possibly ambiguous offset for wall-clock [dt].
 */
internal fun <ABBREV> PosixTimeZone<ABBREV>.toAmbiguousKind(dt: IDateTime): IAmbiguousOffset {
    val year = dt.date.year
    val stdOff = stdOffset.toIoffset()
    val dstInfo = dstInfoWall(year) ?: return IAmbiguousOffset.Unambiguous(offset = stdOff)
    val dstOff = dstInfo.offset().toIoffset()
    val diff = dstOff.second - stdOff.second
    return if (diff == 0) {
        IAmbiguousOffset.Unambiguous(offset = stdOff)
    } else if (diff < 0) {
        if (dstInfo.inDst(dt)) {
            IAmbiguousOffset.Unambiguous(offset = dstOff)
        } else {
            val foldStart = dstInfo.start.saturatingAddSeconds(diff)
            val gapEnd = dstInfo.end.saturatingAddSeconds(saturatingNeg(diff))
            if (foldStart <= dt && dt < dstInfo.start) {
                IAmbiguousOffset.Fold(before = stdOff, after = dstOff)
            } else if (dstInfo.end <= dt && dt < gapEnd) {
                IAmbiguousOffset.Gap(before = dstOff, after = stdOff)
            } else {
                IAmbiguousOffset.Unambiguous(offset = stdOff)
            }
        }
    } else {
        if (!dstInfo.inDst(dt)) {
            IAmbiguousOffset.Unambiguous(offset = stdOff)
        } else {
            val gapEnd = dstInfo.start.saturatingAddSeconds(diff)
            val foldStart = dstInfo.end.saturatingAddSeconds(saturatingNeg(diff))
            if (dstInfo.start <= dt && dt < gapEnd) {
                IAmbiguousOffset.Gap(before = stdOff, after = dstOff)
            } else if (foldStart <= dt && dt < dstInfo.end) {
                IAmbiguousOffset.Fold(before = dstOff, after = stdOff)
            } else {
                IAmbiguousOffset.Unambiguous(offset = dstOff)
            }
        }
    }
}

/**
 * Returns the most recent transition strictly prior to [timestamp], or `null` if none exists.
 */
internal fun <ABBREV> PosixTimeZone<ABBREV>.previousTransition(timestamp: ITimestamp): PosixTransition? {
    val dt = timestamp.toDatetime(IOffset.UTC)
    var dstInfo = dstInfoUtc(dt.date.year) ?: return null
    val (earlier, later) = dstInfo.ordered()
    val prev: IDateTime =
        when {
            dt > later -> later
            dt > earlier -> earlier
            else -> {
                val prevYear = dt.date.prevYear().ok() ?: return null
                dstInfo = dstInfoUtc(prevYear) ?: return null
                dstInfo.ordered().second
            }
        }
    val ts = prev.toTimestampChecked(IOffset.UTC) ?: return null
    val tsDt = ts.toDatetime(IOffset.UTC)
    return if (dstInfo.inDst(tsDt)) {
        PosixTransition(ts, dstInfo.offset().toIoffset(), dstInfo.dst.abbrev.toString(), true)
    } else {
        PosixTransition(ts, stdOffset.toIoffset(), stdAbbrev.toString(), false)
    }
}

/**
 * Returns the soonest transition strictly after [timestamp], or `null` if none exists.
 */
internal fun <ABBREV> PosixTimeZone<ABBREV>.nextTransition(timestamp: ITimestamp): PosixTransition? {
    val dt = timestamp.toDatetime(IOffset.UTC)
    var dstInfo = dstInfoUtc(dt.date.year) ?: return null
    val (earlier, later) = dstInfo.ordered()
    val next: IDateTime =
        when {
            dt < earlier -> earlier
            dt < later -> later
            else -> {
                val nextYear = dt.date.nextYear().ok() ?: return null
                dstInfo = dstInfoUtc(nextYear) ?: return null
                dstInfo.ordered().first
            }
        }
    val ts = next.toTimestampChecked(IOffset.UTC) ?: return null
    val tsDt = ts.toDatetime(IOffset.UTC)
    return if (dstInfo.inDst(tsDt)) {
        PosixTransition(ts, dstInfo.offset().toIoffset(), dstInfo.dst.abbrev.toString(), true)
    } else {
        PosixTransition(ts, stdOffset.toIoffset(), stdAbbrev.toString(), false)
    }
}

internal fun <ABBREV> PosixTimeZone<ABBREV>.dstInfoUtc(year: Short): DstInfo<ABBREV>? {
    val dstVal = dst ?: return null
    val start = dstVal.rule.start.toDatetime(year, stdOffset.toIoffset())
    val end = dstVal.rule.end.toDatetime(year, dstVal.offset.toIoffset())
    return DstInfo(dst = dstVal, start = start, end = end)
}

internal fun <ABBREV> PosixTimeZone<ABBREV>.dstInfoWall(year: Short): DstInfo<ABBREV>? {
    val dstVal = dst ?: return null
    val start = dstVal.rule.start.toDatetime(year, IOffset.UTC)
    val end = dstVal.rule.end.toDatetime(year, IOffset.UTC)
    return DstInfo(dst = dstVal, start = start, end = end)
}

internal fun <ABBREV> PosixTimeZone<ABBREV>.rule(): PosixRule = checkNotNull(dst).rule

internal fun PosixDayTime.toDatetime(year: Short, offset: IOffset): IDateTime {
    fun mkMin(): IDateTime = IDateTime(date = IDate(year = year, month = 1, day = 1), time = ITime.MIN)

    fun mkMax(): IDateTime = IDateTime(date = IDate(year = year, month = 12, day = 31), time = ITime.MAX)

    val baseDate = date.toDate(year) ?: return mkMax()
    val shiftedSeconds = time.second - offset.second
    val days = shiftedSeconds.divEuclid(86_400)
    val second = shiftedSeconds.remEuclid(86_400)
    val targetDate =
        when (val added = baseDate.checkedAddDays(days)) {
            is Fallible.Ok -> added.value
            is Fallible.Err -> return if (shiftedSeconds < 0) mkMin() else mkMax()
        }
    return when {
        targetDate.year < year -> mkMin()
        targetDate.year > year -> mkMax()
        else -> IDateTime(date = targetDate, time = ITimeSecond(second).toTime())
    }
}

internal fun PosixDay.toDate(year: Short): IDate? =
    when (this) {
        is PosixDay.JulianOne -> IDate.fromDayOfYearNoLeap(year, day).unwrap()
        is PosixDay.JulianZero -> IDate.fromDayOfYear(year, (day.toInt() + 1).toShort()).ok()
        is PosixDay.WeekdayOfMonth -> {
            val wday = IWeekday.fromSundayZeroOffset(weekday)
            val first = IDate(year = year, month = month, day = 1)
            val nth: Byte = if (week.toInt() == 5) -1 else week
            first.nthWeekdayOfMonth(nth, wday).unwrap()
        }
    }

internal fun PosixOffset.toIoffset(): IOffset = IOffset(second = second)

/** Daylight saving time range for a POSIX time zone in a specific year. */
internal data class DstInfo<ABBREV>(
    val dst: PosixDst<ABBREV>,
    val start: IDateTime,
    val end: IDateTime,
) {
    fun inDst(utcDt: IDateTime): Boolean =
        if (start <= end) {
            start <= utcDt && utcDt < end
        } else {
            !(end <= utcDt && utcDt < start)
        }

    fun ordered(): Pair<IDateTime, IDateTime> =
        if (start <= end) {
            start to end
        } else {
            end to start
        }

    fun offset(): PosixOffset = dst.offset
}

/** Parser for POSIX `TZ` strings. */
internal class Parser(
    private val tz: ByteArray,
    private val baseOffset: Int = 0,
    private val endOffset: Int = tz.size,
    val ianav3plus: Boolean = false,
) {
    private var cursor: Int = 0
    private val totalLength: Int = endOffset - baseOffset

    constructor(tz: String, ianav3plus: Boolean = false) : this(
        tz = tz.encodeToByteArray(),
        ianav3plus = ianav3plus,
    )

    fun parse(): Fallible<PosixTimeZone<Abbreviation>> {
        val tzValue =
            when (val parsed = parsePosixTimeZone()) {
                is Fallible.Ok -> parsed.value
                is Fallible.Err -> return parsed
            }
        if (!isDone()) {
            val rem = EscapeBytes(tz, baseOffset + cursor, endOffset)
            return Fallible.err(
                err(
                    "expected entire TZ string to be a valid POSIX " +
                        "time zone, but found `$rem` after what would otherwise " +
                        "be a valid POSIX TZ string",
                ),
            )
        }
        return Fallible.ok(tzValue)
    }

    fun parsePosixTimeZone(): Fallible<PosixTimeZone<Abbreviation>> {
        val stdAbbrev =
            when (val res = parseAbbreviation()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("failed to parse standard abbreviation: ${res.error}"))
            }
        val stdOffset =
            when (val res = parsePosixOffset()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("failed to parse standard offset: ${res.error}"))
            }
        var dst: PosixDst<Abbreviation>? = null
        if (!isDone() && (isAsciiAlphabetic(byte()) || byte() == BYTE_LT)) {
            dst =
                when (val res = parsePosixDst(stdOffset)) {
                    is Fallible.Ok -> res.value
                    is Fallible.Err -> return res
                }
        }
        return Fallible.ok(PosixTimeZone(stdAbbrev = stdAbbrev, stdOffset = stdOffset, dst = dst))
    }

    fun parsePosixDst(stdOffset: PosixOffset): Fallible<PosixDst<Abbreviation>> {
        val abbrev =
            when (val res = parseAbbreviation()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("failed to parse DST abbreviation: ${res.error}"))
            }
        if (isDone()) {
            return Fallible.err(
                err(
                    "found DST abbreviation `$abbrev`, but no transition " +
                        "rule (this is technically allowed by POSIX, but has " +
                        "unspecified behavior)",
                ),
            )
        }
        var offset = PosixOffset(second = stdOffset.second + 3600)
        if (byte() != BYTE_COMMA) {
            offset =
                when (val res = parsePosixOffset()) {
                    is Fallible.Ok -> res.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse DST offset: ${res.error}"))
                }
            if (isDone()) {
                return Fallible.err(
                    err(
                        "found DST abbreviation `$abbrev` and offset " +
                            "`${offset.second}s`, but no transition rule (this is " +
                            "technically allowed by POSIX, but has " +
                            "unspecified behavior)",
                    ),
                )
            }
        }
        if (byte() != BYTE_COMMA) {
            return Fallible.err(
                err(
                    "after parsing DST offset in POSIX time zone string, " +
                        "found `${EscapeByte(byte())}` but expected a ','",
                ),
            )
        }
        if (!bump()) {
            return Fallible.err(
                err(
                    "after parsing DST offset in POSIX time zone string, " +
                        "found end of string after a trailing ','",
                ),
            )
        }
        val rule =
            when (val res = parseRule()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        return Fallible.ok(PosixDst(abbrev = abbrev, offset = offset, rule = rule))
    }

    fun parseAbbreviation(): Fallible<Abbreviation> {
        if (isDone()) {
            return Fallible.err(
                err("expected abbreviation with 3 or more bytes, but found abbreviation \"\" with 0 bytes"),
            )
        }
        return if (byte() == BYTE_LT) {
            if (!bump()) {
                return Fallible.err(
                    err(
                        "found opening '<' quote for abbreviation in " +
                            "POSIX time zone string, and expected a name " +
                            "following it, but found the end of string instead",
                    ),
                )
            }
            parseQuotedAbbreviation()
        } else {
            parseUnquotedAbbreviation()
        }
    }

    fun parseUnquotedAbbreviation(): Fallible<Abbreviation> {
        val start = pos()
        var i = 0
        while (!isDone()) {
            if (!isAsciiAlphabetic(byte())) {
                break
            }
            if (i >= ABBREVIATION_MAX) {
                val slice = EscapeBytes(tz, baseOffset + start, baseOffset + i)
                return Fallible.err(
                    err(
                        "expected abbreviation with at most $ABBREVIATION_MAX bytes, " +
                            "but found a longer abbreviation beginning with `$slice`",
                    ),
                )
            }
            i += 1
            if (!bump()) {
                break
            }
        }
        val end = pos()
        val abbrev =
            decodeUtf8Strict(tz, baseOffset + start, baseOffset + end)
                ?: return Fallible.err(
                    err(
                        "found abbreviation `${EscapeBytes(tz, baseOffset + start, baseOffset + end)}`, " +
                            "but it is not valid UTF-8",
                    ),
                )
        if (abbrev.length < 3) {
            return Fallible.err(
                err(
                    "expected abbreviation with 3 or more bytes, but found " +
                        "abbreviation ${debugQuoteString(abbrev)} with ${abbrev.length} bytes",
                ),
            )
        }
        return Fallible.ok(checkNotNull(abbreviationNew(abbrev)))
    }

    fun parseQuotedAbbreviation(): Fallible<Abbreviation> {
        val start = pos()
        var i = 0
        while (!isDone()) {
            val b = byte()
            if (!isAsciiAlphanumeric(b) && b != BYTE_PLUS && b != BYTE_MINUS) {
                break
            }
            if (i >= ABBREVIATION_MAX) {
                val slice = EscapeBytes(tz, baseOffset + start, baseOffset + i)
                return Fallible.err(
                    err(
                        "expected abbreviation with at most $ABBREVIATION_MAX bytes, " +
                            "but found a longer abbreviation beginning with `$slice`",
                    ),
                )
            }
            i += 1
            if (!bump()) {
                break
            }
        }
        val end = pos()
        val abbrev =
            decodeUtf8Strict(tz, baseOffset + start, baseOffset + end)
                ?: return Fallible.err(
                    err(
                        "found abbreviation `${EscapeBytes(tz, baseOffset + start, baseOffset + end)}`, " +
                            "but it is not valid UTF-8",
                    ),
                )
        if (isDone()) {
            return Fallible.err(
                err(
                    "found non-empty quoted abbreviation ${debugQuoteString(abbrev)}, but " +
                        "did not find expected end-of-quoted abbreviation '>' character",
                ),
            )
        }
        if (byte() != BYTE_GT) {
            return Fallible.err(
                err(
                    "found non-empty quoted abbreviation ${debugQuoteString(abbrev)}, but " +
                        "found `${EscapeByte(byte())}` instead of end-of-quoted abbreviation '>' character",
                ),
            )
        }
        bump()
        if (abbrev.length < 3) {
            return Fallible.err(
                err(
                    "expected abbreviation with 3 or more bytes, but found " +
                        "abbreviation ${debugQuoteString(abbrev)} with ${abbrev.length} bytes",
                ),
            )
        }
        return Fallible.ok(checkNotNull(abbreviationNew(abbrev)))
    }

    fun parsePosixOffset(): Fallible<PosixOffset> {
        val sign =
            when (val res = parseOptionalSign()) {
                is Fallible.Ok -> res.value ?: 1
                is Fallible.Err -> {
                    return Fallible.err(
                        err("failed to parse sign for time offset in POSIX time zone string: ${res.error}"),
                    )
                }
            }
        val hour =
            when (val res = parseHourPosix()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        var minute: Byte = 0
        var second: Byte = 0
        if (maybeByte() == BYTE_COLON) {
            if (!bump()) {
                return Fallible.err(err("incomplete time in POSIX timezone (missing minutes)"))
            }
            minute =
                when (val res = parseMinute()) {
                    is Fallible.Ok -> res.value
                    is Fallible.Err -> return res
                }
            if (maybeByte() == BYTE_COLON) {
                if (!bump()) {
                    return Fallible.err(err("incomplete time in POSIX timezone (missing seconds)"))
                }
                second =
                    when (val res = parseSecond()) {
                        is Fallible.Ok -> res.value
                        is Fallible.Err -> return res
                    }
            }
        }
        var totalSeconds = hour.toInt() * 3600
        totalSeconds += minute.toInt() * 60
        totalSeconds += second.toInt()
        totalSeconds *= -sign.toInt()
        check(totalSeconds in -89_999..89_999) { "POSIX offset seconds $totalSeconds is out of range" }
        return Fallible.ok(PosixOffset(second = totalSeconds))
    }

    fun parseRule(): Fallible<PosixRule> {
        val start =
            when (val res = parsePosixDatetime()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> {
                    return Fallible.err(err("failed to parse start of DST transition rule: ${res.error}"))
                }
            }
        if (maybeByte() != BYTE_COMMA || !bump()) {
            return Fallible.err(err("expected end of DST rule after parsing the start of the DST rule"))
        }
        val end =
            when (val res = parsePosixDatetime()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> {
                    return Fallible.err(err("failed to parse end of DST transition rule: ${res.error}"))
                }
            }
        return Fallible.ok(PosixRule(start = start, end = end))
    }

    fun parsePosixDatetime(): Fallible<PosixDayTime> {
        val date =
            when (val res = parsePosixDate()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (maybeByte() != BYTE_SLASH) {
            return Fallible.ok(PosixDayTime(date = date, time = PosixTime.DEFAULT))
        }
        if (!bump()) {
            return Fallible.err(
                err(
                    "expected time specification after '/' following a date " +
                        "specification in a POSIX time zone DST transition rule",
                ),
            )
        }
        val time =
            when (val res = parsePosixTime()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        return Fallible.ok(PosixDayTime(date = date, time = time))
    }

    fun parsePosixDate(): Fallible<PosixDay> {
        if (isDone()) {
            return Fallible.err(
                err(
                    "expected 'J', a digit or 'M' at the beginning of a date " +
                        "specification of a POSIX time zone DST transition rule, " +
                        "but got end of string instead",
                ),
            )
        }
        return when (val b = byte()) {
            BYTE_J -> {
                if (!bump()) {
                    return Fallible.err(
                        err(
                            "expected one-based Julian day after 'J' in date " +
                                "specification of a POSIX time zone DST " +
                                "transition rule, but got the end of the string instead",
                        ),
                    )
                }
                parsePosixJulianDayNoLeap().map { PosixDay.JulianOne(it) }
            }
            in BYTE_ZERO..BYTE_NINE -> parsePosixJulianDayWithLeap().map { PosixDay.JulianZero(it) }
            BYTE_M -> {
                if (!bump()) {
                    return Fallible.err(
                        err(
                            "expected month-week-weekday after 'M' in date " +
                                "specification of a POSIX time zone DST " +
                                "transition rule, but got the end of the string instead",
                        ),
                    )
                }
                parseWeekdayOfMonth().map {
                    PosixDay.WeekdayOfMonth(month = it.month, week = it.week, weekday = it.weekday)
                }
            }
            else -> {
                Fallible.err(
                    err(
                        "expected 'J', a digit or 'M' at the beginning of a date " +
                            "specification of a POSIX time zone DST transition rule, " +
                            "but got `${EscapeByte(b)}` instead",
                    ),
                )
            }
        }
    }

    fun parsePosixJulianDayNoLeap(): Fallible<Short> {
        val number =
            when (val res = parseNumberWithUptoNDigits(3)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid one based Julian day: ${res.error}"))
            }
        if (number !in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt()) {
            return Fallible.err(
                err("one based Julian day `$number` in POSIX time zone does not fit into 16-bit integer"),
            )
        }
        val day = number.toShort()
        if (day !in 1..365) {
            return Fallible.err(
                err(
                    "parsed one based Julian day `$day`, " +
                        "but one based Julian day in POSIX time zone must be in range 1..=365",
                ),
            )
        }
        return Fallible.ok(day)
    }

    fun parsePosixJulianDayWithLeap(): Fallible<Short> {
        val number =
            when (val res = parseNumberWithUptoNDigits(3)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid zero based Julian day: ${res.error}"))
            }
        if (number !in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt()) {
            return Fallible.err(
                err("zero based Julian day `$number` in POSIX time zone does not fit into 16-bit integer"),
            )
        }
        val day = number.toShort()
        if (day !in 0..365) {
            return Fallible.err(
                err(
                    "parsed zero based Julian day `$day`, " +
                        "but zero based Julian day in POSIX time zone must be in range 0..=365",
                ),
            )
        }
        return Fallible.ok(day)
    }

    fun parseWeekdayOfMonth(): Fallible<WeekdayOfMonthSpec> {
        val month =
            when (val res = parseMonth()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (maybeByte() != BYTE_DOT) {
            return Fallible.err(err("expected '.' after month `$month` in POSIX time zone rule"))
        }
        if (!bump()) {
            return Fallible.err(err("expected week after month `$month` in POSIX time zone rule"))
        }
        val week =
            when (val res = parseWeek()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (maybeByte() != BYTE_DOT) {
            return Fallible.err(err("expected '.' after week `$week` in POSIX time zone rule"))
        }
        if (!bump()) {
            return Fallible.err(err("expected day-of-week after week `$week` in POSIX time zone rule"))
        }
        val weekday =
            when (val res = parseWeekday()) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        return Fallible.ok(WeekdayOfMonthSpec(month = month, week = week, weekday = weekday))
    }

    fun parsePosixTime(): Fallible<PosixTime> {
        val sign: Byte
        val hour: Short
        if (ianav3plus) {
            sign =
                when (val res = parseOptionalSign()) {
                    is Fallible.Ok -> res.value ?: 1
                    is Fallible.Err -> {
                        return Fallible.err(
                            err("failed to parse sign for transition time in POSIX time zone string: ${res.error}"),
                        )
                    }
                }
            hour =
                when (val res = parseHourIanav3plus()) {
                    is Fallible.Ok -> res.value
                    is Fallible.Err -> return res
                }
        } else {
            sign = 1
            hour =
                when (val res = parseHourPosix()) {
                    is Fallible.Ok -> res.value.toShort()
                    is Fallible.Err -> return res
                }
        }
        var minute: Byte = 0
        var second: Byte = 0
        if (maybeByte() == BYTE_COLON) {
            if (!bump()) {
                return Fallible.err(
                    err("incomplete transition time in POSIX time zone string (missing minutes)"),
                )
            }
            minute =
                when (val res = parseMinute()) {
                    is Fallible.Ok -> res.value
                    is Fallible.Err -> return res
                }
            if (maybeByte() == BYTE_COLON) {
                if (!bump()) {
                    return Fallible.err(
                        err("incomplete transition time in POSIX time zone string (missing seconds)"),
                    )
                }
                second =
                    when (val res = parseSecond()) {
                        is Fallible.Ok -> res.value
                        is Fallible.Err -> return res
                    }
            }
        }
        var totalSeconds = hour.toInt() * 3600
        totalSeconds += minute.toInt() * 60
        totalSeconds += second.toInt()
        totalSeconds *= sign.toInt()
        check(totalSeconds in -604_799..604_799) { "POSIX time seconds $totalSeconds is out of range" }
        return Fallible.ok(PosixTime(second = totalSeconds))
    }

    fun parseMonth(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithUptoNDigits(2)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("month `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val month = number.toByte()
        if (month !in 1..12) {
            return Fallible.err(
                err("parsed month `$month`, but month in POSIX time zone must be in range 1..=12"),
            )
        }
        return Fallible.ok(month)
    }

    fun parseWeek(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithExactlyNDigits(1)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("week `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val week = number.toByte()
        if (week !in 1..5) {
            return Fallible.err(
                err("parsed week `$week`, but week in POSIX time zone must be in range 1..=5"),
            )
        }
        return Fallible.ok(week)
    }

    fun parseWeekday(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithExactlyNDigits(1)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("weekday `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val weekday = number.toByte()
        if (weekday !in 0..6) {
            return Fallible.err(
                err(
                    "parsed weekday `$weekday`, but weekday in POSIX time zone " +
                        "must be in range `0..=6` (with `0` corresponding to Sunday)",
                ),
            )
        }
        return Fallible.ok(weekday)
    }

    fun parseHourIanav3plus(): Fallible<Short> {
        check(ianav3plus)
        val number =
            when (val res = parseNumberWithUptoNDigits(3)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid hour digits: ${res.error}"))
            }
        if (number !in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt()) {
            return Fallible.err(err("hour `$number` in POSIX time zone does not fit into 16-bit integer"))
        }
        val hour = number.toShort()
        if (hour !in 0..167) {
            return Fallible.err(
                err("parsed hour `$hour`, but hour in IANA v3+ POSIX time zone must be in range `-167..=167`"),
            )
        }
        return Fallible.ok(hour)
    }

    fun parseHourPosix(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithUptoNDigits(2)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid hour digits: ${res.error}"))
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("hour `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val hour = number.toByte()
        if (hour !in 0..24) {
            return Fallible.err(
                err("parsed hour `$hour`, but hour in POSIX time zone must be in range `0..=24`"),
            )
        }
        return Fallible.ok(hour)
    }

    fun parseMinute(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithExactlyNDigits(2)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid minute digits: ${res.error}"))
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("minute `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val minute = number.toByte()
        if (minute !in 0..59) {
            return Fallible.err(
                err("parsed minute `$minute`, but minute in POSIX time zone must be in range `0..=59`"),
            )
        }
        return Fallible.ok(minute)
    }

    fun parseSecond(): Fallible<Byte> {
        val number =
            when (val res = parseNumberWithExactlyNDigits(2)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return Fallible.err(err("invalid second digits: ${res.error}"))
            }
        if (number !in Byte.MIN_VALUE.toInt()..Byte.MAX_VALUE.toInt()) {
            return Fallible.err(err("second `$number` in POSIX time zone does not fit into 8-bit integer"))
        }
        val second = number.toByte()
        if (second !in 0..59) {
            return Fallible.err(
                err("parsed second `$second`, but second in POSIX time zone must be in range `0..=59`"),
            )
        }
        return Fallible.ok(second)
    }

    fun parseNumberWithExactlyNDigits(n: Int): Fallible<Int> {
        check(n >= 1) { "numbers must have at least 1 digit" }
        val start = pos()
        var number = 0L
        for (i in 0 until n) {
            if (isDone()) {
                return Fallible.err(err("expected $n digits, but found $i"))
            }
            val b = byte()
            if (b !in BYTE_ZERO..BYTE_NINE) {
                return Fallible.err(err("invalid digit, expected 0-9 but got ${EscapeByte(b)}"))
            }
            val digit = (b - BYTE_ZERO).toLong()
            number = number * 10L + digit
            if (number > Int.MAX_VALUE.toLong()) {
                val slice = EscapeBytes(tz, baseOffset + start, baseOffset + start + i)
                return Fallible.err(err("number `$slice` too big to parse into 64-bit integer"))
            }
            bump()
        }
        return Fallible.ok(number.toInt())
    }

    fun parseNumberWithUptoNDigits(n: Int): Fallible<Int> {
        check(n >= 1) { "numbers must have at least 1 digit" }
        val start = pos()
        var number = 0L
        for (i in 0 until n) {
            if (isDone() || byte() !in BYTE_ZERO..BYTE_NINE) {
                if (i == 0) {
                    return Fallible.err(err("invalid number, no digits found"))
                }
                break
            }
            val digit = (byte() - BYTE_ZERO).toLong()
            number = number * 10L + digit
            if (number > Int.MAX_VALUE.toLong()) {
                val slice = EscapeBytes(tz, baseOffset + start, baseOffset + start + i)
                return Fallible.err(err("number `$slice` too big to parse into 64-bit integer"))
            }
            bump()
        }
        return Fallible.ok(number.toInt())
    }

    fun parseOptionalSign(): Fallible<Byte?> {
        if (isDone()) {
            return Fallible.ok(null)
        }
        return when (byte()) {
            BYTE_MINUS -> {
                if (!bump()) {
                    Fallible.err(err("expected digit after '-' sign, but got end of input"))
                } else {
                    Fallible.ok(-1)
                }
            }
            BYTE_PLUS -> {
                if (!bump()) {
                    Fallible.err(err("expected digit after '+' sign, but got end of input"))
                } else {
                    Fallible.ok(1)
                }
            }
            else -> Fallible.ok(null)
        }
    }

    private fun bump(): Boolean {
        if (isDone()) {
            return false
        }
        cursor += 1
        return !isDone()
    }

    private fun isDone(): Boolean = cursor == totalLength

    private fun byte(): UByte = tz[baseOffset + cursor].toUByte()

    private fun maybeByte(): UByte? = if (isDone()) null else byte()

    private fun pos(): Int = cursor
}

private const val BYTE_PLUS: UByte = 0x2Bu
private const val BYTE_COMMA: UByte = 0x2Cu
private const val BYTE_MINUS: UByte = 0x2Du
private const val BYTE_DOT: UByte = 0x2Eu
private const val BYTE_SLASH: UByte = 0x2Fu
private const val BYTE_ZERO: UByte = 0x30u
private const val BYTE_NINE: UByte = 0x39u
private const val BYTE_COLON: UByte = 0x3Au
private const val BYTE_LT: UByte = 0x3Cu
private const val BYTE_GT: UByte = 0x3Eu
private const val BYTE_J: UByte = 0x4Au
private const val BYTE_M: UByte = 0x4Du

private fun isAsciiAlphabetic(b: UByte): Boolean =
    b in 0x41u..0x5Au || b in 0x61u..0x7Au

private fun isAsciiAlphanumeric(b: UByte): Boolean =
    isAsciiAlphabetic(b) || b in BYTE_ZERO..BYTE_NINE

private fun saturatingNeg(value: Int): Int =
    if (value == Int.MIN_VALUE) Int.MAX_VALUE else -value

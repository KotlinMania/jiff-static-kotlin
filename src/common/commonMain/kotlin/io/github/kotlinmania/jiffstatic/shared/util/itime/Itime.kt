// port-lint: source shared/util/itime.rs
package io.github.kotlinmania.jiffstatic.shared.util.itime

import io.github.kotlinmania.jiffstatic.shared.util.error.Fallible
import io.github.kotlinmania.jiffstatic.shared.util.error.err
import kotlin.math.abs

internal data class ITimestamp(
    val second: Long,
    val nanosecond: Int,
) : Comparable<ITimestamp> {
    /**
     * Converts a Unix timestamp with an offset to a Gregorian datetime.
     *
     * The offset corresponds to the number of seconds required to add to this
     * timestamp to get the local time.
     */
    fun toDatetime(offset: IOffset): IDateTime {
        var sec = second + offset.second.toLong()
        var nano = nanosecond
        var epochDay = sec.divEuclid(86_400L).toInt()
        sec = sec.remEuclid(86_400L)
        if (nano < 0) {
            if (sec > 0L) {
                sec -= 1L
                nano += 1_000_000_000
            } else {
                epochDay -= 1
                sec += 86_399L
                nano += 1_000_000_000
            }
        }
        val date = IEpochDay(epochDay).toDate()
        val baseTime = ITimeSecond(sec.toInt()).toTime()
        val time = baseTime.copy(subsecNanosecond = nano)
        return IDateTime(date = date, time = time)
    }

    override fun compareTo(other: ITimestamp): Int {
        val cmp = second.compareTo(other.second)
        return if (cmp != 0) cmp else nanosecond.compareTo(other.nanosecond)
    }

    companion object {
        val MIN: ITimestamp = ITimestamp(second = -377705023201L, nanosecond = 0)
        val MAX: ITimestamp = ITimestamp(second = 253402207200L, nanosecond = 999_999_999)

        /** Creates an [ITimestamp] from a Unix timestamp in seconds. */
        fun fromSecond(second: Long): ITimestamp = ITimestamp(second = second, nanosecond = 0)
    }
}

internal data class IOffset(
    val second: Int,
) : Comparable<IOffset> {
    override fun compareTo(other: IOffset): Int = second.compareTo(other.second)

    companion object {
        val UTC: IOffset = IOffset(second = 0)
    }
}

internal data class IDateTime(
    val date: IDate,
    val time: ITime,
) : Comparable<IDateTime> {
    /**
     * Converts a Gregorian datetime and its offset to a Unix timestamp.
     *
     * The offset corresponds to the number of seconds required to subtract from
     * this datetime in order to get to UTC.
     */
    fun toTimestamp(offset: IOffset): ITimestamp {
        val epochDay = date.toEpochDay().epochDay
        var second = epochDay.toLong() * 86_400L + time.toSecond().second.toLong()
        var nanosecond = time.subsecNanosecond
        second -= offset.second.toLong()
        if (epochDay < 0 && nanosecond != 0) {
            second += 1L
            nanosecond -= 1_000_000_000
        }
        return ITimestamp(second = second, nanosecond = nanosecond)
    }

    /**
     * Converts a Gregorian datetime and its offset to a Unix timestamp,
     * returning `null` if it would overflow Jiff's timestamp range.
     */
    fun toTimestampChecked(offset: IOffset): ITimestamp? {
        val ts = toTimestamp(offset)
        if (!(ITimestamp.MIN <= ts && ts <= ITimestamp.MAX)) {
            return null
        }
        return ts
    }

    fun saturatingAddSeconds(seconds: Int): IDateTime =
        when (val added = checkedAddSeconds(seconds)) {
            is Fallible.Ok -> added.value
            is Fallible.Err -> if (seconds < 0) MIN else MAX
        }

    fun checkedAddSeconds(seconds: Int): Fallible<IDateTime> {
        val daySecond =
            time.toSecond().second.checkedAdd(seconds)
                ?: return Fallible.err(err("adding `${seconds}s` to datetime overflowed"))
        val days = daySecond.divEuclid(86_400)
        val second = daySecond.remEuclid(86_400)
        val nextDate =
            when (val d = date.checkedAddDays(days)) {
                is Fallible.Ok -> d.value
                is Fallible.Err -> return d
            }
        val nextTime = ITimeSecond(second).toTime()
        return Fallible.ok(IDateTime(date = nextDate, time = nextTime))
    }

    override fun compareTo(other: IDateTime): Int {
        val cmp = date.compareTo(other.date)
        return if (cmp != 0) cmp else time.compareTo(other.time)
    }

    companion object {
        val MIN: IDateTime = IDateTime(date = IDate.MIN, time = ITime.MIN)
        val MAX: IDateTime = IDateTime(date = IDate.MAX, time = ITime.MAX)
    }
}

internal data class IEpochDay(
    val epochDay: Int,
) : Comparable<IEpochDay> {
    /**
     * Converts days since the Unix epoch to a Gregorian date using the
     * Neri-Schneider algorithm.
     */
    fun toDate(): IDate {
        val s: UInt = 82u
        val k: UInt = 719468u + 146097u * s
        val l: UInt = 400u * s

        val nU: UInt = epochDay.toUInt()
        val n: UInt = nU + k

        val n1: UInt = 4u * n + 3u
        val c: UInt = n1 / 146097u
        val nC: UInt = (n1 % 146097u) / 4u

        val n2: UInt = 4u * nC + 3u
        val p2: ULong = 2939745uL * n2.toULong()
        val z: UInt = (p2 / 4294967296uL).toUInt()
        val nY: UInt = (p2 % 4294967296uL).toUInt() / 2939745u / 4u
        val y: UInt = 100u * c + z

        val n3: UInt = 2141u * nY + 197913u
        val m: UInt = n3 / 65536u
        val d: UInt = (n3 % 65536u) / 2141u

        val j: Boolean = nY >= 306u
        val jBit: UInt = if (j) 1u else 0u
        val year: Short = (y - l + jBit).toInt().toShort()
        val month: Byte = (if (j) m - 12u else m).toInt().toByte()
        val day: Byte = (d + 1u).toInt().toByte()
        return IDate(year = year, month = month, day = day)
    }

    /** Returns the day of the week for this epoch day. */
    fun weekday(): IWeekday =
        IWeekday.fromMondayZeroOffset((epochDay.toLong() + 3L).remEuclid(7L).toByte())

    /**
     * Adds [amount] days to this epoch day, returning an error on `i32` overflow
     * or if the result falls outside Jiff's epoch-day bounds.
     */
    fun checkedAdd(amount: Int): Fallible<IEpochDay> {
        val sum =
            epochDay.checkedAdd(amount)
                ?: return Fallible.err(
                    err("adding `$amount` to epoch day `$epochDay` overflowed i32"),
                )
        val ret = IEpochDay(epochDay = sum)
        if (!(MIN <= ret && ret <= MAX)) {
            return Fallible.err(
                err(
                    "adding `$amount` to epoch day `$epochDay` " +
                        "resulted in `$sum`, which is not in the required " +
                        "epoch day range of `${MIN.epochDay}..=${MAX.epochDay}`",
                ),
            )
        }
        return Fallible.ok(ret)
    }

    override fun compareTo(other: IEpochDay): Int = epochDay.compareTo(other.epochDay)

    companion object {
        val MIN: IEpochDay = IEpochDay(epochDay = -4371587)
        val MAX: IEpochDay = IEpochDay(epochDay = 2932896)
    }
}

internal data class IDate(
    val year: Short,
    val month: Byte,
    val day: Byte,
) : Comparable<IDate> {
    /**
     * Converts a Gregorian date to days since the Unix epoch using the
     * Neri-Schneider algorithm.
     */
    fun toEpochDay(): IEpochDay {
        val s: UInt = 82u
        val k: UInt = 719468u + 146097u * s
        val l: UInt = 400u * s

        val yearU: UInt = year.toInt().toUInt()
        val monthU: UInt = month.toInt().toUInt()
        val dayU: UInt = day.toInt().toUInt()

        val j: Boolean = monthU <= 2u
        val jBit: UInt = if (j) 1u else 0u
        val y: UInt = yearU + l - jBit
        val m: UInt = if (j) monthU + 12u else monthU
        val d: UInt = dayU - 1u
        val c: UInt = y / 100u

        val yStar: UInt = 1461u * y / 4u - c + c / 4u
        val mStar: UInt = (979u * m - 2919u) / 32u
        val n: UInt = yStar + mStar + d

        val nU: UInt = n - k
        return IEpochDay(epochDay = nU.toInt())
    }

    /** Returns the day of the week for this date. */
    fun weekday(): IWeekday = toEpochDay().weekday()

    /**
     * Returns the [nth] weekday of the month represented by this date.
     *
     * [nth] must be non-zero and in `-5..=5`.
     */
    fun nthWeekdayOfMonth(nth: Byte, weekday: IWeekday): Fallible<IDate> {
        val nthInt = nth.toInt()
        if (nthInt == 0 || !(-5 <= nthInt && nthInt <= 5)) {
            return Fallible.err(
                err("got nth weekday of `$nthInt`, but must be non-zero and in range `-5..=5`"),
            )
        }
        return if (nthInt > 0) {
            val firstWeekday = firstOfMonth().weekday()
            val diff = weekday.since(firstWeekday).toInt()
            val targetDay = (diff + 1 + (nthInt - 1) * 7).toByte()
            tryNew(year, month, targetDay)
        } else {
            val last = lastOfMonth()
            val lastWeekday = last.weekday()
            val diff = lastWeekday.since(weekday).toInt()
            val targetDay = last.day.toInt() - diff - (abs(nthInt) - 1) * 7
            if (targetDay < 1) {
                val maxDay = daysInMonth(year, month)
                return Fallible.err(
                    err(
                        "day=$targetDay is out of range for year=$year " +
                            "and month=$month, must be in range 1..=$maxDay",
                    ),
                )
            }
            tryNew(year, month, targetDay.toByte())
        }
    }

    /** Returns the day before this date. */
    fun yesterday(): Fallible<IDate> {
        if (day.toInt() == 1) {
            if (month.toInt() == 1) {
                val prevY = year.toInt() - 1
                if (prevY <= -10_000) {
                    return Fallible.err(
                        err(
                            "returning yesterday for -9999-01-01 is not " +
                                "possible because it is less than Jiff's supported " +
                                "minimum date",
                        ),
                    )
                }
                return Fallible.ok(IDate(year = prevY.toShort(), month = 12, day = 31))
            }
            val prevMonth = (month.toInt() - 1).toByte()
            val prevDay = daysInMonth(year, prevMonth)
            return Fallible.ok(copy(month = prevMonth, day = prevDay))
        }
        return Fallible.ok(copy(day = (day.toInt() - 1).toByte()))
    }

    /** Returns the day after this date. */
    fun tomorrow(): Fallible<IDate> {
        if (day >= 28 && day == daysInMonth(year, month)) {
            if (month.toInt() == 12) {
                val nextY = year.toInt() + 1
                if (nextY >= 10_000) {
                    return Fallible.err(
                        err(
                            "returning tomorrow for 9999-12-31 is not " +
                                "possible because it is greater than Jiff's supported " +
                                "maximum date",
                        ),
                    )
                }
                return Fallible.ok(IDate(year = nextY.toShort(), month = 1, day = 1))
            }
            return Fallible.ok(copy(month = (month.toInt() + 1).toByte(), day = 1))
        }
        return Fallible.ok(copy(day = (day.toInt() + 1).toByte()))
    }

    /** Returns the year one year before this date. */
    fun prevYear(): Fallible<Short> {
        val prevY = year.toInt() - 1
        if (prevY <= -10_000) {
            return Fallible.err(
                err(
                    "returning previous year for ${formatIsoDate()} is " +
                        "not possible because it is less than Jiff's supported " +
                        "minimum date",
                ),
            )
        }
        return Fallible.ok(prevY.toShort())
    }

    /** Returns the year one year from this date. */
    fun nextYear(): Fallible<Short> {
        val nextY = year.toInt() + 1
        if (nextY >= 10_000) {
            return Fallible.err(
                err(
                    "returning next year for ${formatIsoDate()} is " +
                        "not possible because it is greater than Jiff's supported " +
                        "maximum date",
                ),
            )
        }
        return Fallible.ok(nextY.toShort())
    }

    /** Adds [amount] days to this date. */
    fun checkedAddDays(amount: Int): Fallible<IDate> =
        when (amount) {
            0 -> Fallible.ok(this)
            -1 -> yesterday()
            1 -> tomorrow()
            else -> toEpochDay().checkedAdd(amount).map { it.toDate() }
        }

    private fun firstOfMonth(): IDate = copy(day = 1)

    private fun lastOfMonth(): IDate = copy(day = daysInMonth(year, month))

    private fun formatIsoDate(): String {
        val y = year.toInt()
        val yearStr =
            if (y < 0) {
                "-" + abs(y).toString().padStart(3, '0')
            } else {
                y.toString().padStart(4, '0')
            }
        val monthStr = month.toInt().toString().padStart(2, '0')
        val dayStr = day.toInt().toString().padStart(2, '0')
        return "$yearStr-$monthStr-$dayStr"
    }

    internal fun at(
        hour: Byte,
        minute: Byte,
        second: Byte,
        subsecNanosecond: Int,
    ): IDateTime {
        val time =
            ITime(
                hour = hour,
                minute = minute,
                second = second,
                subsecNanosecond = subsecNanosecond,
            )
        return IDateTime(date = this, time = time)
    }

    override fun compareTo(other: IDate): Int {
        val yCmp = year.compareTo(other.year)
        if (yCmp != 0) return yCmp
        val mCmp = month.compareTo(other.month)
        return if (mCmp != 0) mCmp else day.compareTo(other.day)
    }

    companion object {
        val MIN: IDate = IDate(year = -9999, month = 1, day = 1)
        val MAX: IDate = IDate(year = 9999, month = 12, day = 31)

        /** Fallibly builds a new date, verifying [day] is in range for [year] and [month]. */
        fun tryNew(year: Short, month: Byte, day: Byte): Fallible<IDate> {
            if (day > 28) {
                val maxDay = daysInMonth(year, month)
                if (day > maxDay) {
                    return Fallible.err(
                        err(
                            "day=$day is out of range for year=$year " +
                                "and month=$month, must be in range 1..=$maxDay",
                        ),
                    )
                }
            }
            return Fallible.ok(IDate(year = year, month = month, day = day))
        }

        /**
         * Returns the date corresponding to the day of the given year in `1..=366`,
         * with `366` only valid when [year] is a leap year.
         */
        fun fromDayOfYear(year: Short, day: Short): Fallible<IDate> {
            if (!(1 <= day && day <= 366)) {
                val maxDay = daysInYear(year)
                return Fallible.err(
                    err("day-of-year=$day is out of range for year=$year, must be in range 1..=$maxDay"),
                )
            }
            val start = IDate(year = year, month = 1, day = 1).toEpochDay()
            val endEpoch =
                when (val added = start.checkedAdd(day.toInt() - 1)) {
                    is Fallible.Ok -> added.value
                    is Fallible.Err -> {
                        return Fallible.err(
                            err(
                                "failed to find date for year=$year and day-of-year=$day: " +
                                    "adding `$day` to `${start.epochDay}` overflows Jiff's range",
                            ),
                        )
                    }
                }
            val end = endEpoch.toDate()
            if (year != end.year) {
                val maxDay = daysInYear(year)
                return Fallible.err(
                    err("day-of-year=$day is out of range for year=$year, must be in range 1..=$maxDay"),
                )
            }
            return Fallible.ok(end)
        }

        /**
         * Returns the date corresponding to the day of the given year in `1..=365`,
         * ignoring February 29 on leap years.
         */
        fun fromDayOfYearNoLeap(year: Short, day: Short): Fallible<IDate> {
            var adjustedDay = day
            if (!(1 <= adjustedDay && adjustedDay <= 365)) {
                return Fallible.err(
                    err("day-of-year=$adjustedDay is out of range for year=$year, must be in range 1..=365"),
                )
            }
            if (adjustedDay >= 60 && isLeapYear(year)) {
                adjustedDay = (adjustedDay.toInt() + 1).toShort()
            }
            return Fallible.ok(fromDayOfYear(year, adjustedDay).unwrap())
        }
    }
}

/** Represents a clock time to nanosecond precision. */
internal data class ITime(
    val hour: Byte,
    val minute: Byte,
    val second: Byte,
    val subsecNanosecond: Int,
) : Comparable<ITime> {
    fun toSecond(): ITimeSecond {
        var total = 0
        total += hour.toInt() * 3600
        total += minute.toInt() * 60
        total += second.toInt()
        return ITimeSecond(second = total)
    }

    fun toNanosecond(): ITimeNanosecond {
        var total = 0L
        total += hour.toLong() * 3_600_000_000_000L
        total += minute.toLong() * 60_000_000_000L
        total += second.toLong() * 1_000_000_000L
        total += subsecNanosecond.toLong()
        return ITimeNanosecond(nanosecond = total)
    }

    override fun compareTo(other: ITime): Int {
        val hCmp = hour.compareTo(other.hour)
        if (hCmp != 0) return hCmp
        val mCmp = minute.compareTo(other.minute)
        if (mCmp != 0) return mCmp
        val sCmp = second.compareTo(other.second)
        return if (sCmp != 0) sCmp else subsecNanosecond.compareTo(other.subsecNanosecond)
    }

    companion object {
        val ZERO: ITime = ITime(hour = 0, minute = 0, second = 0, subsecNanosecond = 0)
        val MIN: ITime = ITime(hour = 0, minute = 0, second = 0, subsecNanosecond = 0)
        val MAX: ITime = ITime(hour = 23, minute = 59, second = 59, subsecNanosecond = 999_999_999)
    }
}

/** Represents a single point in the day, to second precision. */
internal data class ITimeSecond(
    val second: Int,
) : Comparable<ITimeSecond> {
    fun toTime(): ITime {
        var rem = second
        if (rem == 0) {
            return ITime.ZERO
        }
        val hour = (rem / 3600).toByte()
        rem %= 3600
        var minute: Byte = 0
        var sec: Byte = 0
        if (rem != 0) {
            minute = (rem / 60).toByte()
            sec = (rem % 60).toByte()
        }
        return ITime(hour = hour, minute = minute, second = sec, subsecNanosecond = 0)
    }

    override fun compareTo(other: ITimeSecond): Int = second.compareTo(other.second)
}

/** Represents a single point in the day, to nanosecond precision. */
internal data class ITimeNanosecond(
    val nanosecond: Long,
) : Comparable<ITimeNanosecond> {
    fun toTime(): ITime {
        var rem = nanosecond
        if (rem == 0L) {
            return ITime.ZERO
        }
        val hour = (rem / 3_600_000_000_000L).toByte()
        rem %= 3_600_000_000_000L
        var minute: Byte = 0
        var second: Byte = 0
        var subsecNanosecond = 0
        if (rem != 0L) {
            minute = (rem / 60_000_000_000L).toByte()
            rem %= 60_000_000_000L
            if (rem != 0L) {
                second = (rem / 1_000_000_000L).toByte()
                subsecNanosecond = (rem % 1_000_000_000L).toInt()
            }
        }
        return ITime(
            hour = hour,
            minute = minute,
            second = second,
            subsecNanosecond = subsecNanosecond,
        )
    }

    override fun compareTo(other: ITimeNanosecond): Int = nanosecond.compareTo(other.nanosecond)
}

/** Represents a weekday (`1..=7` with `1=Monday`). */
internal data class IWeekday(
    private val offset: Byte,
) : Comparable<IWeekday> {
    fun toMondayZeroOffset(): Byte = (toMondayOneOffset().toInt() - 1).toByte()

    fun toMondayOneOffset(): Byte = offset

    fun toSundayZeroOffset(): Byte = ((toMondayZeroOffset().toInt() + 1) % 7).toByte()

    fun toSundayOneOffset(): Byte = (toSundayZeroOffset().toInt() + 1).toByte()

    fun since(other: IWeekday): Byte =
        (toMondayZeroOffset().toInt() - other.toMondayZeroOffset().toInt()).remEuclid(7).toByte()

    override fun compareTo(other: IWeekday): Int = offset.compareTo(other.offset)

    companion object {
        fun fromMondayZeroOffset(offset: Byte): IWeekday {
            check(offset in 0..6)
            return fromMondayOneOffset((offset.toInt() + 1).toByte())
        }

        fun fromMondayOneOffset(offset: Byte): IWeekday {
            check(offset in 1..7)
            return IWeekday(offset)
        }

        fun fromSundayZeroOffset(offset: Byte): IWeekday {
            check(offset in 0..6)
            return fromMondayZeroOffset((offset.toInt() - 1).remEuclid(7).toByte())
        }

        fun fromSundayOneOffset(offset: Byte): IWeekday {
            check(offset in 1..7)
            return fromSundayZeroOffset((offset.toInt() - 1).toByte())
        }
    }
}

internal sealed class IAmbiguousOffset {
    data class Unambiguous(
        val offset: IOffset,
    ) : IAmbiguousOffset()

    data class Gap(
        val before: IOffset,
        val after: IOffset,
    ) : IAmbiguousOffset()

    data class Fold(
        val before: IOffset,
        val after: IOffset,
    ) : IAmbiguousOffset()
}

/** Returns `true` if and only if [year] is a leap year. */
internal fun isLeapYear(year: Short): Boolean {
    val y = year.toInt()
    val d = if (y % 25 != 0) 4 else 16
    return (y % d) == 0
}

/** Returns the number of days in [year]. */
internal fun daysInYear(year: Short): Short = if (isLeapYear(year)) 366 else 365

/** Returns the number of days in [month] (`1..=12`) of [year]. */
internal fun daysInMonth(year: Short, month: Byte): Byte =
    if (month.toInt() == 2) {
        if (isLeapYear(year)) 29 else 28
    } else {
        (30 or (month.toInt() xor (month.toInt() shr 3))).toByte()
    }

internal fun Int.divEuclid(rhs: Int): Int {
    val q = this / rhs
    val r = this % rhs
    return if (r < 0) {
        if (rhs > 0) q - 1 else q + 1
    } else {
        q
    }
}

internal fun Int.remEuclid(rhs: Int): Int {
    val r = this % rhs
    return if (r < 0) r + abs(rhs) else r
}

internal fun Long.divEuclid(rhs: Long): Long {
    val q = this / rhs
    val r = this % rhs
    return if (r < 0L) {
        if (rhs > 0L) q - 1L else q + 1L
    } else {
        q
    }
}

internal fun Long.remEuclid(rhs: Long): Long {
    val r = this % rhs
    return if (r < 0L) r + abs(rhs) else r
}

internal fun Int.checkedAdd(rhs: Int): Int? {
    val sum = this.toLong() + rhs.toLong()
    return if (sum in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) sum.toInt() else null
}

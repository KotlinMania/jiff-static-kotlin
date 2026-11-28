package io.github.kotlinmania.jiffstatic.shared

internal data class PosixTimeZone<ABBREV>(
    val stdAbbrev: ABBREV,
    val stdOffset: PosixOffset,
    val dst: PosixDst<ABBREV>?,
) {
    override fun toString(): String {
        val out = StringBuilder()
        out.append(formatAbbreviationDisplay(stdAbbrev.toString()))
        out.append(stdOffset)
        if (dst != null) {
            dst.appendDisplay(stdOffset, out)
        }
        return out.toString()
    }
}

internal data class PosixDst<ABBREV>(
    val abbrev: ABBREV,
    val offset: PosixOffset,
    val rule: PosixRule,
) {
    internal fun appendDisplay(stdOffset: PosixOffset, out: StringBuilder) {
        out.append(formatAbbreviationDisplay(abbrev.toString()))
        val defaultOffset = PosixOffset(second = stdOffset.second + 3600)
        if (offset != defaultOffset) {
            out.append(offset)
        }
        out.append(',')
        out.append(rule)
    }
}

internal data class PosixRule(
    val start: PosixDayTime,
    val end: PosixDayTime,
) {
    override fun toString(): String = "$start,$end"
}

internal data class PosixDayTime(
    val date: PosixDay,
    val time: PosixTime,
) {
    override fun toString(): String =
        if (time != PosixTime.DEFAULT) {
            "$date/$time"
        } else {
            "$date"
        }
}

internal sealed class PosixDay {
    /** Julian day in a year without leap days (`1..=365`). */
    data class JulianOne(
        val day: Short,
    ) : PosixDay() {
        override fun toString(): String = "J$day"
    }

    /** Julian day in a year counting leap days (`0..=365`). */
    data class JulianZero(
        val day: Short,
    ) : PosixDay() {
        override fun toString(): String = "$day"
    }

    /** The nth weekday of a month (`month` in `1..=12`, `week` in `1..=5`, `weekday` in `0..=6`). */
    data class WeekdayOfMonth(
        val month: Byte,
        val week: Byte,
        val weekday: Byte,
    ) : PosixDay() {
        override fun toString(): String = "M$month.$week.$weekday"
    }
}

internal data class PosixTime(
    val second: Int,
) {
    override fun toString(): String {
        val out = StringBuilder()
        if (second < 0) {
            out.append('-')
        }
        appendHms(out, second)
        return out.toString()
    }

    companion object {
        val DEFAULT: PosixTime = PosixTime(second = 2 * 60 * 60)
    }
}

internal data class PosixOffset(
    val second: Int,
) {
    override fun toString(): String {
        val out = StringBuilder()
        if (second > 0) {
            out.append('-')
        }
        appendHms(out, second)
        return out.toString()
    }
}

private fun formatAbbreviationDisplay(s: String): String =
    if (s.any { it == '+' || it == '-' }) {
        "<$s>"
    } else {
        s
    }

private fun appendHms(out: StringBuilder, signedSeconds: Int) {
    val absSeconds = signedSeconds.toLong().let { if (it < 0L) -it else it }
    val h = absSeconds / 3600L
    val m = (absSeconds / 60L) % 60L
    val s = absSeconds % 60L
    out.append(h)
    if (m != 0L || s != 0L) {
        out.append(':')
        out.append(m.toString().padStart(2, '0'))
        if (s != 0L) {
            out.append(':')
            out.append(s.toString().padStart(2, '0'))
        }
    }
}

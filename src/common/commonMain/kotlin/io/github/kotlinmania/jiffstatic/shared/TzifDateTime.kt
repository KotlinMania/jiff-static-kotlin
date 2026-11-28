package io.github.kotlinmania.jiffstatic.shared

/**
 * Packed 64-bit representation of a civil datetime without fractional seconds.
 *
 * Fields are packed into a single signed [Long] so comparisons preserve
 * chronological order directly.
 */
internal data class TzifDateTime(
    val bits: Long,
) : Comparable<TzifDateTime> {
    fun year(): Short = ((bits.toULong() shr 48) and 0xFFFFuL).toUShort().toShort()

    fun month(): Byte = ((bits.toULong() shr 40) and 0xFFuL).toUByte().toByte()

    fun day(): Byte = ((bits.toULong() shr 32) and 0xFFuL).toUByte().toByte()

    fun hour(): Byte = ((bits.toULong() shr 24) and 0xFFuL).toUByte().toByte()

    fun minute(): Byte = ((bits.toULong() shr 16) and 0xFFuL).toUByte().toByte()

    fun second(): Byte = ((bits.toULong() shr 8) and 0xFFuL).toUByte().toByte()

    override fun compareTo(other: TzifDateTime): Int = bits.compareTo(other.bits)

    companion object {
        val ZERO: TzifDateTime = new(0, 0, 0, 0, 0, 0)

        fun new(
            year: Short,
            month: Byte,
            day: Byte,
            hour: Byte,
            minute: Byte,
            second: Byte,
        ): TzifDateTime {
            var packed = (year.toUShort().toULong()) shl 48
            packed = packed or (month.toUByte().toULong() shl 40)
            packed = packed or (day.toUByte().toULong() shl 32)
            packed = packed or (hour.toUByte().toULong() shl 24)
            packed = packed or (minute.toUByte().toULong() shl 16)
            packed = packed or (second.toUByte().toULong() shl 8)
            return TzifDateTime(bits = packed.toLong())
        }
    }
}

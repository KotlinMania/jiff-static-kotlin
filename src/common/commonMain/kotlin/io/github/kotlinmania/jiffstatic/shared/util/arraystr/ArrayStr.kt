// port-lint: source shared/util/array_str.rs
package io.github.kotlinmania.jiffstatic.shared.util.arraystr

import io.github.kotlinmania.jiffstatic.shared.util.escape.debugQuoteString

/**
 * A simple fixed-capacity UTF-8 string backed by a byte array.
 *
 * Capacity [capacityLimit] must not exceed `255` so the byte length fits in an
 * unsigned byte.
 */
internal class ArrayStr private constructor(
    private val capacityLimit: Int,
    private val bytes: ByteArray,
    private var len: Int,
) : Comparable<ArrayStr> {
    /** Returns a distinct copy of this fixed-capacity string. */
    fun copy(): ArrayStr = ArrayStr(capacityLimit, bytes.copyOf(), len)

    /** Returns the capacity of this array string in bytes. */
    fun capacity(): Int = capacityLimit

    /**
     * Appends the UTF-8 bytes of [s] to the end of this string.
     *
     * If the capacity would be exceeded, this is a no-op and `false` is returned.
     */
    fun pushStr(s: String): Boolean {
        val encoded = s.encodeToByteArray()
        val newLen = len + encoded.size
        if (newLen < len || newLen > capacityLimit) {
            return false
        }
        encoded.copyInto(bytes, destinationOffset = len)
        check(capacityLimit <= UByte.MAX_VALUE.toInt()) { "size of ArrayStr is too big" }
        len = newLen
        return true
    }

    /** Writes [s] into this buffer, returning `true` when it fits within capacity. */
    fun writeStr(s: String): Boolean = pushStr(s)

    /** Returns this array string as a [String]. */
    fun asStr(): String = bytes.decodeToString(0, len)

    fun asRef(): String = asStr()

    fun contentEquals(rhs: String): Boolean = asStr() == rhs

    fun debugString(): String = debugQuoteString(asStr())

    override fun toString(): String = asStr()

    override fun compareTo(other: ArrayStr): Int = asStr().compareTo(other.asStr())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArrayStr) return false
        if (capacityLimit != other.capacityLimit || len != other.len) return false
        for (i in 0 until len) {
            if (bytes[i] != other.bytes[i]) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = capacityLimit
        result = 31 * result + len
        for (i in 0 until len) {
            result = 31 * result + bytes[i]
        }
        return result
    }

    companion object {
        /**
         * Creates a new fixed-capacity string with capacity [capacity].
         *
         * If [s] exceeds [capacity] UTF-8 bytes, returns `null`.
         */
        fun new(capacity: Int, s: String): ArrayStr? {
            check(capacity <= UByte.MAX_VALUE.toInt()) { "size of ArrayStr is too big" }
            val encoded = s.encodeToByteArray()
            if (encoded.size > capacity) {
                return null
            }
            val buf = ByteArray(capacity)
            encoded.copyInto(buf)
            return ArrayStr(capacity, buf, encoded.size)
        }

        fun from(capacity: Int, s: String): ArrayStr =
            checkNotNull(new(capacity, s)) { "ArrayStr string exceeds capacity $capacity" }
    }
}

/** Maximum size of a time zone abbreviation in bytes. */
internal const val ABBREVIATION_MAX: Int = 30

/** Type alias centralizing the definition of a time zone abbreviation. */
internal typealias Abbreviation = ArrayStr

internal fun abbreviationNew(s: String): Abbreviation? = ArrayStr.new(ABBREVIATION_MAX, s)

internal fun abbreviationFrom(s: String): Abbreviation = ArrayStr.from(ABBREVIATION_MAX, s)

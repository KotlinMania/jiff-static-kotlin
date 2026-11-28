// port-lint: source shared/util/utf8.rs
package io.github.kotlinmania.jiffstatic.shared.util.utf8

internal sealed class Utf8DecodeStep {
    data class Scalar(
        val codePoint: Int,
        val byteLength: Int,
    ) : Utf8DecodeStep()

    data class InvalidByte(
        val byte: UByte,
    ) : Utf8DecodeStep()
}

/**
 * Decodes the next UTF-8 encoded codepoint from the given byte slice.
 *
 * If no valid encoding of a codepoint exists at the beginning of the
 * given byte slice, then the first byte is returned instead.
 *
 * Returns `null` if and only if the slice `[offset, end)` is empty.
 */
internal fun decode(bytes: ByteArray, offset: Int = 0, end: Int = bytes.size): Utf8DecodeStep? {
    if (offset >= end) {
        return null
    }
    val b0 = bytes[offset].toUByte()
    val b0Int = b0.toInt()
    val len = utf8Len(b0Int) ?: return Utf8DecodeStep.InvalidByte(b0)
    if (offset + len > end) {
        return Utf8DecodeStep.InvalidByte(b0)
    }
    if (len == 1) {
        return Utf8DecodeStep.Scalar(b0Int, 1)
    }
    val b1 = bytes[offset + 1].toUByte().toInt()
    if (len == 2) {
        if (b0Int < 0xC2 || (b1 and 0xC0) != 0x80) {
            return Utf8DecodeStep.InvalidByte(b0)
        }
        val cp = ((b0Int and 0x1F) shl 6) or (b1 and 0x3F)
        return Utf8DecodeStep.Scalar(cp, 2)
    }
    val b2 = bytes[offset + 2].toUByte().toInt()
    if (len == 3) {
        val validSecond =
            when (b0Int) {
                0xE0 -> b1 in 0xA0..0xBF
                0xED -> b1 in 0x80..0x9F
                else -> b1 in 0x80..0xBF
            }
        if (!validSecond || (b2 and 0xC0) != 0x80) {
            return Utf8DecodeStep.InvalidByte(b0)
        }
        val cp = ((b0Int and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
        return Utf8DecodeStep.Scalar(cp, 3)
    }
    val b3 = bytes[offset + 3].toUByte().toInt()
    val validSecond4 =
        when (b0Int) {
            0xF0 -> b1 in 0x90..0xBF
            0xF4 -> b1 in 0x80..0x8F
            else -> b1 in 0x80..0xBF
        }
    if (!validSecond4 || (b2 and 0xC0) != 0x80 || (b3 and 0xC0) != 0x80) {
        return Utf8DecodeStep.InvalidByte(b0)
    }
    val cp =
        ((b0Int and 0x07) shl 18) or
            ((b1 and 0x3F) shl 12) or
            ((b2 and 0x3F) shl 6) or
            (b3 and 0x3F)
    return Utf8DecodeStep.Scalar(cp, 4)
}

/**
 * Decodes an entire [ByteArray] range as strict UTF-8, returning `null` if any
 * invalid UTF-8 sequence is present.
 */
internal fun decodeUtf8Strict(bytes: ByteArray, offset: Int = 0, end: Int = bytes.size): String? {
    val sb = StringBuilder(end - offset)
    var pos = offset
    while (pos < end) {
        when (val step = decode(bytes, pos, end)) {
            null -> break
            is Utf8DecodeStep.InvalidByte -> return null
            is Utf8DecodeStep.Scalar -> {
                appendCodePoint(sb, step.codePoint)
                pos += step.byteLength
            }
        }
    }
    return sb.toString()
}

internal fun appendCodePoint(out: StringBuilder, codePoint: Int) {
    if (codePoint <= 0xFFFF) {
        out.append(codePoint.toChar())
    } else {
        val u = codePoint - 0x10000
        val high = (0xD800 + (u shr 10)).toChar()
        val low = (0xDC00 + (u and 0x3FF)).toChar()
        out.append(high)
        out.append(low)
    }
}

private fun utf8Len(byte: Int): Int? =
    when {
        byte <= 0x7F -> 1
        (byte and 0b1100_0000) == 0b1000_0000 -> null
        byte <= 0b1101_1111 -> 2
        byte <= 0b1110_1111 -> 3
        byte <= 0b1111_0111 -> 4
        else -> null
    }

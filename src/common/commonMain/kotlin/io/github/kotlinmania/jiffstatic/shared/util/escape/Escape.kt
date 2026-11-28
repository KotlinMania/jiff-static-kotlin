// port-lint: source shared/util/escape.rs
package io.github.kotlinmania.jiffstatic.shared.util.escape

import io.github.kotlinmania.jiffstatic.shared.util.utf8.Utf8DecodeStep
import io.github.kotlinmania.jiffstatic.shared.util.utf8.appendCodePoint
import io.github.kotlinmania.jiffstatic.shared.util.utf8.decode

private const val HEX_LOWER: String = "0123456789abcdef"
private const val HEX_UPPER: String = "0123456789ABCDEF"

/**
 * Provides a convenient formatting wrapper for an unsigned byte.
 *
 * Treats the byte as ASCII when printable, and otherwise emits an escape
 * sequence with uppercase hexadecimal digits.
 */
internal class Byte(
    val value: UByte,
) {
    fun fmt(): String {
        val b = value.toInt()
        return when (b) {
            0x20 -> " "
            0x09 -> "\\t"
            0x0A -> "\\n"
            0x0D -> "\\r"
            0x22 -> "\\\""
            0x27 -> "\\'"
            0x5C -> "\\\\"
            in 0x21..0x7E -> b.toChar().toString()
            else -> "\\x${HEX_UPPER[(b shr 4) and 0xF]}${HEX_UPPER[b and 0xF]}"
        }
    }

    override fun toString(): String = fmt()

    fun debugString(): String = "\"${fmt()}\""
}

/**
 * Provides a convenient formatting wrapper for a byte slice.
 *
 * Valid UTF-8 sequences are formatted as characters (with ASCII and control
 * escapes), while invalid UTF-8 bytes are emitted as lowercase hexadecimal
 * escape sequences.
 */
internal class Bytes(
    private val bytes: ByteArray,
    private val offset: Int = 0,
    private val end: Int = bytes.size,
) {
    fun fmt(): String {
        val out = StringBuilder((end - offset).coerceAtLeast(0))
        var pos = offset
        while (pos < end) {
            when (val step = decode(bytes, pos, end)) {
                null -> break
                is Utf8DecodeStep.InvalidByte -> {
                    val b = step.byte.toInt()
                    out.append("\\x")
                    out.append(HEX_LOWER[(b shr 4) and 0xF])
                    out.append(HEX_LOWER[b and 0xF])
                    pos += 1
                }
                is Utf8DecodeStep.Scalar -> {
                    pos += step.byteLength
                    when (val cp = step.codePoint) {
                        0 -> out.append("\\0")
                        in 0x01..0x7F -> appendAsciiEscaped(out, cp)
                        else -> appendUnicodeDebugEscaped(out, cp)
                    }
                }
            }
        }
        return out.toString()
    }

    override fun toString(): String = fmt()

    fun debugString(): String = "\"${fmt()}\""
}

internal fun debugQuoteString(value: String): String {
    val bytes = value.encodeToByteArray()
    val out = StringBuilder(bytes.size + 2)
    out.append('"')
    var pos = 0
    while (pos < bytes.size) {
        when (val step = decode(bytes, pos, bytes.size)) {
            null -> break
            is Utf8DecodeStep.InvalidByte -> {
                val b = step.byte.toInt()
                out.append("\\x")
                out.append(HEX_LOWER[(b shr 4) and 0xF])
                out.append(HEX_LOWER[b and 0xF])
                pos += 1
            }
            is Utf8DecodeStep.Scalar -> {
                pos += step.byteLength
                when (val cp = step.codePoint) {
                    0 -> out.append("\\0")
                    0x09 -> out.append("\\t")
                    0x0A -> out.append("\\n")
                    0x0D -> out.append("\\r")
                    0x22 -> out.append("\\\"")
                    0x5C -> out.append("\\\\")
                    0x27 -> out.append('\'')
                    in 0x20..0x7E -> out.append(cp.toChar())
                    else -> appendUnicodeDebugEscaped(out, cp)
                }
            }
        }
    }
    out.append('"')
    return out.toString()
}

private fun appendAsciiEscaped(out: StringBuilder, b: Int) {
    when (b) {
        0x09 -> out.append("\\t")
        0x0A -> out.append("\\n")
        0x0D -> out.append("\\r")
        0x20 -> out.append(' ')
        0x22 -> out.append("\\\"")
        0x27 -> out.append("\\'")
        0x5C -> out.append("\\\\")
        in 0x21..0x7E -> out.append(b.toChar())
        else -> {
            out.append("\\x")
            out.append(HEX_LOWER[(b shr 4) and 0xF])
            out.append(HEX_LOWER[b and 0xF])
        }
    }
}

private fun appendUnicodeDebugEscaped(out: StringBuilder, cp: Int) {
    if (cp in 0x00..0x1F || cp in 0x7F..0x9F) {
        out.append("\\u{")
        out.append(cp.toString(16))
        out.append('}')
    } else {
        appendCodePoint(out, cp)
    }
}

@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.jiffstatic.shared.crc32

import io.github.kotlinmania.jiffstatic.shared.crc32.table.TABLE
import io.github.kotlinmania.jiffstatic.shared.crc32.table.TABLE16

/**
 * Returns the "masked" CRC32 checksum of the slice using the Castagnoli
 * polynomial.
 *
 * This "masked" checksum is the same one used by the Snappy frame format.
 * Masking is supposed to make the checksum robust with respect to data that
 * contains the checksum itself.
 */
internal fun sum(buf: ByteArray, offset: Int = 0, length: Int = buf.size - offset): UInt {
    val raw = slice16(0u, buf, offset, length)
    return ((raw shr 15) or (raw shl 17)) + 0xA282EAD8u
}

/**
 * Returns the CRC32 checksum of [buf] using the Castagnoli polynomial.
 *
 * This computes the checksum by looking at 16 bytes from the given slice
 * per iteration.
 */
private fun slice16(prev: UInt, buf: ByteArray, offset: Int, length: Int): UInt {
    var crc: UInt = prev.inv()
    var pos = offset
    val end = offset + length
    while (end - pos >= 16) {
        val leWord =
            buf[pos].toUByte().toUInt() or
                (buf[pos + 1].toUByte().toUInt() shl 8) or
                (buf[pos + 2].toUByte().toUInt() shl 16) or
                (buf[pos + 3].toUByte().toUInt() shl 24)
        crc = crc xor leWord
        crc =
            TABLE16[0][buf[pos + 15].toUByte().toInt()] xor
                TABLE16[1][buf[pos + 14].toUByte().toInt()] xor
                TABLE16[2][buf[pos + 13].toUByte().toInt()] xor
                TABLE16[3][buf[pos + 12].toUByte().toInt()] xor
                TABLE16[4][buf[pos + 11].toUByte().toInt()] xor
                TABLE16[5][buf[pos + 10].toUByte().toInt()] xor
                TABLE16[6][buf[pos + 9].toUByte().toInt()] xor
                TABLE16[7][buf[pos + 8].toUByte().toInt()] xor
                TABLE16[8][buf[pos + 7].toUByte().toInt()] xor
                TABLE16[9][buf[pos + 6].toUByte().toInt()] xor
                TABLE16[10][buf[pos + 5].toUByte().toInt()] xor
                TABLE16[11][buf[pos + 4].toUByte().toInt()] xor
                TABLE16[12][((crc shr 24) and 0xFFu).toInt()] xor
                TABLE16[13][((crc shr 16) and 0xFFu).toInt()] xor
                TABLE16[14][((crc shr 8) and 0xFFu).toInt()] xor
                TABLE16[15][(crc and 0xFFu).toInt()]
        pos += 16
    }
    while (pos < end) {
        val b = buf[pos].toUByte().toUInt()
        crc = TABLE[((crc and 0xFFu) xor b).toInt()] xor (crc shr 8)
        pos++
    }
    return crc.inv()
}

// port-lint: source shared/tzif.rs
package io.github.kotlinmania.jiffstatic.shared.tzif

import io.github.kotlinmania.jiffstatic.shared.PosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.Tzif
import io.github.kotlinmania.jiffstatic.shared.TzifDateTime
import io.github.kotlinmania.jiffstatic.shared.TzifFixed
import io.github.kotlinmania.jiffstatic.shared.TzifIndicator
import io.github.kotlinmania.jiffstatic.shared.TzifLocalTimeType
import io.github.kotlinmania.jiffstatic.shared.TzifOwned
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionInfo
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionKind
import io.github.kotlinmania.jiffstatic.shared.TzifTransitions
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionsOwned
import io.github.kotlinmania.jiffstatic.shared.crc32.sum
import io.github.kotlinmania.jiffstatic.shared.posix.nextTransition
import io.github.kotlinmania.jiffstatic.shared.posix.parsePosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.posix.toOffsetInfo
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.Abbreviation
import io.github.kotlinmania.jiffstatic.shared.util.error.Fallible
import io.github.kotlinmania.jiffstatic.shared.util.error.err
import io.github.kotlinmania.jiffstatic.shared.util.escape.debugQuoteString
import io.github.kotlinmania.jiffstatic.shared.util.itime.IOffset
import io.github.kotlinmania.jiffstatic.shared.util.itime.ITimestamp
import io.github.kotlinmania.jiffstatic.shared.util.utf8.decodeUtf8Strict
import io.github.kotlinmania.jiffstatic.shared.util.escape.Byte as EscapeByte
import io.github.kotlinmania.jiffstatic.shared.util.escape.Bytes as EscapeBytes

private const val TIMESTAMP_MIN: Long = -377705023201L
private const val TIMESTAMP_MAX: Long = 253402207200L

private const val OFFSET_MIN: Int = -93599
private const val OFFSET_MAX: Int = 93599

private const val FATTEN_UP_TO_YEAR: Short = 2038
private const val FATTEN_MAX_TRANSITIONS: Int = 300

private const val BYTE_NEWLINE: UByte = 0x0Au
private const val BYTE_NUL: Byte = 0

/**
 * Parses [bytes] as a TZif-formatted file, attaching optional [name] and
 * optionally expanding transitions up to 2038 when [tzFat] is `true`.
 */
internal fun parseTzifOwned(
    name: String?,
    bytes: ByteArray,
    tzFat: Boolean = false,
): Fallible<TzifOwned> {
    val original = ByteSlice(bytes, 0, bytes.size)
    val (header32, afterHeader32) =
        when (val res = Header.parse(4, original)) {
            is Fallible.Ok -> res.value
            is Fallible.Err -> return Fallible.err(err("failed to parse 32-bit header: ${res.error}"))
        }
    val (tzif, rest) =
        if (header32.version == 0u.toUByte()) {
            when (val res = parse32(name, header32, afterHeader32)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        } else {
            when (val res = parse64(name, header32, afterHeader32)) {
                is Fallible.Ok -> res.value
                is Fallible.Err -> return res
            }
        }
    tzif.fatten(tzFat)
    tzif.addCivilDatetimesToTransitions()
    when (val consistency = tzif.verifyPosixTimeZoneConsistency()) {
        is Fallible.Ok -> Unit
        is Fallible.Err -> return consistency
    }
    val tzifRawLen = rest.offset - original.offset
    tzif.fixed.checksum = sum(bytes, 0, tzifRawLen)
    return Fallible.ok(tzif)
}

private fun parse32(
    name: String?,
    header32: Header,
    bytes: ByteSlice,
): Fallible<Pair<TzifOwned, ByteSlice>> {
    val tzif = emptyTzifOwned(name, header32.version)
    var rest =
        when (val r = tzif.parseTransitions(header32, bytes)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseTransitionTypes(header32, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseLocalTimeTypes(header32, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseTimeZoneDesignations(header32, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseLeapSeconds(header32, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseIndicators(header32, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    return Fallible.ok(tzif to rest)
}

private fun parse64(
    name: String?,
    header32: Header,
    bytes: ByteSlice,
): Fallible<Pair<TzifOwned, ByteSlice>> {
    val v1BlockLen =
        when (val r = header32.dataBlockLen()) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val afterV1 =
        when (val r = trySplitAt("V1 TZif data block", bytes, v1BlockLen)) {
            is Fallible.Ok -> r.value.second
            is Fallible.Err -> return r
        }
    val (header64, afterHeader64) =
        when (val r = Header.parse(8, afterV1)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return Fallible.err(err("failed to parse 64-bit header: ${r.error}"))
        }
    val tzif = emptyTzifOwned(name, header64.version)
    var rest =
        when (val r = tzif.parseTransitions(header64, afterHeader64)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseTransitionTypes(header64, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseLocalTimeTypes(header64, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseTimeZoneDesignations(header64, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseLeapSeconds(header64, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseIndicators(header64, rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    rest =
        when (val r = tzif.parseFooter(rest)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    return Fallible.ok(tzif to rest)
}

private fun emptyTzifOwned(name: String?, version: UByte): TzifOwned =
    Tzif(
        fixed =
            TzifFixed(
                name = name,
                version = version,
                checksum = 0u,
                designations = "",
                posixTz = null,
            ),
        types = mutableListOf(),
        transitions =
            TzifTransitions(
                timestamps = mutableListOf(),
                civilStarts = mutableListOf(),
                civilEnds = mutableListOf(),
                infos = mutableListOf(),
            ),
    )

private fun TzifOwned.parseTransitions(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val blockLen =
        when (val r = header.transitionTimesLen()) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val (block, rest) =
        when (val r = trySplitAt("transition times data block", bytes, blockLen)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    transitions.addWithTypeIndex(TIMESTAMP_MIN, 0u)
    var pos = 0
    while (pos < block.size) {
        var timestamp =
            if (header.is32Bit()) {
                fromBeBytesI32(block, pos).toLong()
            } else {
                fromBeBytesI64(block, pos)
            }
        if (timestamp !in TIMESTAMP_MIN..TIMESTAMP_MAX) {
            timestamp = timestamp.coerceIn(TIMESTAMP_MIN, TIMESTAMP_MAX)
        }
        transitions.add(timestamp)
        pos += header.timeSize
    }
    check(pos == block.size)
    return Fallible.ok(rest)
}

private fun TzifOwned.parseTransitionTypes(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val blockLen = header.transitionTypesLen()
    val (block, rest) =
        when (val r = trySplitAt("transition types data block", bytes, blockLen)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    for (i in 0 until block.size) {
        val typeIndex = block[i]
        if (typeIndex.toInt() >= header.tzhTypecnt) {
            return Fallible.err(
                err(
                    "found transition type index $typeIndex, " +
                        "but there are only ${header.tzhTypecnt} local time types",
                ),
            )
        }
        transitions.infos[i + 1].typeIndex = typeIndex
    }
    return Fallible.ok(rest)
}

private fun TzifOwned.parseLocalTimeTypes(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val blockLen =
        when (val r = header.localTimeTypesLen()) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val (block, rest) =
        when (val r = trySplitAt("local time types data block", bytes, blockLen)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    var pos = 0
    while (pos < block.size) {
        val offset = fromBeBytesI32(block, pos)
        if (offset !in OFFSET_MIN..OFFSET_MAX) {
            return Fallible.err(
                err("found local time type with out-of-bounds offset: $offset"),
            )
        }
        val isDst = block[pos + 4] == 1u.toUByte()
        val desigStart = block[pos + 5]
        types.add(
            TzifLocalTimeType(
                offset = offset,
                isDst = isDst,
                designationStart = desigStart,
                designationEnd = desigStart,
                indicator = TzifIndicator.LocalWall,
            ),
        )
        pos += 6
    }
    check(pos == block.size)
    return Fallible.ok(rest)
}

private fun TzifOwned.parseTimeZoneDesignations(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val blockLen = header.timeZoneDesignationsLen()
    val (block, rest) =
        when (val r = trySplitAt("time zone designations data block", bytes, blockLen)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val decoded =
        decodeUtf8Strict(block.array, block.offset, block.end)
            ?: return Fallible.err(
                err(
                    "time zone designations are not valid UTF-8: " +
                        EscapeBytes(block.array, block.offset, block.end).debugString(),
                ),
            )
    fixed.designations = decoded
    for ((i, typ) in types.withIndex()) {
        val start = typ.designationStart.toInt()
        if (start > block.size) {
            return Fallible.err(
                err(
                    "local time type $i has designation index of $start, " +
                        "but cannot be more than ${block.size}",
                ),
            )
        }
        var nulPos = -1
        for (idx in start until block.size) {
            if (block.array[block.offset + idx] == BYTE_NUL) {
                nulPos = idx
                break
            }
        }
        if (nulPos < 0) {
            return Fallible.err(
                err(
                    "local time type $i has designation index of $start, " +
                        "but could not find NUL terminator after it in " +
                        "designations: ${debugQuoteString(fixed.designations)}",
                ),
            )
        }
        if (nulPos > UByte.MAX_VALUE.toInt()) {
            return Fallible.err(
                err(
                    "local time type $i has designation range of " +
                        "$start..$nulPos, but end is too big",
                ),
            )
        }
        typ.designationEnd = nulPos.toUByte()
    }
    return Fallible.ok(rest)
}

private fun TzifOwned.parseLeapSeconds(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val blockLen =
        when (val r = header.leapSecondLen()) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val (block, rest) =
        when (val r = trySplitAt("leap seconds data block", bytes, blockLen)) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val chunkLen = header.timeSize + 4
    check(block.size % chunkLen == 0)
    return Fallible.ok(rest)
}

private fun TzifOwned.parseIndicators(header: Header, bytes: ByteSlice): Fallible<ByteSlice> {
    val (stdWallBytes, afterStdWall) =
        when (val r = trySplitAt("standard/wall indicators data block", bytes, header.standardWallLen())) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    val (utLocalBytes, rest) =
        when (val r = trySplitAt("UT/local indicators data block", afterStdWall, header.utLocalLen())) {
            is Fallible.Ok -> r.value
            is Fallible.Err -> return r
        }
    if (stdWallBytes.isEmpty() && !utLocalBytes.isEmpty()) {
        for (i in 0 until utLocalBytes.size) {
            val byte = utLocalBytes[i]
            if (byte != 0u.toUByte()) {
                return Fallible.err(
                    err(
                        "found UT/local indicator '$byte' for local time " +
                            "type $i, but it must be 0 since all std/wall indicators are 0",
                    ),
                )
            }
        }
    } else if (!stdWallBytes.isEmpty() && utLocalBytes.isEmpty()) {
        for (i in 0 until stdWallBytes.size) {
            val byte = stdWallBytes[i]
            types[i].indicator =
                when (byte.toInt()) {
                    0 -> TzifIndicator.LocalWall
                    1 -> TzifIndicator.LocalStandard
                    else -> {
                        return Fallible.err(
                            err(
                                "found invalid std/wall indicator '$byte' for " +
                                    "local time type $i, it must be 0 or 1",
                            ),
                        )
                    }
                }
        }
    } else if (!stdWallBytes.isEmpty() && !utLocalBytes.isEmpty()) {
        check(stdWallBytes.size == utLocalBytes.size)
        for (i in 0 until stdWallBytes.size) {
            val stdWall = stdWallBytes[i].toInt()
            val utLocal = utLocalBytes[i].toInt()
            types[i].indicator =
                when {
                    stdWall == 0 && utLocal == 0 -> TzifIndicator.LocalWall
                    stdWall == 1 && utLocal == 0 -> TzifIndicator.LocalStandard
                    stdWall == 1 && utLocal == 1 -> TzifIndicator.UTStandard
                    stdWall == 0 && utLocal == 1 -> {
                        return Fallible.err(
                            err(
                                "found illegal ut-wall combination for " +
                                    "local time type $i, only local-wall, " +
                                    "local-standard and ut-standard are allowed",
                            ),
                        )
                    }
                    else -> {
                        return Fallible.err(
                            err(
                                "found illegal std/wall or ut/local value for " +
                                    "local time type $i, each must be 0 or 1",
                            ),
                        )
                    }
                }
        }
    }
    return Fallible.ok(rest)
}

private fun TzifOwned.parseFooter(bytes: ByteSlice): Fallible<ByteSlice> {
    if (bytes.isEmpty()) {
        return Fallible.err(
            err("invalid V2+ TZif footer, expected \\n, but found unexpected end of data"),
        )
    }
    if (bytes[0] != BYTE_NEWLINE) {
        return Fallible.err(
            err(
                "invalid V2+ TZif footer, expected ${EscapeByte(BYTE_NEWLINE).debugString()}, " +
                    "but found ${EscapeByte(bytes[0]).debugString()}",
            ),
        )
    }
    val afterLeadingNl = bytes.splitAt(1).second
    val scanLimit = minOf(afterLeadingNl.size, 1024)
    var nlAt = -1
    for (i in 0 until scanLimit) {
        if (afterLeadingNl[i] == BYTE_NEWLINE) {
            nlAt = i
            break
        }
    }
    if (nlAt < 0) {
        val scanned = EscapeBytes(afterLeadingNl.array, afterLeadingNl.offset, afterLeadingNl.offset + scanLimit)
        return Fallible.err(
            err(
                "invalid V2 TZif footer, could not find ${EscapeByte(BYTE_NEWLINE).debugString()} " +
                    "terminator in: ${scanned.debugString()}",
            ),
        )
    }
    val (footerBody, afterBody) = afterLeadingNl.splitAt(nlAt)
    if (!footerBody.isEmpty()) {
        val posixTz =
            when (val r = parsePosixTimeZone(footerBody.array, footerBody.offset, footerBody.end)) {
                is Fallible.Ok -> r.value
                is Fallible.Err -> return Fallible.err(err("${r.error}"))
            }
        fixed.posixTz = posixTz
    }
    return Fallible.ok(afterBody.splitAt(1).second)
}

private fun TzifOwned.verifyPosixTimeZoneConsistency(): Fallible<Unit> {
    if (transitions.timestamps.size <= 1) {
        return Fallible.ok(Unit)
    }
    val tz = fixed.posixTz ?: return Fallible.ok(Unit)
    val lastTimestamp = transitions.timestamps.last()
    val typeIndex =
        transitions.infos
            .last()
            .typeIndex
            .toInt()
    val typ = types[typeIndex]
    val (ioff, abbrev, isDst) = tz.toOffsetInfo(ITimestamp.fromSecond(lastTimestamp))
    if (ioff.second != typ.offset) {
        return Fallible.err(
            err(
                "expected last transition to have DST offset " +
                    "of ${typ.offset}, but got ${ioff.second} " +
                    "according to POSIX TZ string $tz",
            ),
        )
    }
    if (isDst != typ.isDst) {
        return Fallible.err(
            err(
                "expected last transition to have is_dst=${typ.isDst}, " +
                    "but got is_dst=$isDst according to POSIX TZ string $tz",
            ),
        )
    }
    val expectedAbbrev = designation(typ)
    if (abbrev != expectedAbbrev) {
        return Fallible.err(
            err(
                "expected last transition to have designation=$expectedAbbrev, " +
                    "but got designation=$abbrev according to POSIX TZ string $tz",
            ),
        )
    }
    return Fallible.ok(Unit)
}

private fun TzifOwned.addCivilDatetimesToTransitions() {
    fun toDatetime(timestamp: Long, offset: Int): TzifDateTime {
        val its = ITimestamp(second = timestamp, nanosecond = 0)
        val ioff = IOffset(second = offset)
        val dt = its.toDatetime(ioff)
        return TzifDateTime.new(
            dt.date.year,
            dt.date.month,
            dt.date.day,
            dt.time.hour,
            dt.time.minute,
            dt.time.second,
        )
    }

    for (i in transitions.timestamps.indices) {
        val timestamp = transitions.timestamps[i]
        val offset = types[transitions.infos[i].typeIndex.toInt()].offset
        val prevIdx = if (i > 0) i - 1 else 0
        val prevOffset = types[transitions.infos[prevIdx].typeIndex.toInt()].offset
        when {
            prevOffset == offset -> {
                transitions.infos[i].kind = TzifTransitionKind.Unambiguous
                transitions.civilStarts[i] = toDatetime(timestamp, prevOffset)
            }
            prevOffset < offset -> {
                transitions.infos[i].kind = TzifTransitionKind.Gap
                transitions.civilStarts[i] = toDatetime(timestamp, prevOffset)
                transitions.civilEnds[i] = toDatetime(timestamp, offset)
            }
            else -> {
                transitions.infos[i].kind = TzifTransitionKind.Fold
                transitions.civilStarts[i] = toDatetime(timestamp, offset)
                transitions.civilEnds[i] = toDatetime(timestamp, prevOffset)
            }
        }
    }
}

private fun TzifOwned.fatten(tzFat: Boolean) {
    if (!tzFat) {
        return
    }
    val posixTz = fixed.posixTz ?: return
    val last = transitions.timestamps.last()
    var i = 0
    var prev = ITimestamp.fromSecond(last)
    while (true) {
        if (i > FATTEN_MAX_TRANSITIONS) {
            return
        }
        i += 1
        prev = addTransition(posixTz, prev) ?: break
    }
}

private fun TzifOwned.addTransition(
    posixTz: PosixTimeZone<Abbreviation>,
    prev: ITimestamp,
): ITimestamp? {
    val next = posixTz.nextTransition(prev) ?: return null
    if (next.timestamp
            .toDatetime(IOffset.UTC)
            .date.year >= FATTEN_UP_TO_YEAR
    ) {
        return null
    }
    val typeIndex = findOrCreateLocalTimeType(next.offset, next.abbrev, next.isDst) ?: return null
    transitions.addWithTypeIndex(next.timestamp.second, typeIndex)
    return next.timestamp
}

private fun TzifOwned.findOrCreateLocalTimeType(
    offset: IOffset,
    abbrev: String,
    isDst: Boolean,
): UByte? {
    for ((i, typ) in types.withIndex()) {
        if (offset.second == typ.offset && abbrev == designation(typ) && isDst == typ.isDst) {
            return if (i <= UByte.MAX_VALUE.toInt()) i.toUByte() else null
        }
    }
    if (types.size > UByte.MAX_VALUE.toInt()) {
        return null
    }
    val idx = types.size.toUByte()
    val (desigStart, desigEnd) = findOrCreateDesignation(abbrev) ?: return null
    types.add(
        TzifLocalTimeType(
            offset = offset.second,
            isDst = isDst,
            designationStart = desigStart,
            designationEnd = desigEnd,
            indicator = TzifIndicator.LocalWall,
        ),
    )
    return idx
}

private fun TzifOwned.findOrCreateDesignation(needle: String): Pair<UByte, UByte>? {
    val utf8 = fixed.designations.encodeToByteArray()
    val needleUtf8 = needle.encodeToByteArray()
    var start = 0
    while (start < utf8.size) {
        var nulPos = -1
        for (i in start until utf8.size) {
            if (utf8[i] == BYTE_NUL) {
                nulPos = i
                break
            }
        }
        if (nulPos < 0) {
            break
        }
        val candidate = utf8.decodeToString(start, nulPos)
        if (needle == candidate) {
            if (start > UByte.MAX_VALUE.toInt() || nulPos > UByte.MAX_VALUE.toInt()) {
                return null
            }
            return start.toUByte() to nulPos.toUByte()
        }
        start = nulPos + 1
    }
    val end = start + needleUtf8.size
    if (start > UByte.MAX_VALUE.toInt() || end > UByte.MAX_VALUE.toInt()) {
        return null
    }
    fixed.designations = fixed.designations + needle + "\u0000"
    return start.toUByte() to end.toUByte()
}

internal fun TzifOwned.designation(typ: TzifLocalTimeType): String {
    val utf8 = fixed.designations.encodeToByteArray()
    return utf8.decodeToString(typ.designationStart.toInt(), typ.designationEnd.toInt())
}

private fun TzifTransitionsOwned.add(timestamp: Long) {
    addWithTypeIndex(timestamp, 0u)
}

private fun TzifTransitionsOwned.addWithTypeIndex(timestamp: Long, typeIndex: UByte) {
    timestamps.add(timestamp)
    civilStarts.add(TzifDateTime.ZERO)
    civilEnds.add(TzifDateTime.ZERO)
    infos.add(TzifTransitionInfo(typeIndex = typeIndex, kind = TzifTransitionKind.Unambiguous))
}

private data class Header(
    val timeSize: Int,
    val version: UByte,
    val tzhTtisutcnt: Int,
    val tzhTtisstdcnt: Int,
    val tzhLeapcnt: Int,
    val tzhTimecnt: Int,
    val tzhTypecnt: Int,
    val tzhCharcnt: Int,
) {
    fun is32Bit(): Boolean = timeSize == 4

    fun dataBlockLen(): Fallible<Int> {
        val a =
            when (val r = transitionTimesLen()) {
                is Fallible.Ok -> r.value.toLong()
                is Fallible.Err -> return r
            }
        val b = transitionTypesLen().toLong()
        val c =
            when (val r = localTimeTypesLen()) {
                is Fallible.Ok -> r.value.toLong()
                is Fallible.Err -> return r
            }
        val d = timeZoneDesignationsLen().toLong()
        val e =
            when (val r = leapSecondLen()) {
                is Fallible.Ok -> r.value.toLong()
                is Fallible.Err -> return r
            }
        val f = standardWallLen().toLong()
        val g = utLocalLen().toLong()
        val sum = a + b + c + d + e + f + g
        if (sum > Int.MAX_VALUE.toLong()) {
            return Fallible.err(err("length of data block in V$version tzfile is too big"))
        }
        return Fallible.ok(sum.toInt())
    }

    fun transitionTimesLen(): Fallible<Int> {
        val prod = tzhTimecnt.toLong() * timeSize.toLong()
        if (prod > Int.MAX_VALUE.toLong()) {
            return Fallible.err(err("tzh_timecnt value $tzhTimecnt is too big"))
        }
        return Fallible.ok(prod.toInt())
    }

    fun transitionTypesLen(): Int = tzhTimecnt

    fun localTimeTypesLen(): Fallible<Int> {
        val prod = tzhTypecnt.toLong() * 6L
        if (prod > Int.MAX_VALUE.toLong()) {
            return Fallible.err(err("tzh_typecnt value $tzhTypecnt is too big"))
        }
        return Fallible.ok(prod.toInt())
    }

    fun timeZoneDesignationsLen(): Int = tzhCharcnt

    fun leapSecondLen(): Fallible<Int> {
        val recordLen = timeSize.toLong() + 4L
        val prod = tzhLeapcnt.toLong() * recordLen
        if (prod > Int.MAX_VALUE.toLong()) {
            return Fallible.err(err("tzh_leapcnt value $tzhLeapcnt is too big"))
        }
        return Fallible.ok(prod.toInt())
    }

    fun standardWallLen(): Int = tzhTtisstdcnt

    fun utLocalLen(): Int = tzhTtisutcnt

    companion object {
        fun parse(timeSize: Int, bytes: ByteSlice): Fallible<Pair<Header, ByteSlice>> {
            check(timeSize == 4 || timeSize == 8) { "time size must be 4 or 8" }
            if (bytes.size < 44) {
                return Fallible.err(err("invalid header: too short"))
            }
            if (bytes[0] != 0x54u.toUByte() ||
                bytes[1] != 0x5Au.toUByte() ||
                bytes[2] != 0x69u.toUByte() ||
                bytes[3] != 0x66u.toUByte()
            ) {
                return Fallible.err(err("invalid header: magic bytes mismatch"))
            }
            val version = bytes[4]
            val tzhTtisutcnt =
                when (val r = fromBeBytesU32ToInt(bytes, 20)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_ttisutcnt: ${r.error}"))
                }
            val tzhTtisstdcnt =
                when (val r = fromBeBytesU32ToInt(bytes, 24)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_ttisstdcnt: ${r.error}"))
                }
            val tzhLeapcnt =
                when (val r = fromBeBytesU32ToInt(bytes, 28)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_leapcnt: ${r.error}"))
                }
            val tzhTimecnt =
                when (val r = fromBeBytesU32ToInt(bytes, 32)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_timecnt: ${r.error}"))
                }
            val tzhTypecnt =
                when (val r = fromBeBytesU32ToInt(bytes, 36)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_typecnt: ${r.error}"))
                }
            val tzhCharcnt =
                when (val r = fromBeBytesU32ToInt(bytes, 40)) {
                    is Fallible.Ok -> r.value
                    is Fallible.Err -> return Fallible.err(err("failed to parse tzh_charcnt: ${r.error}"))
                }

            if (tzhTtisutcnt != 0 && tzhTtisutcnt != tzhTypecnt) {
                return Fallible.err(
                    err(
                        "expected tzh_ttisutcnt=$tzhTtisutcnt to be zero " +
                            "or equal to tzh_typecnt=$tzhTypecnt",
                    ),
                )
            }
            if (tzhTtisstdcnt != 0 && tzhTtisstdcnt != tzhTypecnt) {
                return Fallible.err(
                    err(
                        "expected tzh_ttisstdcnt=$tzhTtisstdcnt to be zero " +
                            "or equal to tzh_typecnt=$tzhTypecnt",
                    ),
                )
            }
            if (tzhTypecnt < 1) {
                return Fallible.err(err("expected tzh_typecnt=$tzhTypecnt to be at least 1"))
            }
            if (tzhCharcnt < 1) {
                return Fallible.err(err("expected tzh_charcnt=$tzhCharcnt to be at least 1"))
            }

            val header =
                Header(
                    timeSize = timeSize,
                    version = version,
                    tzhTtisutcnt = tzhTtisutcnt,
                    tzhTtisstdcnt = tzhTtisstdcnt,
                    tzhLeapcnt = tzhLeapcnt,
                    tzhTimecnt = tzhTimecnt,
                    tzhTypecnt = tzhTypecnt,
                    tzhCharcnt = tzhCharcnt,
                )
            return Fallible.ok(header to bytes.splitAt(44).second)
        }
    }
}

private data class ByteSlice(
    val array: ByteArray,
    val offset: Int,
    val end: Int,
) {
    val size: Int get() = end - offset

    fun isEmpty(): Boolean = size == 0

    operator fun get(index: Int): UByte = array[offset + index].toUByte()

    fun splitAt(at: Int): Pair<ByteSlice, ByteSlice> =
        ByteSlice(array, offset, offset + at) to ByteSlice(array, offset + at, end)
}

private fun trySplitAt(
    what: String,
    bytes: ByteSlice,
    at: Int,
): Fallible<Pair<ByteSlice, ByteSlice>> =
    if (at > bytes.size) {
        Fallible.err(
            err("expected at least $at bytes for $what, but found only ${bytes.size} bytes"),
        )
    } else {
        Fallible.ok(bytes.splitAt(at))
    }

private fun fromBeBytesU32ToInt(bytes: ByteSlice, pos: Int): Fallible<Int> {
    val n = fromBeBytesU32(bytes, pos)
    if (n > Int.MAX_VALUE.toUInt()) {
        return Fallible.err(err("failed to parse integer $n (too big, max allowed is ${Int.MAX_VALUE}"))
    }
    return Fallible.ok(n.toInt())
}

private fun fromBeBytesU32(bytes: ByteSlice, pos: Int): UInt =
    (bytes[pos].toUInt() shl 24) or
        (bytes[pos + 1].toUInt() shl 16) or
        (bytes[pos + 2].toUInt() shl 8) or
        bytes[pos + 3].toUInt()

private fun fromBeBytesI32(bytes: ByteSlice, pos: Int): Int =
    fromBeBytesU32(bytes, pos).toInt()

private fun fromBeBytesI64(bytes: ByteSlice, pos: Int): Long {
    val hi = fromBeBytesU32(bytes, pos).toULong()
    val lo = fromBeBytesU32(bytes, pos + 4).toULong()
    return ((hi shl 32) or lo).toLong()
}

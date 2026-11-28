package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.jiffstatic.shared.TzifDateTime
import io.github.kotlinmania.jiffstatic.shared.TzifIndicator
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionKind
import io.github.kotlinmania.jiffstatic.shared.crc32.sum
import io.github.kotlinmania.jiffstatic.shared.posix.nextTransition
import io.github.kotlinmania.jiffstatic.shared.posix.parsePosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.posix.previousTransition
import io.github.kotlinmania.jiffstatic.shared.posix.toAmbiguousKind
import io.github.kotlinmania.jiffstatic.shared.posix.toOffset
import io.github.kotlinmania.jiffstatic.shared.tzif.designation
import io.github.kotlinmania.jiffstatic.shared.tzif.parseTzifOwned
import io.github.kotlinmania.jiffstatic.shared.util.itime.IAmbiguousOffset
import io.github.kotlinmania.jiffstatic.shared.util.itime.IDate
import io.github.kotlinmania.jiffstatic.shared.util.itime.IOffset
import io.github.kotlinmania.procmacro.isAvailable
import io.github.kotlinmania.procmacro2.TokenStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.kotlinmania.jiffstatic.shared.util.escape.Byte as EscapeByte
import io.github.kotlinmania.jiffstatic.shared.util.escape.Bytes as EscapeBytes
import io.github.kotlinmania.jifftzdb.get as lookupTzdb
import io.github.kotlinmania.procmacro.TokenStream as ProcMacroTokenStream

class JiffStaticMacroTest {
    @Test
    fun getExpandsBundledTimeZonesAndCanonicalizesCase() {
        val ny = expandGet("\"america/new_york\"")
        assertTrue(ny.isSuccess)
        assertNull(ny.error)
        val source = checkNotNull(ny.source)
        assertTrue(source.contains("jiff :: tz :: TimeZone :: __internal_from_tzif") || source.contains("__internal_from_tzif"))
        assertTrue(source.contains("TzifStatic"))
        assertTrue(source.contains("\"America/New_York\""))
        assertTrue(source.contains("PosixTimeZone"))
        assertTrue(source.contains("\"EST\""))
        assertTrue(source.contains("\"EDT\""))

        val trailingComma = expandGet("\"Europe/Zurich\",")
        assertTrue(trailingComma.isSuccess)
        assertTrue(checkNotNull(trailingComma.source).contains("\"Europe/Zurich\""))

        val honolulu = expandGet("\"Pacific/Honolulu\"")
        assertTrue(honolulu.isSuccess)
        val honoluluSource = checkNotNull(honolulu.source)
        assertTrue(honoluluSource.contains("\"Pacific/Honolulu\""))
        assertTrue(honoluluSource.contains("\"HST\""))
    }

    @Test
    fun procMacroDescriptorsAndProcMacro2EntryPointsWork() {
        val getRef: (ProcMacroTokenStream) -> ProcMacroTokenStream = ::get
        val includeRef: (ProcMacroTokenStream) -> ProcMacroTokenStream = ::include
        assertNotNull(getRef)
        assertNotNull(includeRef)
        assertTrue(isAvailable())

        val tokens2 = checkNotNull(TokenStream.fromString("\"UTC\"").value)
        val result2 = get2(tokens2)
        assertTrue(result2.isSuccess)
        assertNull(result2.error)
        val rendered2 = checkNotNull(result2.value).toString()
        val expanded = expandGet("\"UTC\"")
        assertTrue(expanded.isSuccess)
        assertEquals(rendered2, expanded.source)
        assertTrue(rendered2.contains("\"UTC\""))
    }

    @Test
    fun reportsDiagnosticsOnUnknownZoneAndInvalidArguments() {
        val unknown = expandGet("\"America/No_Such_Zone\"")
        assertFalse(unknown.isSuccess)
        assertNull(unknown.source)
        assertTrue(checkNotNull(unknown.error).contains("could not find time zone `America/No_Such_Zone`"))

        val badTokens = checkNotNull(TokenStream.fromString("\"America/No_Such_Zone\"").value)
        val badResult = get2(badTokens)
        assertFalse(badResult.isSuccess)
        assertNull(badResult.value)
        val compileErr = checkNotNull(badResult.error).toCompileError().toString()
        assertTrue(compileErr.contains("compile_error"))

        val missingZoneinfo = expandInclude("\"/var/empty/custom.tzif\"")
        assertFalse(missingZoneinfo.isSuccess)
        assertTrue(checkNotNull(missingZoneinfo.error).contains("could not find `zoneinfo` in path"))

        val nonLiteral = expandGet("42")
        assertFalse(nonLiteral.isSuccess)
        assertNotNull(nonLiteral.error)

        val lexErrGet = expandGet("\"unterminated")
        assertFalse(lexErrGet.isSuccess)
        assertNotNull(lexErrGet.error)

        val lexErrInclude = expandInclude("\"unterminated")
        assertFalse(lexErrInclude.isSuccess)
        assertNotNull(lexErrInclude.error)
    }

    @Test
    fun tzifParsingFatteningAndChecksumMatchUpstreamInvariants() {
        val entry = checkNotNull(lookupTzdb("America/New_York"))
        val slim = parseTzifOwned(entry.canonicalName, entry.data, tzFat = false).unwrap()
        val fat = parseTzifOwned(entry.canonicalName, entry.data, tzFat = true).unwrap()

        assertEquals("America/New_York", slim.fixed.name)
        assertEquals(slim.fixed.checksum, fat.fixed.checksum)
        assertEquals(sum(entry.data), slim.fixed.checksum)
        assertTrue(fat.transitions.timestamps.size >= slim.transitions.timestamps.size)
        assertTrue(slim.types.any { slim.designation(it) == "EST" && it.offset == -18_000 && !it.isDst })
        assertTrue(slim.types.any { slim.designation(it) == "EDT" && it.offset == -14_400 && it.isDst })
        assertTrue(slim.transitions.infos.any { it.kind == TzifTransitionKind.Gap })
        assertTrue(slim.transitions.infos.any { it.kind == TzifTransitionKind.Fold })

        val utStandardTzif =
            byteArrayOf(
                0x54,
                0x5A,
                0x69,
                0x66, // "TZif"
                0x00, // V1
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0, // reserved
                0,
                0,
                0,
                1, // tzh_ttisutcnt = 1
                0,
                0,
                0,
                1, // tzh_ttisstdcnt = 1
                0,
                0,
                0,
                0, // tzh_leapcnt = 0
                0,
                0,
                0,
                0, // tzh_timecnt = 0
                0,
                0,
                0,
                1, // tzh_typecnt = 1
                0,
                0,
                0,
                4, // tzh_charcnt = 4
                0,
                0,
                0,
                0,
                0,
                0, // local time type: offset=0, is_dst=0, idx=0
                0x55,
                0x54,
                0x43,
                0x00, // "UTC\0"
                1, // std/wall = 1
                1, // ut/local = 1 -> UTStandard
            )
        val parsedUtStd = parseTzifOwned("Custom/UTC", utStandardTzif).unwrap()
        assertEquals(listOf(TzifIndicator.UTStandard), parsedUtStd.types.map { it.indicator })
        assertTrue(parsedUtStd.quote().toString().contains("UTStandard"))

        val loaded = Include.fromBytesWithId("America/New_York", "memory:ny", entry.data)
        assertTrue(loaded is MacroLoadOutcome.Ok)
        val quoted = loaded.value.quote().toString()
        assertTrue(quoted.contains("\"America/New_York\""))
    }

    @Test
    fun crc32DateTimePackingEscapeAndPosixTransitionsWork() {
        assertEquals(0xA282EAD8u, sum(byteArrayOf()))
        val checkBytes = "12345678901234567890".encodeToByteArray()
        val whole = sum(checkBytes)
        val sub = sum(byteArrayOf(0) + checkBytes + byteArrayOf(0), 1, checkBytes.size)
        assertEquals(whole, sub)

        val packedNeg = TzifDateTime.new(-9999, 1, 2, 1, 59, 59)
        val packedPos = TzifDateTime.new(2024, 11, 3, 2, 0, 0)
        assertEquals((-9999).toShort(), packedNeg.year())
        assertEquals(1.toByte(), packedNeg.month())
        assertEquals(2.toByte(), packedNeg.day())
        assertEquals(1.toByte(), packedNeg.hour())
        assertEquals(59.toByte(), packedNeg.minute())
        assertEquals(59.toByte(), packedNeg.second())
        assertTrue(packedNeg < packedPos)

        assertEquals("\"\\n\"", EscapeByte(0x0Au).debugString())
        assertEquals("\"\\xFF\"", EscapeByte(0xFFu).debugString())
        assertEquals("\"a\\xffb\"", EscapeBytes(byteArrayOf('a'.code.toByte(), 0xFF.toByte(), 'b'.code.toByte())).debugString())

        val nyPosix = parsePosixTimeZone("EST5EDT,M3.2.0,M11.1.0").unwrap()
        val gap = nyPosix.toAmbiguousKind(IDate(2024, 3, 10).at(2, 30, 0, 0))
        assertEquals(IAmbiguousOffset.Gap(IOffset(-18_000), IOffset(-14_400)), gap)
        val fold = nyPosix.toAmbiguousKind(IDate(2024, 11, 3).at(1, 30, 0, 0))
        assertEquals(IAmbiguousOffset.Fold(IOffset(-14_400), IOffset(-18_000)), fold)

        val janTs = IDate(2024, 1, 15).at(12, 0, 0, 0).toTimestamp(IOffset.UTC)
        assertEquals(IOffset(-18_000), nyPosix.toOffset(janTs))
        val next = checkNotNull(nyPosix.nextTransition(janTs))
        assertTrue(next.isDst)
        assertEquals("EDT", next.abbrev)
        val prev = checkNotNull(nyPosix.previousTransition(next.timestamp))
        assertFalse(prev.isDst)
        assertEquals("EST", prev.abbrev)
    }
}

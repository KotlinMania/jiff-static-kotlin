package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.jiffstatic.shared.PosixDay
import io.github.kotlinmania.jiffstatic.shared.PosixDayTime
import io.github.kotlinmania.jiffstatic.shared.PosixDst
import io.github.kotlinmania.jiffstatic.shared.PosixOffset
import io.github.kotlinmania.jiffstatic.shared.PosixRule
import io.github.kotlinmania.jiffstatic.shared.PosixTime
import io.github.kotlinmania.jiffstatic.shared.PosixTimeZone
import io.github.kotlinmania.jiffstatic.shared.TzifDateTime
import io.github.kotlinmania.jiffstatic.shared.TzifFixed
import io.github.kotlinmania.jiffstatic.shared.TzifIndicator
import io.github.kotlinmania.jiffstatic.shared.TzifLocalTimeType
import io.github.kotlinmania.jiffstatic.shared.TzifOwned
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionInfo
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionKind
import io.github.kotlinmania.jiffstatic.shared.TzifTransitionsOwned
import io.github.kotlinmania.jiffstatic.shared.util.arraystr.Abbreviation
import io.github.kotlinmania.procmacro2.Literal
import io.github.kotlinmania.procmacro2.TokenStream
import io.github.kotlinmania.quote.quote

internal fun TzifOwned.quote(): TokenStream {
    val fixedTokens = fixed.quote()
    val typeTokens = types.map { it.quote() }
    val transitionsTokens = transitions.quote()
    return quote(
        """
        {
            static TZ: jiff::tz::TimeZone =
                jiff::tz::TimeZone::__internal_from_tzif(
                    &jiff::shared::TzifStatic {
                        fixed: #fixed,
                        types: &[#(#types),*],
                        transitions: #transitions,
                    }.into_jiff()
                );
            unsafe { TZ.copy() }
        }
        """.trimIndent(),
        "fixed" to fixedTokens,
        "types" to typeTokens,
        "transitions" to transitionsTokens,
    )
}

internal fun TzifFixed<String, Abbreviation>.quote(): TokenStream {
    val nameTokens = Literal.string(checkNotNull(name))
    val versionTokens = Literal.u8Suffixed(version)
    val checksumTokens = Literal.u32Suffixed(checksum)
    val designationsTokens = Literal.string(designations)
    val posixTzTokens =
        posixTz?.let { tz ->
            quote("Some(#tz)", "tz" to tz.quote())
        } ?: quote("None")
    return quote(
        """
        jiff::shared::TzifFixed {
            name: Some(#name),
            version: #version,
            checksum: #checksum,
            designations: #designations,
            posix_tz: #posixTz,
        }
        """.trimIndent(),
        "name" to nameTokens,
        "version" to versionTokens,
        "checksum" to checksumTokens,
        "designations" to designationsTokens,
        "posixTz" to posixTzTokens,
    )
}

internal fun TzifTransitionsOwned.quote(): TokenStream {
    val timestampTokens = timestamps.map { quoteSignedI64(it) }
    val civilStartTokens = civilStarts.map { it.quote() }
    val civilEndTokens = civilEnds.map { it.quote() }
    val infoTokens = infos.map { it.quote() }
    return quote(
        """
        jiff::shared::TzifTransitions {
            timestamps: &[#(#timestamps),*],
            civil_starts: &[#(#civilStarts),*],
            civil_ends: &[#(#civilEnds),*],
            infos: &[#(#infos),*],
        }
        """.trimIndent(),
        "timestamps" to timestampTokens,
        "civilStarts" to civilStartTokens,
        "civilEnds" to civilEndTokens,
        "infos" to infoTokens,
    )
}

internal fun TzifLocalTimeType.quote(): TokenStream {
    val offsetTokens = quoteSignedI32(offset)
    val desigStartTokens = Literal.u8Suffixed(designationStart)
    val desigEndTokens = Literal.u8Suffixed(designationEnd)
    val indicatorTokens = indicator.quote()
    return quote(
        """
        jiff::shared::TzifLocalTimeType {
            offset: #offset,
            is_dst: #isDst,
            designation: (#desigStart, #desigEnd),
            indicator: #indicator,
        }
        """.trimIndent(),
        "offset" to offsetTokens,
        "isDst" to isDst,
        "desigStart" to desigStartTokens,
        "desigEnd" to desigEndTokens,
        "indicator" to indicatorTokens,
    )
}

internal fun TzifIndicator.quote(): TokenStream =
    when (this) {
        TzifIndicator.LocalWall -> quote("jiff::shared::TzifIndicator::LocalWall")
        TzifIndicator.LocalStandard -> quote("jiff::shared::TzifIndicator::LocalStandard")
        TzifIndicator.UTStandard -> quote("jiff::shared::TzifIndicator::UTStandard")
    }

internal fun TzifTransitionInfo.quote(): TokenStream {
    val typeIndexTokens = Literal.u8Suffixed(typeIndex)
    val kindTokens = kind.quote()
    return quote(
        """
        jiff::shared::TzifTransitionInfo {
            type_index: #typeIndex,
            kind: #kind,
        }
        """.trimIndent(),
        "typeIndex" to typeIndexTokens,
        "kind" to kindTokens,
    )
}

internal fun TzifTransitionKind.quote(): TokenStream =
    when (this) {
        TzifTransitionKind.Unambiguous -> quote("jiff::shared::TzifTransitionKind::Unambiguous")
        TzifTransitionKind.Gap -> quote("jiff::shared::TzifTransitionKind::Gap")
        TzifTransitionKind.Fold -> quote("jiff::shared::TzifTransitionKind::Fold")
    }

internal fun TzifDateTime.quote(): TokenStream =
    quote(
        """
        jiff::shared::TzifDateTime::new(
            #year,
            #month,
            #day,
            #hour,
            #minute,
            #second,
        )
        """.trimIndent(),
        "year" to quoteSignedI16(year()),
        "month" to quoteSignedI8(month()),
        "day" to quoteSignedI8(day()),
        "hour" to quoteSignedI8(hour()),
        "minute" to quoteSignedI8(minute()),
        "second" to quoteSignedI8(second()),
    )

internal fun PosixTimeZone<Abbreviation>.quote(): TokenStream {
    val stdAbbrevTokens = Literal.string(stdAbbrev.asStr())
    val stdOffsetTokens = stdOffset.quote()
    val dstTokens =
        dst?.let { d ->
            quote("Some(#dst)", "dst" to d.quote())
        } ?: quote("None")
    return quote(
        """
        jiff::shared::PosixTimeZone {
            std_abbrev: #stdAbbrev,
            std_offset: #stdOffset,
            dst: #dst,
        }
        """.trimIndent(),
        "stdAbbrev" to stdAbbrevTokens,
        "stdOffset" to stdOffsetTokens,
        "dst" to dstTokens,
    )
}

internal fun PosixDst<Abbreviation>.quote(): TokenStream {
    val abbrevTokens = Literal.string(abbrev.asStr())
    val offsetTokens = offset.quote()
    val ruleTokens = rule.quote()
    return quote(
        """
        jiff::shared::PosixDst {
            abbrev: #abbrev,
            offset: #offset,
            rule: #rule,
        }
        """.trimIndent(),
        "abbrev" to abbrevTokens,
        "offset" to offsetTokens,
        "rule" to ruleTokens,
    )
}

internal fun PosixRule.quote(): TokenStream =
    quote(
        "jiff::shared::PosixRule { start: #start, end: #end }",
        "start" to start.quote(),
        "end" to end.quote(),
    )

internal fun PosixDayTime.quote(): TokenStream =
    quote(
        "jiff::shared::PosixDayTime { date: #date, time: #time }",
        "date" to date.quote(),
        "time" to time.quote(),
    )

internal fun PosixDay.quote(): TokenStream =
    when (this) {
        is PosixDay.JulianOne -> {
            quote("jiff::shared::PosixDay::JulianOne(#day)", "day" to quoteSignedI16(day))
        }
        is PosixDay.JulianZero -> {
            quote("jiff::shared::PosixDay::JulianZero(#day)", "day" to quoteSignedI16(day))
        }
        is PosixDay.WeekdayOfMonth -> {
            quote(
                """
                jiff::shared::PosixDay::WeekdayOfMonth {
                    month: #month,
                    week: #week,
                    weekday: #weekday,
                }
                """.trimIndent(),
                "month" to quoteSignedI8(month),
                "week" to quoteSignedI8(week),
                "weekday" to quoteSignedI8(weekday),
            )
        }
    }

internal fun PosixTime.quote(): TokenStream =
    quote(
        "jiff::shared::PosixTime { second: #second }",
        "second" to quoteSignedI32(second),
    )

internal fun PosixOffset.quote(): TokenStream =
    quote(
        "jiff::shared::PosixOffset { second: #second }",
        "second" to quoteSignedI32(second),
    )

private fun quoteSignedI8(value: Byte): Literal = Literal.i8Suffixed(value)

private fun quoteSignedI16(value: Short): Literal = Literal.i16Suffixed(value)

private fun quoteSignedI32(value: Int): Literal = Literal.i32Suffixed(value)

private fun quoteSignedI64(value: Long): Literal = Literal.i64Suffixed(value)

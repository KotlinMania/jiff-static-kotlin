package io.github.kotlinmania.jiffstatic.shared

import io.github.kotlinmania.jiffstatic.shared.util.arraystr.Abbreviation

/** Heap-backed TZif time zone representation. */
internal typealias TzifOwned =
    Tzif<
        String,
        Abbreviation,
        MutableList<TzifLocalTimeType>,
        MutableList<Long>,
        MutableList<TzifDateTime>,
        MutableList<TzifDateTime>,
        MutableList<TzifTransitionInfo>,
    >

/** Heap-backed TZif transition columns. */
internal typealias TzifTransitionsOwned =
    TzifTransitions<
        MutableList<Long>,
        MutableList<TzifDateTime>,
        MutableList<TzifDateTime>,
        MutableList<TzifTransitionInfo>,
    >

internal data class Tzif<STR, ABBREV, TYPES, TIMESTAMPS, STARTS, ENDS, INFOS>(
    var fixed: TzifFixed<STR, ABBREV>,
    val types: TYPES,
    val transitions: TzifTransitions<TIMESTAMPS, STARTS, ENDS, INFOS>,
)

internal data class TzifFixed<STR, ABBREV>(
    val name: STR?,
    val version: UByte,
    var checksum: UInt,
    var designations: STR,
    var posixTz: PosixTimeZone<ABBREV>?,
)

internal data class TzifLocalTimeType(
    val offset: Int,
    val isDst: Boolean,
    var designationStart: UByte,
    var designationEnd: UByte,
    var indicator: TzifIndicator,
)

internal enum class TzifIndicator {
    LocalWall,
    LocalStandard,
    UTStandard,
}

/** Column-oriented transitions in TZif data. */
internal data class TzifTransitions<TIMESTAMPS, STARTS, ENDS, INFOS>(
    val timestamps: TIMESTAMPS,
    val civilStarts: STARTS,
    val civilEnds: ENDS,
    val infos: INFOS,
)

internal data class TzifTransitionInfo(
    var typeIndex: UByte,
    var kind: TzifTransitionKind,
)

internal enum class TzifTransitionKind {
    Unambiguous,
    Gap,
    Fold,
}

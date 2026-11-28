package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.procmacro.TokenStream
import io.github.kotlinmania.syn.ParseMacroSynResult
import io.github.kotlinmania.syn.parseMacroInput

/**
 * Procedural macro entry point that reads TZif data from a file path and emits
 * Rust tokens constructing a static `jiff::tz::TimeZone`.
 *
 * Accepts either `"path/to/zoneinfo/Region/City"` or `"path/to/tzfile", "Region/City"`,
 * with an optional trailing comma.
 */
public fun include(input: TokenStream): TokenStream =
    when (val parsed = parseMacroInput(input, Include::parse)) {
        is ParseMacroSynResult.Success -> parsed.value.quote().intoProcMacro()
        is ParseMacroSynResult.CompileError -> parsed.tokens
    }

/**
 * Procedural macro entry point that looks up TZif data by IANA time zone
 * identifier in the bundled `jiff-tzdb` database and emits Rust tokens
 * constructing a static `jiff::tz::TimeZone`.
 *
 * Accepts `"Region/City"` (case-insensitive), with an optional trailing comma.
 */
public fun get(input: TokenStream): TokenStream =
    when (val parsed = parseMacroInput(input, Get::parse)) {
        is ParseMacroSynResult.Success -> parsed.value.quote().intoProcMacro()
        is ParseMacroSynResult.CompileError -> parsed.tokens
    }

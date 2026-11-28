package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.jiffstatic.shared.TzifOwned
import io.github.kotlinmania.jiffstatic.shared.tzif.parseTzifOwned
import io.github.kotlinmania.jiffstatic.shared.util.error.Fallible
import io.github.kotlinmania.procmacro2.TokenStream
import io.github.kotlinmania.syn.CommaParse
import io.github.kotlinmania.syn.CommaPeek
import io.github.kotlinmania.syn.LitStrParse
import io.github.kotlinmania.syn.ParseBuffer
import io.github.kotlinmania.syn.SynResult
import io.github.kotlinmania.jifftzdb.get as lookupBundledTimeZone

/** Parsed invocation of the `get!` macro. */
internal class Get(
    val tzif: TzifOwned,
) {
    fun quote(): TokenStream = tzif.quote()

    companion object {
        fun fromId(id: String): MacroLoadOutcome<Get> {
            val entry =
                lookupBundledTimeZone(id)
                    ?: return MacroLoadOutcome.Err("could not find time zone `$id` in bundled tzdb")
            val canonicalId = entry.canonicalName
            return when (val parsed = parseTzifOwned(canonicalId, entry.data)) {
                is Fallible.Ok -> MacroLoadOutcome.Ok(Get(parsed.value))
                is Fallible.Err -> {
                    MacroLoadOutcome.Err(
                        "failed to parse TZif data from bundled `$canonicalId`: ${parsed.error}",
                    )
                }
            }
        }

        fun parse(input: ParseBuffer): SynResult<Get> {
            val lit1 = LitStrParse.parse(input).getOrElse { return SynResult.failure(it) }.value()
            if (input.peek(CommaPeek)) {
                CommaParse.parse(input).getOrElse { return SynResult.failure(it) }
            }
            return when (val loaded = fromId(lit1)) {
                is MacroLoadOutcome.Ok -> SynResult.success(loaded.value)
                is MacroLoadOutcome.Err -> SynResult.failure(input.error(loaded.message))
            }
        }
    }
}

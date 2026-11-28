package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.io.files.readBytes
import io.github.kotlinmania.jiffstatic.shared.TzifOwned
import io.github.kotlinmania.jiffstatic.shared.tzif.parseTzifOwned
import io.github.kotlinmania.jiffstatic.shared.util.error.Fallible
import io.github.kotlinmania.procmacro2.TokenStream
import io.github.kotlinmania.syn.CommaParse
import io.github.kotlinmania.syn.CommaPeek
import io.github.kotlinmania.syn.LitStrParse
import io.github.kotlinmania.syn.ParseBuffer
import io.github.kotlinmania.syn.SynResult

internal sealed class MacroLoadOutcome<out T> {
    data class Ok<T>(
        val value: T,
    ) : MacroLoadOutcome<T>()

    data class Err(
        val message: String,
    ) : MacroLoadOutcome<Nothing>()
}

/** Parsed invocation of the `include!` macro. */
internal class Include(
    val tzif: TzifOwned,
) {
    fun quote(): TokenStream = tzif.quote()

    companion object {
        private const val NEEDLE: String = "zoneinfo/"

        fun fromPathOnly(path: String): MacroLoadOutcome<Include> {
            val zoneinfo = path.lastIndexOf(NEEDLE)
            if (zoneinfo < 0) {
                return MacroLoadOutcome.Err(
                    "could not extract IANA time zone identifier from " +
                        "file path `$path` " +
                        "(could not find `zoneinfo` in path), " +
                        "please provide IANA time zone identifier as second parameter",
                )
            }
            val idStart = (zoneinfo + NEEDLE.length).coerceAtMost(path.length)
            val id = path.substring(idStart)
            return fromPathWithId(id, path)
        }

        fun fromPathWithId(id: String, path: String): MacroLoadOutcome<Include> {
            val filePath = Path(path)
            val metadata = SystemFileSystem.metadataOrNull(filePath)
            if (metadata == null || !metadata.isRegularFile) {
                return MacroLoadOutcome.Err("failed to read $path: file does not exist or is not a regular file")
            }
            val data = SystemFileSystem.readBytes(filePath)
            return fromBytesWithId(id, path, data)
        }

        fun fromBytesWithId(
            id: String,
            pathLabel: String,
            data: ByteArray,
        ): MacroLoadOutcome<Include> =
            when (val parsed = parseTzifOwned(id, data)) {
                is Fallible.Ok -> MacroLoadOutcome.Ok(Include(parsed.value))
                is Fallible.Err -> {
                    MacroLoadOutcome.Err("failed to parse TZif data from $pathLabel: ${parsed.error}")
                }
            }

        fun parse(input: ParseBuffer): SynResult<Include> {
            val lit1 = LitStrParse.parse(input).getOrElse { return SynResult.failure(it) }.value()
            if (!input.peek(CommaPeek)) {
                return when (val loaded = fromPathOnly(lit1)) {
                    is MacroLoadOutcome.Ok -> SynResult.success(loaded.value)
                    is MacroLoadOutcome.Err -> SynResult.failure(input.error(loaded.message))
                }
            }
            CommaParse.parse(input).getOrElse { return SynResult.failure(it) }
            if (input.isEmpty()) {
                return when (val loaded = fromPathOnly(lit1)) {
                    is MacroLoadOutcome.Ok -> SynResult.success(loaded.value)
                    is MacroLoadOutcome.Err -> SynResult.failure(input.error(loaded.message))
                }
            }
            val lit2 = LitStrParse.parse(input).getOrElse { return SynResult.failure(it) }.value()
            if (input.peek(CommaPeek)) {
                CommaParse.parse(input).getOrElse { return SynResult.failure(it) }
            }
            return when (val loaded = fromPathWithId(lit2, lit1)) {
                is MacroLoadOutcome.Ok -> SynResult.success(loaded.value)
                is MacroLoadOutcome.Err -> SynResult.failure(input.error(loaded.message))
            }
        }
    }
}

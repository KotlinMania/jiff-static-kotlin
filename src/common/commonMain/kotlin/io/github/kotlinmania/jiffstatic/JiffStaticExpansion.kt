package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.procmacro2.TokenStream
import io.github.kotlinmania.syn.TokenStreamParseResult
import io.github.kotlinmania.syn.parse2
import io.github.kotlinmania.syn.toTokenStreamParseResult

/**
 * Concrete result of expanding a `jiff-static` macro invocation from source text,
 * holding either the expanded [source] or the diagnostic [error] message.
 */
public class JiffStaticExpansion internal constructor(
    public val source: String?,
    public val error: String?,
) {
    public val isSuccess: Boolean get() = source != null
}

/**
 * Secondary token-stream variant of [include] returning a concrete [TokenStreamParseResult].
 */
public fun include2(input: TokenStream): TokenStreamParseResult =
    parse2(Include::parse, input.clone())
        .map { it.quote() }
        .toTokenStreamParseResult()

/**
 * Secondary token-stream variant of [get] returning a concrete [TokenStreamParseResult].
 */
public fun get2(input: TokenStream): TokenStreamParseResult =
    parse2(Get::parse, input.clone())
        .map { it.quote() }
        .toTokenStreamParseResult()

/**
 * Expands the `include!` macro from raw argument text (for example
 * `"\"/usr/share/zoneinfo/UTC\""` or `"\"/path/to/tzif\", \"UTC\""`).
 */
public fun expandInclude(input: String): JiffStaticExpansion {
    val lexed = TokenStream.fromString(input)
    val tokens = lexed.value ?: return JiffStaticExpansion(source = null, error = lexed.error)
    val result = include2(tokens)
    return JiffStaticExpansion(
        source = result.value?.toString(),
        error = result.error?.message,
    )
}

/**
 * Expands the `get!` macro from raw argument text (for example
 * `"\"America/New_York\""`).
 */
public fun expandGet(input: String): JiffStaticExpansion {
    val lexed = TokenStream.fromString(input)
    val tokens = lexed.value ?: return JiffStaticExpansion(source = null, error = lexed.error)
    val result = get2(tokens)
    return JiffStaticExpansion(
        source = result.value?.toString(),
        error = result.error?.message,
    )
}

// port-lint: source shared/util/error.rs
package io.github.kotlinmania.jiffstatic.shared.util.error

/** An error that can be returned when parsing. */
internal data class Error(
    val message: String,
) {
    override fun toString(): String = message

    companion object {
        fun fromArgs(message: String): Error = Error(message)
    }
}

internal fun err(message: String): Error = Error.fromArgs(message)

/** Internal non-throwing result carrier paired with [Error]. */
internal sealed class Fallible<out T> {
    data class Ok<T>(
        val value: T,
    ) : Fallible<T>()

    data class Err(
        val error: Error,
    ) : Fallible<Nothing>()

    val isOk: Boolean get() = this is Ok
    val isErr: Boolean get() = this is Err

    fun ok(): T? =
        when (this) {
            is Ok -> value
            is Err -> null
        }

    fun unwrap(): T =
        when (this) {
            is Ok -> value
            is Err -> kotlin.error("called unwrap on Err: ${error.message}")
        }

    fun unwrapErr(): Error =
        when (this) {
            is Ok -> kotlin.error("called unwrapErr on Ok: $value")
            is Err -> error
        }

    inline fun <U> map(transform: (T) -> U): Fallible<U> =
        when (this) {
            is Ok -> Ok(transform(value))
            is Err -> this
        }

    inline fun mapErr(transform: (Error) -> Error): Fallible<T> =
        when (this) {
            is Ok -> this
            is Err -> Err(transform(error))
        }

    companion object {
        fun <T> ok(value: T): Fallible<T> = Ok(value)

        fun err(error: Error): Fallible<Nothing> = Err(error)
    }
}

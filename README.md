# jiff-static-kotlin

A Kotlin Multiplatform port of Rust's [`jiff-static`](https://github.com/BurntSushi/jiff/tree/master/crates/jiff-static) (`0.2.3`), providing compile-time / static `TimeZone` macro expansion from bundled IANA TZDB data (`jiff-tzdb-kotlin`) or TZif files on disk.

All parsing, Castagnoli CRC32 checksumming, civil-datetime Neri-Schneider math, POSIX `TZ` rule evaluation, and token quasi-quoting live in pure common Kotlin (`src/common/commonMain`) across all 17 retained KotlinMania targets: JVM, Android, JS, Wasm/JS, Wasm/WASI, Linux x64/ARM64, Windows x64, Android Native x64/ARM64, macOS ARM64, iOS ARM64/simulator ARM64, tvOS ARM64/simulator ARM64, and watchOS device ARM64/simulator ARM64.

## Installation

```kotlin
dependencies {
    implementation("io.github.kotlinmania:jiff-static-kotlin:0.1.0")
}
```

## API

Package: `io.github.kotlinmania.jiffstatic`

- `get(input: io.github.kotlinmania.procmacro.TokenStream): io.github.kotlinmania.procmacro.TokenStream` — 1:1 proc-macro entry point expanding `"Region/City"` against the bundled `jiff-tzdb-kotlin` database into static `jiff::tz::TimeZone` tokens (or `compile_error!(...)` tokens on failure).
- `include(input: io.github.kotlinmania.procmacro.TokenStream): io.github.kotlinmania.procmacro.TokenStream` — 1:1 proc-macro entry point reading a TZif file from `"path/to/zoneinfo/Region/City"` or `"path/to/tzfile", "Region/City"`.
- `get2(input: io.github.kotlinmania.procmacro2.TokenStream): TokenStreamParseResult` and `include2(input: io.github.kotlinmania.procmacro2.TokenStream): TokenStreamParseResult` — `proc_macro2` entry points returning Syn's concrete `TokenStreamParseResult`.
- `expandGet(input: String): JiffStaticExpansion` and `expandInclude(input: String): JiffStaticExpansion` — source-string helpers returning concrete `JiffStaticExpansion` (`source: String?`, `error: String?`, `isSuccess: Boolean`), exported directly to Swift via Swift Export (`JiffStatic`).

```kotlin
import io.github.kotlinmania.jiffstatic.expandGet

val expansion = expandGet("\"America/New_York\"")
check(expansion.isSuccess) { expansion.error.orEmpty() }
println(expansion.source)
```

## Build and test

```shell
./gradlew test
./gradlew build
```

## License

MIT. See [LICENSE](LICENSE).

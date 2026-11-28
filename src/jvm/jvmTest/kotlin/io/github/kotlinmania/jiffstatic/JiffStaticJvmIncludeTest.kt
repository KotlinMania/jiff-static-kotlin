package io.github.kotlinmania.jiffstatic

import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.io.files.SystemTemporaryDirectory
import io.github.kotlinmania.io.files.writeBytes
import io.github.kotlinmania.procmacro2.TokenStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.kotlinmania.jifftzdb.get as lookupTzdb

class JiffStaticJvmIncludeTest {
    @Test
    fun includeReadsTzifFromZoneinfoPathAndExplicitId() {
        val nyEntry = checkNotNull(lookupTzdb("America/New_York"))
        val suffix = Random.nextLong().toULong().toString(16)
        val baseDir = Path(SystemTemporaryDirectory, "jiff-static-jvm-$suffix")
        val zoneinfoDir = Path(baseDir, "zoneinfo", "America")
        SystemFileSystem.createDirectories(zoneinfoDir)

        val nyFile = Path(zoneinfoDir, "New_York")
        SystemFileSystem.writeBytes(nyFile, nyEntry.data)

        val escapedNyPath = nyFile.toString().replace("\\", "\\\\")
        val singleArg = expandInclude("\"$escapedNyPath\"")
        assertTrue(singleArg.isSuccess)
        assertNull(singleArg.error)
        val singleSource = checkNotNull(singleArg.source)
        assertTrue(singleSource.contains("\"America/New_York\""))

        val trailingCommaSingle = expandInclude("\"$escapedNyPath\",")
        assertTrue(trailingCommaSingle.isSuccess)
        assertEquals(singleSource, trailingCommaSingle.source)

        val customFile = Path(baseDir, "raw-ny.tzif")
        SystemFileSystem.writeBytes(customFile, nyEntry.data)
        val escapedCustomPath = customFile.toString().replace("\\", "\\\\")
        val twoArgTokens = checkNotNull(TokenStream.fromString("\"$escapedCustomPath\", \"US/Eastern\",").value)
        val twoArgResult = include2(twoArgTokens)
        assertTrue(twoArgResult.isSuccess)
        val twoArgRendered = checkNotNull(twoArgResult.value).toString()
        assertTrue(twoArgRendered.contains("\"US/Eastern\""))

        val twoArgExpanded = expandInclude("\"$escapedCustomPath\", \"US/Eastern\"")
        assertTrue(twoArgExpanded.isSuccess)
        assertEquals(twoArgRendered, twoArgExpanded.source)

        val missingFile = expandInclude("\"$escapedCustomPath.missing\", \"US/Eastern\"")
        assertFalse(missingFile.isSuccess)
        assertTrue(checkNotNull(missingFile.error).contains("failed to read"))

        SystemFileSystem.delete(nyFile, mustExist = false)
        SystemFileSystem.delete(zoneinfoDir, mustExist = false)
        SystemFileSystem.delete(Path(baseDir, "zoneinfo"), mustExist = false)
        SystemFileSystem.delete(customFile, mustExist = false)
        SystemFileSystem.delete(baseDir, mustExist = false)
    }
}

// port-lint: tests shared/util/array_str.rs
package io.github.kotlinmania.jiffstatic.shared.util.arraystr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArrayStrInlineTests {
    @Test
    fun fmtWrite() {
        val dst = checkNotNull(ArrayStr.new(5, ""))
        assertTrue(dst.writeStr("abcd"))
        assertTrue(dst.writeStr("e"))
        assertFalse(dst.writeStr("f"))
        assertEquals("abcde", dst.asStr())
    }
}

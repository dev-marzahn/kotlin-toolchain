package org.jetbrains.amper.tasks.wasm

import org.jetbrains.amper.test.FilterMode
import org.jetbrains.amper.test.TestFilter
import kotlin.test.Test
import kotlin.test.assertEquals

class WasmTestOptionsTest {

    @Test
    fun `a test in a class nested two deep is included by its dotted name`() {
        assertEquals(
            listOf("--include", "com.example.A.B.C.test"),
            listOf(TestFilter.includeTest("com.example.A/B/C.test")).toTestFilterArgs(),
        )
    }

    @Test
    fun `a test in a class nested two deep is included next to a class pattern`() {
        assertEquals(
            listOf("--include", "com.example.A.B.C.test,com.example.other.*.*"),
            listOf(
                TestFilter.includeTest("com.example.A/B/C.test"),
                TestFilter.includeOrExcludeSuite("com.example.other.*", FilterMode.Include),
            ).toTestFilterArgs(),
        )
    }
}

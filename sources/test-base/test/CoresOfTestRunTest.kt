package org.jetbrains.amper.test

import kotlin.test.Test
import kotlin.test.assertEquals

class CoresOfTestRunTest {

    @Test
    fun `concurrent tests start one CLI run per core, each with few processors`() {
        assertEquals(
            CoresOfTestRun(cliRunsAtOnce = 5, processorsPerJvm = 2),
            CoresOfTestRun.shareCores(cores = 5, testsRunConcurrently = true),
        )
    }

    @Test
    fun `a CLI run that has no other beside it takes every core`() {
        assertEquals(5, CoresOfTestRun.shareCores(cores = 5, testsRunConcurrently = false).processorsPerJvm)
    }

    @Test
    fun `a test can start two CLI runs at once also on one core`() {
        assertEquals(2, CoresOfTestRun.shareCores(cores = 1, testsRunConcurrently = true).cliRunsAtOnce)
    }

    @Test
    fun `the output keeps every line but the one about the option that the tests add`() {
        val cores = CoresOfTestRun(cliRunsAtOnce = 4, processorsPerJvm = 2)
        val output = """
            first
            ERROR Picked up JAVA_TOOL_OPTIONS: ${cores.jvmOption}
            ##teamcity[testStdErr out='Picked up JAVA_TOOL_OPTIONS: ${cores.jvmOption}|n']
            Picked up JAVA_TOOL_OPTIONS: -Xmx1g

        """.trimIndent()
        assertEquals("first\nPicked up JAVA_TOOL_OPTIONS: -Xmx1g\n", cores.withoutJvmOptionMessage(output))
    }
}

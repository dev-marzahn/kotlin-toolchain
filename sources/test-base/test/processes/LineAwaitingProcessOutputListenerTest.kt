package org.jetbrains.amper.test.processes

import kotlinx.coroutines.test.runTest
import org.jetbrains.amper.processes.ExitCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LineAwaitingProcessOutputListenerTest {

    @Test
    fun `awaiting a line fails with the output when the process ends without printing it`() = runTest {
        val listener = LineAwaitingProcessOutputListener { it == "ready" }
        listener.onStdoutLine("starting", pid = 42)
        listener.onStderrLine("no display", pid = 42)
        listener.onStreamsFlushed(ExitCode(1), pid = 42)

        val failure = assertFailsWith<IllegalStateException> { listener.awaitLine() }

        assertEquals(
            "Process 42 ended with exit code 1 before it printed the awaited line. Its output:\nstarting\nno display",
            failure.message,
        )
    }
}

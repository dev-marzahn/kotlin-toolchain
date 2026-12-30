package org.jetbrains.amper.processes

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.amper.processes.output.ProcessOutputListener
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

private const val LONGER_THAN_A_PIPE_HOLDS = 1_000_000

@DisabledOnOs(OS.WINDOWS)
class CancelledRunTest {

    @Test
    fun `a cancelled run does not wait for a child that the process detached`() = assertEndsWhenCancelled(
        script = "(sleep 600 & echo $!); echo ready; exec sleep 600",
        input = ProcessInput.Empty,
    )

    @Test
    fun `a cancelled run does not wait for the process to read its input`() = assertEndsWhenCancelled(
        script = "read -r _; echo ready;exec sleep 600",
        input = inputLeftUnreadAfterItsFirstLine,
    )

    @Test
    fun `a cancelled run does not wait for a detached child to read the input`() = assertEndsWhenCancelled(
        script = "read -r _; exec 3<&0; (sleep 600 <&3 >/dev/null 2>&1 & echo $!); echo ready; exec sleep 600",
        input = inputLeftUnreadAfterItsFirstLine,
    )

    @Test
    fun `a cancelled run waits for the line that is being handled`() = runBlocking {
        val dispatcher = TaskCountingDispatcher()
        val handling = CompletableDeferred<Unit>()
        val mayFinishHandling = CountDownLatch(1)
        val run = launchListening(dispatcher, script = "echo line; exec sleep 600") {
            handling.complete(Unit)
            mayFinishHandling.await()
        }
        withTimeout(5.seconds) { handling.await() }

        try {
            run.cancel()
            withTimeout(5.seconds) { dispatcher.unfinishedTasks.first { it == 1 } }
            assertFalse(run.isCompleted, "The run returned while its listener was still handling a line")
        } finally {
            mayFinishHandling.countDown()
        }
        withTimeout(5.seconds) { run.join() }
    }

    @Test
    fun `a line printed after a cancelled run returned is not handled`(@TempDir directory: Path) = runBlocking {
        val gate = directory / "gate"
        val dispatcher = TaskCountingDispatcher()
        val lines = Channel<String>(Channel.UNLIMITED)
        val run = launchListening(
            dispatcher,
            script = "mkfifo '$gate'; ((read -r _ < '$gate'; echo late) &); echo early; exec sleep 600",
        ) { val _ = lines.trySend(it) }
        assertEquals("early", withTimeout(5.seconds) { lines.receive() })
        withTimeout(5.seconds) { run.cancelAndJoin() }

        val _ = CompletableFuture.runAsync { gate.writeText("\n") }.get(5, TimeUnit.SECONDS)

        withTimeout(5.seconds) { dispatcher.unfinishedTasks.first { it == 0 } }
        assertNull(lines.tryReceive().getOrNull())
    }
}

private val inputLeftUnreadAfterItsFirstLine = ProcessInput.text("first line\n" + "x".repeat(LONGER_THAN_A_PIPE_HOLDS))

private fun assertEndsWhenCancelled(script: String, input: ProcessInput) = runBlocking {
    val lines = Channel<String>(Channel.UNLIMITED)
    val run = launch {
        val _ = runProcess(
            command = ["/bin/sh", "-c", "echo $$; $script"],
            outputMode = ProcessOutputMode.listen(HandlingLines { val _ = lines.trySend(it) }),
            input = input,
        )
    }
    val startedPids = withTimeout(5.seconds) { lines.receiveAsFlow().takeWhile { it != "ready" }.toList() }

    try {
        withTimeout(5.seconds) { run.cancelAndJoin() }
    } finally {
        startedPids.forEach { pid -> ProcessHandle.of(pid.toLong()).ifPresent { val _ = it.destroyForcibly() } }
    }
}

private fun CoroutineScope.launchListening(
    dispatcher: CoroutineDispatcher,
    script: String,
    onLine: (String) -> Unit,
): Job = launch(dispatcher) {
    ProcessBuilder("/bin/sh", "-c", script).start().withGuaranteedTermination { process ->
        process.awaitListening(HandlingLines(onLine))
    }
}

private class HandlingLines(private val onLine: (String) -> Unit) : ProcessOutputListener {
    override fun onStdoutLine(line: String, pid: Long) = onLine(line)
    override fun onStderrLine(line: String, pid: Long) = onLine(line)
}

private class TaskCountingDispatcher : CoroutineDispatcher() {
    val unfinishedTasks = MutableStateFlow(0)

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        unfinishedTasks.update { it + 1 }
        Dispatchers.IO.dispatch(context) {
            try {
                block.run()
            } finally {
                unfinishedTasks.update { it - 1 }
            }
        }
    }
}

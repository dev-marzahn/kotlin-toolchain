package org.jetbrains.amper.processes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.stream.Stream
import kotlin.concurrent.thread
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.jvm.optionals.getOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

@DisabledOnOs(OS.WINDOWS)
class ProcessHierarchyTerminationTest {

    @Test
    fun `cancelling ends a child that starts right after the children were listed`() {
        val process = ProcessStartingChildOnceListed(startShell("read go; sleep 600 & wait"))

        process.terminateByCancellation(gracePeriod = 10.seconds)

        process.lateChild?.assertEnds()
        assertTrue(process.wasStoppedWhenListed, "The children should be listed while the process is stopped")
    }

    @Test
    fun `a child started while the termination request is held back is ended`(@TempDir directory: Path) {
        val childPid = directory / "child-pid"
        val process = ProcessBuilder("perl", "-MPOSIX", "-e", START_CHILD_ONCE_CONTINUED_WITH_TERM_BLOCKED)
            .redirectError(childPid.toFile())
            .start()
        assertEquals("ready", process.inputReader().readLine())

        process.killAndAwaitTermination(timeSource = TestTimeSource())

        ProcessHandle.of(childPid.readText().trim().toLong()).getOrNull()?.assertEnds()
    }

    @Test
    fun `a child that ignores the termination request and outlives its parent is ended`() {
        val process = startShell("(trap '' TERM; echo ready; exec sleep 600) & wait")
        assertEquals("ready", process.inputReader().readLine())
        val child = process.children().toList().single()

        process.killAndAwaitTermination(gracePeriod = 1.hours, timeSource = TimePassingOnceEnded(process))

        child.assertEnds()
    }

    @Test
    fun `an interrupted thread still ends the process and its child`() {
        val process = startShell("sleep 600 & echo ready; wait")
        assertEquals("ready", process.inputReader().readLine())
        val child = process.children().toList().single()

        thread {
            Thread.currentThread().interrupt()
            try {
                process.killAndAwaitTermination(gracePeriod = 10.seconds)
            } catch (_: InterruptedException) {
            }
        }.join()

        child.assertEnds()
        process.toHandle().assertEnds()
    }

    @Test
    fun `ending a process does not wait for its zombie child`() {
        val process = startProcessWithZombieChild()
        val frozenTime = TestTimeSource()

        val termination = CompletableFuture.supplyAsync {
            process.killAndAwaitTermination(gracePeriod = 1.hours, timeSource = frozenTime)
        }

        try {
            termination.get(5, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            frozenTime += 1.days
            fail("Ending the process waits for its zombie child")
        }
    }

    @Test
    fun `a zombie counts as terminated`() {
        val process = startProcessWithZombieChild()
        val zombie = process.children().toList().single()

        val terminated = setOf(zombie).awaitTermination(Duration.ZERO, TimeSource.Monotonic)

        process.destroy()
        assertTrue(terminated, "The zombie should count as terminated")
    }
}

private const val START_CHILD_ONCE_CONTINUED_WITH_TERM_BLOCKED = $$"""
    my $none = POSIX::SigSet->new();
    my $held = POSIX::SigSet->new(SIGTERM, SIGCONT);
    sigprocmask(SIG_BLOCK, $held);
    $SIG{CONT} = sub {};
    $| = 1;
    print "ready\n";
    sigsuspend(POSIX::SigSet->new(SIGTERM));
    my $child = fork;
    if (!$child) {
        sigprocmask(SIG_SETMASK, $none);
        exec "sleep", "600";
    }
    print STDERR $child;
    sigprocmask(SIG_SETMASK, $none);
    waitpid $child, 0;
"""

private class ProcessStartingChildOnceListed(private val shell: Process) : Process() {
    var lateChild: ProcessHandle? = null
        private set
    var wasStoppedWhenListed = false
        private set

    private val handle = object : ProcessHandle by shell.toHandle() {
        override fun children(): Stream<ProcessHandle> = shell.children().toList().stream().also { startChild() }
        override fun descendants(): Stream<ProcessHandle> = shell.descendants().toList().stream().also { startChild() }
    }

    private fun startChild() {
        shell.outputStream.write("go\n".toByteArray())
        shell.outputStream.flush()
        spinUntil("The shell neither started a child nor was stopped") {
            lateChild = shell.children().findFirst().getOrNull()
            wasStoppedWhenListed = shell.toHandle().statFromPs().startsWith("T")
            lateChild != null || wasStoppedWhenListed
        }
    }

    override fun toHandle(): ProcessHandle = handle
    override fun getOutputStream(): OutputStream = shell.outputStream
    override fun getInputStream(): InputStream = shell.inputStream
    override fun getErrorStream(): InputStream = shell.errorStream
    override fun waitFor(): Int = shell.waitFor()
    override fun exitValue(): Int = shell.exitValue()
    override fun destroy() = shell.destroy()
}

private class TimePassingOnceEnded(private val process: Process) : AbstractLongTimeSource(DurationUnit.DAYS) {
    private var daysSinceEnd = 0L

    override fun read(): Long = if (process.isAlive) 0 else ++daysSinceEnd
}

private fun startShell(script: String): Process = ProcessBuilder("/bin/sh", "-c", script).start()

private fun startProcessWithZombieChild(): Process {
    val process = startShell("sleep 600 & exec cat")
    process.awaitCatEcho()
    val child = process.children().toList().single()
    child.destroyForcibly()
    spinUntil("The killed child did not become a zombie") { child.statFromPs().startsWith("Z") }
    return process
}

private fun spinUntil(failure: String, condition: () -> Boolean) {
    val deadline = TimeSource.Monotonic.markNow() + 5.seconds
    while (!condition()) {
        if (deadline.hasPassedNow()) fail(failure)
        Thread.onSpinWait()
    }
}

private fun Process.awaitCatEcho() {
    outputStream.write("ready\n".toByteArray())
    outputStream.flush()
    assertEquals("ready", inputReader().readLine())
}

private fun ProcessHandle.statFromPs(): String =
    ProcessBuilder("ps", "-o", "stat=", "-p", "${pid()}").start().inputReader().use { it.readText() }

private fun Process.terminateByCancellation(gracePeriod: Duration) = runBlocking(Dispatchers.IO) {
    launch {
        cancel()
        withGuaranteedTermination(gracePeriod) {
            fail("The body should not run in a cancelled coroutine")
        }
    }.join()
}

private fun ProcessHandle.assertEnds() {
    try {
        onExit().get(5, TimeUnit.SECONDS)
    } catch (_: TimeoutException) {
        destroyForcibly()
        fail("The process ${pid()} is still running")
    }
}

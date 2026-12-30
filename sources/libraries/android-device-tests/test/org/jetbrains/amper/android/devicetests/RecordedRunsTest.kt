package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@EnabledOnOs(OS.MAC, OS.LINUX)
class RecordedRunsTest {

    @TempDir
    lateinit var directory: Path

    private val events = mutableListOf<TestEvent>()

    @Test
    fun `a run whose tests all pass succeeds`() {
        val run = replay("passing")

        assertNull(run.failure)
        assertEquals(
            ["adds[1 items (it's $5)]", "adds[2 items (it's $5)]", "addsUp", "findsItsOwnPackage"],
            run.results.map { it.test.methodName },
        )
    }

    @Test
    fun `each test is reported as it starts and ends, with what happened to it`() {
        val run = replay("mixed")

        assertEquals(run.results.flatMap { [TestEvent.Started(it.test), TestEvent.Finished(it)] }, events)
        val statuses = run.results.associate { it.test.methodName to it.status }
        assertEquals(TestStatus.Passed, statuses["passes"])
        val failed = assertIs<TestStatus.Failed>(statuses["fails"])
        assertContains(failed.stackTrace, "two lines\nin the message expected:<4> but was:<5>\n\tat org.junit.Assert.fail")
        assertEquals(TestStatus.Skipped(reason = null), statuses["ignored"])
        val skipped = assertIs<TestStatus.Skipped>(statuses["needsATablet"])
        assertContains(skipped.reason!!, "needs a tablet")
        assertEquals(Reason.TestsFailed, run.failure?.reason)
        assertContains(run.failure!!.message, "MixedTest.throwsAnException")
    }

    @Test
    fun `a run without a matching test fails`() {
        assertEquals(Reason.NoTestRan, replay("nothing-selected").failure?.reason)
    }

    @Test
    fun `a run whose tests were all skipped says so and fails`() {
        val failure = replay("all-skipped").failure

        assertEquals(Reason.NoTestRan, failure?.reason)
        assertContains(failure!!.message, "skipped")
    }

    @Test
    fun `a class skipped as a whole is not a run that ended early`() {
        assertEquals(Reason.NoTestRan, replay("skipped-class").failure?.reason)
    }

    @Test
    fun `a class whose set-up fails is a failed test, not a run that ended early`() {
        val run = replay("broken-set-up")

        assertEquals(Reason.TestsFailed, run.failure?.reason)
        assertContains(run.failure!!.message, "1 of 3 tests failed:\n- com.example.walk.BrokenSetUpTest")
    }

    @Test
    fun `a crash of the test process makes the running test an error with its stack trace`() {
        val run = replay("crash")

        assertEquals(Reason.ProcessCrashed, run.failure?.reason)
        assertContains(run.failure!!.message, "while com.example.walk.CrashingTest.bCrashes was running")
        assertEquals(TestStatus.Passed, run.results.first().status)
        val interrupted = assertIs<TestStatus.Error>(run.results.last().status)
        assertContains(interrupted.description, "java.lang.IllegalStateException: Crash on another thread")
    }

    @Test
    fun `a test process that is killed makes the running test an error`() {
        val run = replay("killed")

        assertEquals(Reason.ProcessCrashed, run.failure?.reason)
        assertEquals(TestId("com.example.walk.KilledTest", "bIsKilled"), run.results.last().test)
        val _ = assertIs<TestStatus.Error>(run.results.last().status)
        assertEquals(TestEvent.Finished(run.results.last()), events.last())
    }

    @Test
    fun `a crash before the first test is reported with its stack trace`() {
        val run = replay("crash-at-start")

        assertEquals(Reason.ProcessCrashed, run.failure?.reason)
        assertContains(run.failure!!.message, "before the first test")
        assertContains(run.failure.message, "java.lang.IllegalStateException: No shop is configured\n\tat com.example")
    }

    @Test
    fun `a run that the device ends before all announced tests finished fails`() {
        val run = replay("ended-early")

        assertEquals(Reason.EndedEarly, run.failure?.reason)
        assertContains(run.failure!!.message, "1 of 3 tests finished")
    }

    @Test
    fun `a run that ends between two tests fails, also after a class skipped as a whole`() {
        val run = replay("ended-after-skipped-class")

        assertEquals(Reason.EndedEarly, run.failure?.reason)
        assertContains(run.failure!!.message, "after com.example.walk.EndingTest.aPasses")
    }

    @Test
    fun `what the device prints stays together when adb warns at the same time`() {
        val output = InstrumentationOutput(onEvent = {})

        output.onStdoutLine("Error: the runner", pid = 1)
        output.onStderrLine("adb: a warning", pid = 1)
        output.onStdoutLine("is not installed", pid = 1)

        val message = output.toTestRun(SERIAL, deviceIsLost = false).failure!!.message
        assertContains(message, "Error: the runner\nis not installed")
        assertContains(message, "adb: a warning")
    }

    @Test
    fun `a device that goes away during a test ends the run, with the test as an error`() {
        val run = replay("ended-early", check = "exit 1")

        assertEquals(Reason.DeviceLost, run.failure?.reason)
        val _ = assertIs<TestStatus.Error>(run.results.last().status)
    }

    private fun replay(recording: String, check: String = "true"): TestRun {
        val file = directory / "recording"
        javaClass.getResourceAsStream("/recorded-runs/$recording.txt")!!.use { input ->
            file.outputStream().use { val _ = input.copyTo(it) }
        }
        val adb = FakeAdb(directory).install(instrumentation = "cat '$file'", check = check)
        return runBlocking { withAdb(adb.executable) { it.chooseDevice().runTests(testApp, onEvent = events::add) } }
    }
}

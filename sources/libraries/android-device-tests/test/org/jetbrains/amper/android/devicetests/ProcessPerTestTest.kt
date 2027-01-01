package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private val passes = TestId("com.example.walk.MixedTest", "passes")
private val fails = TestId("com.example.walk.MixedTest", "fails")
private val ignored = TestId("com.example.walk.MixedTest", "ignored")
private val needsATablet = TestId("com.example.walk.MixedTest", "needsATablet")
private val parameterized = TestId("com.example.walk.ManyTest", "adds[1 items, (it's $5)]")
private val crashes = TestId("com.example.walk.CrashingTest", "bCrashes")
private val isKilled = TestId("com.example.walk.CrashingTest", "cIsKilled")
private val ignoredClass = TestId("com.example.walk.IgnoredTest", null)
private val withBrokenSetUp = TestId("com.example.walk.BrokenSetUpTest", "a")
private val withBrokenTearDown = TestId("com.example.walk.BrokenTearDownTest", "a")
private val inSkippedClass = TestId("com.example.walk.SkippedClassTest", "a")

private val recordings = mapOf(
    passes to "passing",
    fails to "failing",
    ignored to "ignored",
    needsATablet to "skipped",
    parameterized to "parameterized",
    crashes to "crash",
    isKilled to "killed",
    ignoredClass to "ignored-class",
    withBrokenSetUp to "broken-set-up",
    withBrokenTearDown to "broken-tear-down",
    inSkippedClass to "skipped-class",
)

@EnabledOnOs(OS.MAC, OS.LINUX)
class ProcessPerTestTest {

    @TempDir
    lateinit var directory: Path

    private val events = mutableListOf<TestEvent>()

    @Test
    fun `each listed test runs in a process of its own, right after the data of both apps was cleared`() {
        val adb = deviceWith([passes, parameterized])

        val run = runTests(adb)

        assertNull(run.failure)
        assertEquals([passes, parameterized], run.results.map { it.test })
        val cleared = ["shell pm clear com.example.shop", "shell pm clear com.example.walk"]
        val calls = adb.callsToDevice().filter { "pm clear" in it || "am instrument" in it }
        assertEquals(3, calls.count { "am instrument" in it })
        assertContains(calls[2], "-e log 'true'")
        calls.chunked(3).forEach { assertEquals(cleared, it.take(2)) }
        assertEquals(["com.example.walk", "com.example.walk", "com.example.walk"], adb.stoppedApps())
    }

    @Test
    fun `every listed test has one result under its own name, also when its whole class failed or was skipped`() {
        val run = runTests(deviceWith(recordings.keys))

        val statuses = run.results.associate { it.test to it.status }
        assertEquals(recordings.keys, statuses.keys)
        assertEquals(recordings.size, run.results.size)
        assertEquals([passes, parameterized], statuses.filterValues { it == TestStatus.Passed }.keys.toList())
        assertEquals(
            [ignored, needsATablet, ignoredClass, inSkippedClass],
            statuses.filterValues { it is TestStatus.Skipped }.keys.toList(),
        )
        assertContains(assertIs<TestStatus.Failed>(statuses[fails]).stackTrace, "AssertionError")
        assertContains(assertIs<TestStatus.Failed>(statuses[withBrokenSetUp]).stackTrace, "No database")
        assertContains(assertIs<TestStatus.Failed>(statuses[withBrokenTearDown]).stackTrace, "Still open")
        assertEquals(run.results.flatMap { [TestEvent.Started(it.test), TestEvent.Finished(it)] }, events)
    }

    @Test
    fun `a test that crashes its process is an error with its stack trace, and the other tests still run`() {
        val run = runTests(deviceWith([crashes, isKilled, passes]))

        val [crashed, killed, passed] = run.results
        val error = assertIs<TestStatus.Error>(crashed.status)
        assertContains(error.description, "java.lang.IllegalStateException: Crash on another thread\n\tat com.example")
        assertContains(assertIs<TestStatus.Error>(killed.status).description, "The test process crashed")
        assertEquals(TestStatus.Passed, passed.status)
        assertEquals(Reason.TestsFailed, run.failure?.reason)
        assertEquals("2 of 3 tests failed:\n- $crashes\n- $isKilled", run.failure!!.message)
    }

    @Test
    fun `a process that crashes after its test passed fails that test`() {
        val crashAfterPassing = recording("passing").substringBefore("INSTRUMENTATION_RESULT") +
                "INSTRUMENTATION_RESULT: shortMsg=Process crashed.\nINSTRUMENTATION_CODE: 0\n"

        val run = runTests(deviceWith([passes], outputs = mapOf(passes to crashAfterPassing)))

        assertContains(assertIs<TestStatus.Error>(run.results.single().status).description, "crashed after $passes")
        assertContains(run.failure!!.message, "$passes")
    }

    @Test
    fun `a listed test that never reports a result fails the run and is named`() {
        val run = runTests(deviceWith([fails, passes], outputs = mapOf(fails to recording("../nothing-selected"))))

        val _ = assertIs<TestStatus.Error>(run.results.first().status)
        assertEquals("1 of 2 tests failed:\n- $fails", run.failure?.message)
    }

    @Test
    fun `a device that goes away between two tests ends the run`() {
        val lost = directory / "lost"
        val adb = deviceWith(
            [passes, fails, parameterized],
            afterTest = mapOf(passes to "touch '$lost'"),
            clearing = "if [ -e '$lost' ]; then exit 1; fi; echo Success",
            check = "test ! -e '$lost'",
        )

        val run = runTests(adb)

        assertEquals(Reason.DeviceLost, run.failure?.reason)
        assertContains(run.failure!!.message, "The device $SERIAL went away or stopped answering before $fails started")
        assertEquals([passes, fails], run.results.map { it.test })
        assertEquals(TestStatus.Passed, run.results.first().status)
    }

    @Test
    fun `a device that goes away during a test ends the run`() {
        val lost = directory / "lost"
        val adb = deviceWith(
            [passes, fails],
            outputs = mapOf(passes to recording("passing").substringBefore("INSTRUMENTATION_STATUS_CODE: 0")),
            afterTest = mapOf(passes to "touch '$lost'"),
            check = "test ! -e '$lost'",
        )

        val run = runTests(adb)

        assertEquals(Reason.DeviceLost, run.failure?.reason)
        assertContains(run.failure!!.message, "while $passes was running")
        val _ = assertIs<TestStatus.Error>(run.results.single().status)
    }

    @Test
    fun `a selection decides which tests are listed, and one without a match fails the run`() {
        val adb = deviceWith([])

        val run = runTests(adb, TestSelection(included = [TestSelector.ByClass("com.example.walk.Missing")]))

        assertEquals(Reason.NoTestRan, run.failure?.reason)
        assertEquals("true", adb.instrumentArgument("log"))
        assertContains(adb.instrumentArgument("tests_regex")!!, "com.example.walk.Missing")
    }

    @Test
    fun `a run whose tests were all skipped fails`() {
        val run = runTests(deviceWith([ignored, ignoredClass, needsATablet]))

        assertEquals(Reason.NoTestRan, run.failure?.reason)
        assertContains(run.failure!!.message, "skipped")
    }

    @Test
    fun `a crash while the tests are listed fails the run and no listed test counts as run`() {
        val run = runTests(deviceWith([passes], listing = recording("../crash")))

        assertEquals(Reason.ProcessCrashed, run.failure?.reason)
        assertEquals([], run.results)
        assertEquals([], events)
    }

    @Test
    fun `a listing recorded on a device names every test, also those that are ignored`() {
        val run = runTests(deviceWith([], listing = recording("listing")))

        assertEquals(recordings.keys, run.results.map { it.test }.toSet().intersect(recordings.keys))
        assertEquals(15, run.results.size)
    }

    private fun deviceWith(
        tests: Collection<TestId>,
        listing: String = listingOf(tests),
        outputs: Map<TestId, String> = emptyMap(),
        afterTest: Map<TestId, String> = emptyMap(),
        clearing: String = "echo Success",
        check: String = "true",
    ): FakeAdb {
        val files = (directory / "recorded").createDirectories()
        (files / "listing").writeText(listing)
        val cases = tests.withIndex().joinToString("\n") { [index, test] ->
            (files / "$index").writeText(outputs[test] ?: recording(recordings.getValue(test)))
            "*${test.asRegexArgument().quotedForShell()}*) cat '${files / "$index"}'; ${afterTest[test] ?: "true"} ;;"
        }
        return FakeAdb(directory).install(
            instrumentation = "case \"$*\" in\n*'-e log true'*) cat '${files / "listing"}' ;;\n$cases\nesac",
            clearing = clearing,
            check = check,
        )
    }

    private fun TestId.asRegexArgument() = "^\\Q$className\\E#\\Q$methodName\\E$"

    private fun listingOf(tests: Collection<TestId>): String {
        val statuses = tests.joinToString("") { test ->
            listOf("1", "0").joinToString("") { code ->
                "INSTRUMENTATION_STATUS: class=${test.className}\n" +
                        "INSTRUMENTATION_STATUS: test=${test.methodName}\n" +
                        "INSTRUMENTATION_STATUS_CODE: $code\n"
            }
        }
        return "${statuses}INSTRUMENTATION_RESULT: stream=OK\nINSTRUMENTATION_CODE: -1\n"
    }

    private fun recording(name: String): String {
        val path = Path.of("/recorded-runs/process-per-test/$name.txt").normalize()
        return javaClass.getResource("$path")!!.readText()
    }

    private fun runTests(adb: FakeAdb, selection: TestSelection = TestSelection()): TestRun = runBlocking {
        Adb(adb.executable).chooseDevice().runTests(
            testApp, testedApp, selection, TestSetup(processPerTest = true), onEvent = events::add,
        )
    }
}

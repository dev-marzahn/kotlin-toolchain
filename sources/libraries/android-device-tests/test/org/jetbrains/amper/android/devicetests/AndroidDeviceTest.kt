package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.withTimeout
import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private val runningTest = TestId("com.example.walk.WalkTest", "opensTheShop")

@EnabledOnOs(OS.MAC, OS.LINUX)
class AndroidDeviceTest {

    @TempDir
    lateinit var directory: Path

    @Test
    fun `installs both apps and clears their data before the tests run`() {
        val adb = FakeAdb(directory).install()

        val run = runTests(adb, testedApp)

        assertNull(run.failure)
        val installed = adb.callsToDevice().filter { it.startsWith("install") }
        assertEquals(["shop.apk", "walk.apk"], installed.map { it.substringAfterLast(' ') })
        val calls = adb.callsToDevice()
        val runStart = calls.indexOfFirst { it.startsWith("shell am instrument") }
        assertContains(calls.take(runStart), "shell pm clear com.example.shop")
        assertContains(calls.take(runStart), "shell pm clear com.example.walk")
    }

    @Test
    fun `an app installed with another signature is not removed, and the run fails and names it`() {
        val adb = FakeAdb(directory).install(
            installation = "echo 'adb: failed to install shop.apk: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: " +
                    "Existing package com.example.shop signatures do not match newer version; ignoring!]' >&2; exit 1",
        )

        val exception = assertFailsWith<AndroidDeviceTestsException> { runTests(adb, testedApp) }

        assertContains(exception.message, "com.example.shop")
        assertContains(exception.message, "another signature")
        assertTrue(adb.callsToDevice().none { "uninstall" in it || "clear" in it || "instrument" in it })
    }

    @Test
    fun `data that can't be cleared fails the run`() {
        val adb = FakeAdb(directory).install(clearing = "echo Failed")

        val exception = assertFailsWith<AndroidDeviceTestsException> { runTests(adb, testedApp) }

        assertContains(exception.message, "com.example.shop")
    }

    @Test
    fun `one class is selected with its parameterized tests, but not its nested classes or namesakes`() {
        val selected = selection(TestSelector.ByClass("com.example.WalkTest"))

        assertTrue(selected("com.example.WalkTest", "opens the shop"))
        assertTrue(selected("com.example.WalkTest", "opens[0]"))
        assertFalse(selected("com.example.WalkTest\$Nested", "opens"))
        assertFalse(selected("com.example.WalkTest2", "opens"))
        assertFalse(selected("comXexample.WalkTest", "opens"))
    }

    @Test
    fun `one method is selected whatever characters its name has`() {
        val selected = selection(TestSelector.ByMethod("com.example.WalkTest", "it's \$5 (or \"more\")"))

        assertTrue(selected("com.example.WalkTest", "it's \$5 (or \"more\")"))
        assertTrue(selected("com.example.WalkTest", "it's \$5 (or \"more\")[1: a]"))
        assertFalse(selected("com.example.WalkTest", "it's \$5 (or \"more\") again"))
    }

    @Test
    fun `a method of an ignored class, which the device names null, is selected so that it counts as skipped`() {
        val selected = selection(TestSelector.ByMethod("com.example.IgnoredTest", "opens"))

        assertTrue(selected("com.example.IgnoredTest", "null"))
    }

    @Test
    fun `classes are selected by pattern, next to another selector`() {
        val selected = selection(
            TestSelector.ByClassPattern("com.example.*Test?"),
            TestSelector.ByMethod("org.Other", "opens"),
        )

        assertTrue(selected("com.example.shop.WalkTest1", "opens"))
        assertTrue(selected("org.Other", "opens"))
        assertFalse(selected("com.example.WalkTest", "opens"))
        assertFalse(selected("com.example.Walk", "opensTest1"))
    }

    @Test
    fun `an excluded class pattern leaves its classes out, also those selected by name`() {
        val selected = selection(
            TestSelector.ByClass("com.example.WalkTest"),
            TestSelector.ByMethod("com.example.SlowTest", "opens"),
            excluded = [TestSelector.ByClassPattern("*.Slow*"), TestSelector.ByClassPattern("*.Flaky?est")],
        )

        assertTrue(selected("com.example.WalkTest", "opens"))
        assertFalse(selected("com.example.SlowTest", "opens"))
        assertFalse(selected("com.example.ShopTest", "opens"))
    }

    @Test
    fun `with only an excluded class pattern every other test runs`() {
        val selected = selection(excluded = [TestSelector.ByClassPattern("com.example.Slow*")])

        assertTrue(selected("com.example.WalkTest", "opens the shop.Slowly"))
        assertFalse(selected("com.example.SlowTest", "opens"))
    }

    @Test
    fun `without a selection every test runs`() {
        val adb = FakeAdb(directory).install()

        val _ = runTests(adb)

        assertNull(adb.instrumentArgument("tests_regex"))
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a device that stops answering during a test ends the run, with the test as an error`() {
        val checking = Gate(directory)
        val detachedChild = directory / "detached-child"
        val adb = FakeAdb(directory).install(
            instrumentation = A_TEST_THAT_NEVER_ENDS,
            check = "(sleep 600 & echo $! > '$detachedChild'); ${checking.waitInScript()}",
        )
        val clock = TestCoroutineScheduler()
        val testStarted = CompletableDeferred<Unit>()

        val run = runBlocking {
            val device = Adb(adb.executable).chooseDevice()
            val run = async(UnconfinedTestDispatcher(clock)) {
                device.runTests(testApp) { testStarted.complete(Unit) }
            }
            withTimeout(30.seconds) { testStarted.await() }
            clock.advanceTimeBy(DeviceCheckInterval + 1.seconds)
            checking.awaitScript()
            clock.advanceTimeBy(MaxTimeToAnswer)
            try {
                withTimeout(30.seconds) { run.await() }
            } finally {
                ProcessHandle.of(detachedChild.readText().trim().toLong()).ifPresent { val _ = it.destroyForcibly() }
            }
        }

        assertEquals(Reason.DeviceLost, run.failure?.reason)
        assertContains(run.failure!!.message, SERIAL)
        assertEquals([runningTest], run.results.map { it.test })
        val _ = assertIs<TestStatus.Error>(run.results.single().status)
    }

    @Test
    fun `a device that is gone during the installation is reported as lost`() {
        val gone = "echo \"adb: device '$SERIAL' not found\" >&2; exit 1"
        val adb = FakeAdb(directory).install(installation = gone, check = gone)

        assertEquals(Reason.DeviceLost, runTests(adb).failure?.reason)
    }

    @Test
    fun `cancelling a run stops the tests on the device, but not the adb server it started`() = runBlocking {
        val adb = FakeAdb(directory).install(serverIsRunning = false, instrumentation = A_TEST_THAT_NEVER_ENDS)
        val testStarted = CompletableDeferred<Unit>()

        val run = launch {
            val _ = Adb(adb.executable).chooseDevice().runTests(testApp) { testStarted.complete(Unit) }
        }
        withTimeout(30.seconds) { testStarted.await() }
        withTimeout(30.seconds) { run.cancelAndJoin() }

        assertEquals(["com.example.walk"], adb.stoppedApps())
        assertTrue(adb.serverIsRunning)
    }

    @Test
    fun `cancelling a run inside the tested app stops that app, where the module's own runner runs`() = runBlocking {
        val adb = FakeAdb(directory).install(instrumentation = A_TEST_THAT_NEVER_ENDS)
        val testStarted = CompletableDeferred<Unit>()
        val setup = TestSetup(runner = "com.example.shop.Tests\$Runner", insideTestedApp = true)

        val run = launch {
            val _ = Adb(adb.executable).chooseDevice()
                .runTests(testApp, testedApp, setup = setup) { testStarted.complete(Unit) }
        }
        withTimeout(30.seconds) { testStarted.await() }
        withTimeout(30.seconds) { run.cancelAndJoin() }

        assertEquals("com.example.walk/com.example.shop.Tests\$Runner", adb.instrumentArgument("-r"))
        assertEquals(["com.example.shop"], adb.stoppedApps())
    }

    @Test
    fun `a program that is told to exit still stops the tests on the device, but not the adb server it started`() {
        val adb = FakeAdb(directory).install(
            serverIsRunning = false,
            instrumentation = A_TEST_THAT_NEVER_ENDS,
            stopping = Gate(directory).waitInScript(),
        )

        val program = InterruptibleRun.start(directory)
        try {
            assertEquals("A test started", program.inputReader().readLine())
            program.destroy()
            assertTrue(program.waitFor(30, TimeUnit.SECONDS))
        } finally {
            program.destroyWithDescendants()
        }

        assertEquals(["com.example.walk"], adb.stoppedApps())
        assertTrue(adb.serverIsRunning)
    }

    private fun Process.destroyWithDescendants() {
        val descendants = descendants().toList()
        val _ = destroyForcibly()
        descendants.forEach { val _ = it.destroyForcibly() }
    }

    private fun runTests(
        adb: FakeAdb,
        testedApp: InstallableApp? = null,
        selection: TestSelection = TestSelection(),
    ): TestRun = runBlocking {
        withTimeout(30.seconds) {
            Adb(adb.executable).chooseDevice().runTests(testApp, testedApp, selection)
        }
    }

    private fun selection(
        vararg included: TestSelector,
        excluded: List<TestSelector.ByClassPattern> = [],
    ): (String, String) -> Boolean {
        val adb = FakeAdb(directory).install()
        val _ = runTests(adb, selection = TestSelection(included.toList(), excluded))
        val filter = Regex(adb.instrumentArgument("tests_regex")!!)
        return { className, methodName -> filter.containsMatchIn("$className#$methodName") }
    }
}

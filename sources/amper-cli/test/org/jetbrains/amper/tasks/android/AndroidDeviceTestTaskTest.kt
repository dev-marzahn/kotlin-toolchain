package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.engine.ProvidedDependencies
import org.jetbrains.amper.events.OperationScopedEvent
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.events.sink.OperationEventSink
import org.jetbrains.amper.tasks.AllRunSettings
import org.jetbrains.amper.testevents.TestFinished
import org.jetbrains.amper.testevents.TestStarted
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val STACK_TRACE = "java.lang.AssertionError: closed\n\tat com.example.walk.WalkTest.opens(WalkTest.kt:9)"

private const val ONE_STARTED_TEST = """
INSTRUMENTATION_STATUS: class=com.example.walk.WalkTest
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: test=opens
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.example.walk.WalkTest
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: stack=$STACK_TRACE
"""

private const val ONE_FAILED_TEST = """${ONE_STARTED_TEST}INSTRUMENTATION_STATUS: test=opens
INSTRUMENTATION_STATUS_CODE: -2
INSTRUMENTATION_RESULT: stream=Failures: 1
INSTRUMENTATION_CODE: -1
"""

private const val ONE_CRASHED_TEST = """${ONE_STARTED_TEST}INSTRUMENTATION_STATUS: stream=
Process crashed while executing opens(com.example.walk.WalkTest):
$STACK_TRACE
INSTRUMENTATION_STATUS: test=opens
INSTRUMENTATION_STATUS_CODE: -2
INSTRUMENTATION_RESULT: shortMsg=Process crashed.
INSTRUMENTATION_CODE: 0
"""

@EnabledOnOs(OS.MAC, OS.LINUX)
class AndroidDeviceTestTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `a failed device test fails the task, and its report replaces those of an earlier run`() = runBlocking {
        val reports = (tempDir / "build/reports/walk/android").createDirectories()
        (reports / "TEST-earlier.xml").writeText("")

        val error = assertThrows<UserReadableError> { runDeviceTests(devices = "phone\tdevice") }

        assertContains(error.message, "module 'walk'")
        assertContains(error.message, "com.example.walk.WalkTest.opens")
        assertEquals(["TEST-walk.xml"], reports.listDirectoryEntries().map { it.name })
        assertContains((reports / "TEST-walk.xml").readText(), "java.lang.AssertionError")
    }

    @ParameterizedTest
    @ValueSource(strings = [ONE_FAILED_TEST, ONE_CRASHED_TEST])
    fun `a failed or crashed device test is reported with the first line of its stack trace as the message`(
        instrumentation: String,
    ) = runBlocking {
        val events = RecordingEventSink()

        assertThrows<UserReadableError> { runDeviceTests(devices = "phone\tdevice", instrumentation, events) }

        val [started, finished] = events.recorded
        assertIs<TestStarted>(started)
        assertIs<TestFinished.Failed>(finished)
        assertEquals("com.example.walk.WalkTest.opens", started.descriptor.displayName)
        assertEquals(started.testId, finished.testId)
        assertEquals("java.lang.AssertionError: closed", finished.failureMessage)
        assertEquals(STACK_TRACE, finished.stackTrace)
    }

    @Test
    fun `without a device the task fails, and the reports of an earlier run are gone`() = runBlocking {
        val reports = (tempDir / "build/reports/walk/android").createDirectories()
        (reports / "TEST-walk.xml").writeText("")

        val error = assertThrows<UserReadableError> { runDeviceTests(devices = "") }

        assertContains(error.message, "No Android device is connected")
        assertEquals([], reports.listDirectoryEntries())
    }

    @Test
    fun `the settings of the module decide on the runner and on a process per test`() = runBlocking {
        assertThrows<UserReadableError> {
            runDeviceTests(
                devices = "phone\tdevice",
                deviceTestSettings = "{ runner: com.example.walk.OwnRunner, processPerTest: true }",
            )
        }

        val [listing, run] = (tempDir / "platform-tools/calls").readLines().filter { "am instrument" in it }
        assertContains(listing, "-e log 'true' 'com.example.walk/com.example.walk.OwnRunner'")
        assertContains(run, "-e class 'com.example.walk.WalkTest'")
    }

    private suspend fun runDeviceTests(
        devices: String,
        instrumentation: String = ONE_FAILED_TEST,
        eventSink: OperationEventSink = NoopEventSink,
        deviceTestSettings: String = "{}",
    ) {
        val walk = walkModule(deviceTestSettings)
        val testApp = AndroidApp(walk, walk.apkVariants.single())
        val dependencies = ProvidedDependencies()
        val task = AndroidDeviceTestTask(
            taskName = AndroidDeviceTestTask.Name(testApp.compilation),
            testApp = AndroidDeviceTestTask.BuiltApp(
                app = testApp,
                build = dependencies.provide(
                    AndroidApkTask.Name(testApp.compilation),
                    AndroidApkTask.Result(tempDir / "walk.apk"),
                ),
            ),
            testedApp = null,
            runSettings = AllRunSettings(),
            buildOutputRoot = AmperBuildOutputRoot((tempDir / "build").createDirectories()),
            oneRunAtATime = Mutex(),
            platformTools = dependencies.provide(
                GetAndroidPlatformFileFromPackageTask.InstallPlatformToolsTaskName,
                GetAndroidPlatformFileFromPackageTask.Result([fakePlatformTools(devices, instrumentation)]),
            ),
        )
        val _ = context(testExecutionContext(dependencies.results, eventSink)) { task.run() }
    }

    private suspend fun walkModule(deviceTestSettings: String) = AndroidTestProject(tempDir).run {
        write("project.yaml", "modules: [ walk ]")
        write(
            "walk/module.yaml",
            """
            product: android/test
            settings:
              android:
                namespace: com.example.walk
                deviceTests: $deviceTestSettings
            """,
        )
        modules().single()
    }

    private fun fakePlatformTools(devices: String, instrumentation: String): Path {
        val platformTools = (tempDir / "platform-tools").createDirectories()
        val adb = platformTools / "adb"
        (platformTools / "devices").writeText("List of devices attached\n$devices\n")
        (platformTools / "instrumentation").writeText(instrumentation.trimStart())
        adb.writeText(
            """
            |#!/bin/sh
            |echo "$*" >> '$platformTools/calls'
            |case "$*" in
            |  devices) cat '$platformTools/devices' ;;
            |  *"am instrument"*) cat '$platformTools/instrumentation' ;;
            |  *"pm clear"*) echo Success ;;
            |esac
            |""".trimMargin()
        )
        val _ = adb.toFile().setExecutable(true)
        return platformTools
    }

    private class RecordingEventSink : OperationEventSink {
        val recorded: List<OperationScopedEvent>
            field = mutableListOf()

        override fun emit(event: OperationScopedEvent) {
            recorded += event
        }
    }
}

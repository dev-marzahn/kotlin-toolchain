package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import org.jetbrains.amper.processes.output.ProcessOutputMode
import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.time.Duration.Companion.seconds

private val LIST_ONLY = mapOf("log" to "true")

internal val DeviceCheckInterval = 10.seconds
internal val MaxTimeToAnswer = 30.seconds

data class InstallableApp(val apk: Path, val applicationId: String)

class AndroidDevice internal constructor(val serialNumber: String, private val adb: Adb) {
    suspend fun runTests(
        testApp: InstallableApp,
        testedApp: InstallableApp? = null,
        selection: TestSelection = TestSelection(),
        setup: TestSetup = TestSetup(),
        onEvent: (TestEvent) -> Unit = {},
    ): TestRun {
        val instrumentation = Instrumentation(testApp, testedApp, setup)
        return if (setup.processPerTest) {
            runEachInItsOwnProcess(instrumentation, selection, onEvent)
        } else {
            installAndRun(instrumentation, selection.toRunnerArguments(), onEvent)
        }
    }

    private suspend fun runEachInItsOwnProcess(
        instrumentation: Instrumentation,
        selection: TestSelection,
        onEvent: (TestEvent) -> Unit,
    ): TestRun {
        val listing = installAndRun(instrumentation, LIST_ONLY + selection.toRunnerArguments(), onEvent = {})
        if (listing.wasInterrupted) return listing.copy(results = [])

        val results = mutableListOf<TestResult>()
        for (test in listing.results.map { it.test }.distinct()) {
            onEvent(TestEvent.Started(test))
            val run = record(InstrumentationOutput(firstTest = test)) { output ->
                clearDataAndRun(instrumentation, test.toRunnerArguments(), output)
            }
            val result = run.resultOf(test)
            results += result
            onEvent(TestEvent.Finished(result))
            if (run.failure?.reason == Reason.DeviceLost) return TestRun(results, run.failure)
        }
        return TestRun(results, results.verdict())
    }

    private suspend fun installAndRun(
        instrumentation: Instrumentation,
        runnerArguments: Map<String, String>,
        onEvent: (TestEvent) -> Unit,
    ): TestRun = record(InstrumentationOutput(onEvent = onEvent)) { output ->
        instrumentation.apps.forEach { install(it) }
        clearDataAndRun(instrumentation, runnerArguments, output)
    }

    private suspend fun clearDataAndRun(
        instrumentation: Instrumentation,
        runnerArguments: Map<String, String>,
        output: InstrumentationOutput,
    ) {
        instrumentation.apps.forEach { clearData(it) }
        instrument(instrumentation, runnerArguments, output)
    }

    private suspend fun record(
        output: InstrumentationOutput,
        work: suspend (InstrumentationOutput) -> Unit,
    ): TestRun {
        val deviceIsLost = try {
            whileAnswering { work(output) }
            false
        } catch (_: DeviceLostException) {
            true
        }
        return output.toTestRun(serialNumber, deviceIsLost)
    }

    private suspend fun install(app: InstallableApp) {
        val installation = adb.run(onDevice("install", "--no-incremental", "-r", "-t", app.apk.pathString))
        if ("INSTALL_FAILED_UPDATE_INCOMPATIBLE" in installation.stdoutAndStderr) {
            throw AndroidDeviceTestsException(
                "${app.applicationId} is already installed on $serialNumber with another signature. " +
                        "Uninstall it, which deletes its data, or choose another device."
            )
        }
        val _ = installation.outputIfSuccessful()
    }

    private suspend fun clearData(app: InstallableApp) {
        val output = adb.run(onDevice("shell", "pm clear ${app.applicationId}")).outputIfSuccessful()
        if ("Success" !in output) {
            throw AndroidDeviceTestsException(
                "The data of ${app.applicationId} on $serialNumber can't be cleared:\n${output.trim()}"
            )
        }
    }

    private suspend fun instrument(
        instrumentation: Instrumentation,
        runnerArguments: Map<String, String>,
        output: InstrumentationOutput,
    ) {
        val arguments = runnerArguments.map { [name, value] -> "-e $name ${value.quotedForShell()} " }.joinToString("")
        val command = "am instrument -w -r $arguments${instrumentation.component.quotedForShell()}"
        try {
            val _ = adb.run(onDevice("shell", command), ProcessOutputMode.listen(output))
        } finally {
            adb.completeEvenIfCancelled(onDevice("shell", "am force-stop ${instrumentation.applicationIdOfProcess}"))
        }
        if (!output.hasEnded) {
            requireAnswer()
        }
    }

    private suspend fun whileAnswering(work: suspend () -> Unit) = coroutineScope {
        val watchdog = launch {
            while (true) {
                delay(DeviceCheckInterval)
                requireAnswer()
            }
        }
        try {
            work()
        } catch (e: AndroidDeviceTestsException) {
            requireAnswer()
            throw e
        }
        watchdog.cancel()
    }

    private suspend fun requireAnswer() {
        val answer = withTimeoutOrNull(MaxTimeToAnswer) { adb.run(onDevice("shell", "true")) }
        if (answer?.exitCode?.value != 0) {
            throw DeviceLostException()
        }
    }

    private fun onDevice(vararg arguments: String): List<String> = ["-s", serialNumber] + arguments
}

private class Instrumentation(testApp: InstallableApp, testedApp: InstallableApp?, setup: TestSetup) {
    val apps: List<InstallableApp> = listOfNotNull(testedApp, testApp)
    val component: String = "${testApp.applicationId}/${setup.runner}"
    val applicationIdOfProcess: String = if (setup.insideTestedApp) {
        requireNotNull(testedApp) { "Tests inside the tested app need a tested app" }.applicationId
    } else {
        testApp.applicationId
    }
}

private class DeviceLostException : Exception()

internal fun String.quotedForShell(): String = "'${replace("'", "'\\''")}'"

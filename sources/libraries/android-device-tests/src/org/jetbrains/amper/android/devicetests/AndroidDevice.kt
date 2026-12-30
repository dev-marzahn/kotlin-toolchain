package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.amper.processes.output.ProcessOutputMode
import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.time.Duration.Companion.seconds

private const val TEST_RUNNER = "androidx.test.runner.AndroidJUnitRunner"

internal val DeviceCheckInterval = 10.seconds
internal val MaxTimeToAnswer = 30.seconds

data class InstallableApp(val apk: Path, val applicationId: String)

class AndroidDevice internal constructor(val serialNumber: String, private val adb: Adb) {
    suspend fun runTests(
        testApp: InstallableApp,
        testedApp: InstallableApp? = null,
        selection: TestSelection = TestSelection(),
        onEvent: (TestEvent) -> Unit = {},
    ): TestRun {
        val apps = listOfNotNull(testedApp, testApp)
        val output = InstrumentationOutput(onEvent)
        val deviceIsLost = try {
            whileAnswering {
                apps.forEach { install(it) }
                apps.forEach { clearData(it) }
                instrument(testApp, selection, output)
            }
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

    private suspend fun instrument(testApp: InstallableApp, selection: TestSelection, output: InstrumentationOutput) {
        val filter = selection.toRegex()?.let { "-e tests_regex ${it.quotedForShell()} " }.orEmpty()
        val command = "am instrument -w -r $filter${testApp.applicationId}/$TEST_RUNNER"
        try {
            val _ = adb.run(onDevice("shell", command), ProcessOutputMode.listen(output))
        } finally {
            adb.completeEvenIfCancelled(onDevice("shell", "am force-stop ${testApp.applicationId}"))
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

private class DeviceLostException : Exception()

private fun String.quotedForShell(): String = "'${replace("'", "'\\''")}'"

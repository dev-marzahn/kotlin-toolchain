package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.ProcessLeak
import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.processes.startLongLivedProcess
import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val MaxTimeToConnect = 5.seconds
private val ConnectionCheckInterval = 200.milliseconds
private val MaxTimeToComplete = 10.seconds

class Adb(private val executable: Path) {

    suspend fun chooseDevice(serialNumber: String? = null): AndroidDevice {
        completeEvenIfCancelled(["start-server"])
        val connected = devicesOnceConnected(serialNumber)
        val candidates = connected.filter { it.isReady && it.matches(serialNumber) }
        val chosen = candidates.singleOrNull()
            ?: throw AndroidDeviceTestsException(noChoiceMessage(serialNumber, connected))
        return AndroidDevice(chosen.serialNumber, this)
    }

    private tailrec suspend fun devicesOnceConnected(
        serialNumber: String?,
        timeLeft: Duration = MaxTimeToConnect,
    ): List<ConnectedDevice> {
        val devices = connectedDevices()
        val isConnecting = devices.any { it.isConnecting && it.matches(serialNumber) }
        if (!isConnecting || timeLeft <= Duration.ZERO) return devices
        delay(ConnectionCheckInterval)
        return devicesOnceConnected(serialNumber, timeLeft - ConnectionCheckInterval)
    }

    private suspend fun connectedDevices(): List<ConnectedDevice> =
        run(["devices"]).outputIfSuccessful().lines()
            .filter { '\t' in it }
            .map { ConnectedDevice(it.substringBefore('\t'), state = it.substringAfter('\t').trim()) }

    internal suspend fun run(arguments: List<String>): ProcessResult.WithMergedOutputs =
        run(arguments, ProcessOutputMode.captureMergedStreams())

    internal suspend fun <R : ProcessResult> run(arguments: List<String>, outputMode: ProcessOutputMode<R>): R =
        runProcess(command = commandLine(arguments), outputMode = outputMode, input = ProcessInput.Empty)

    @OptIn(ProcessLeak::class)
    internal suspend fun completeEvenIfCancelled(arguments: List<String>) {
        withContext(NonCancellable + Dispatchers.IO) {
            val process = startLongLivedProcess(command = commandLine(arguments))
            val exitCode = withTimeoutOrNull(MaxTimeToComplete) { process.exitCode.await() }
            if (exitCode == null) {
                val _ = ProcessHandle.of(process.pid).getOrNull()?.destroyForcibly()
            }
        }
    }

    private fun commandLine(arguments: List<String>): List<String> = [executable.pathString] + arguments
}

internal fun ProcessResult.WithMergedOutputs.outputIfSuccessful(): String {
    if (exitCode.value != 0) {
        throw AndroidDeviceTestsException("'${command.joinToString(" ")}' failed:\n${stdoutAndStderr.trim()}")
    }
    return stdoutAndStderr
}

private data class ConnectedDevice(val serialNumber: String, val state: String) {
    val isReady: Boolean get() = state == "device"
    val isConnecting: Boolean get() = state in ["offline", "connecting", "authorizing"]

    fun matches(requestedSerialNumber: String?): Boolean =
        requestedSerialNumber == null || requestedSerialNumber == serialNumber

    override fun toString(): String = if (isReady) serialNumber else "$serialNumber ($state)"
}

private fun noChoiceMessage(serialNumber: String?, connected: List<ConnectedDevice>): String {
    if (connected.isEmpty()) {
        return "No Android device is connected. Connect a device with USB debugging or start an emulator."
    }
    val problem = when {
        serialNumber != null -> "The Android device $serialNumber is not connected or not ready."
        connected.none { it.isReady } -> "No connected Android device is ready."
        else -> "Several Android devices are connected. Choose one by its serial number."
    }
    return "$problem Connected devices:\n${connected.joinToString("\n") { "- $it" }}"
}

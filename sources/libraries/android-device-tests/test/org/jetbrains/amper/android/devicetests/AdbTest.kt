package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@EnabledOnOs(OS.MAC, OS.LINUX)
class AdbTest {

    @TempDir
    lateinit var directory: Path

    @Test
    fun `a run that is cancelled while the adb server starts leaves it running`() = runBlocking {
        val gate = Gate(directory)
        val adb = FakeAdb(directory).install(serverIsRunning = false, startingServer = gate.waitInScript())

        val run = launch(Dispatchers.IO) { val _ = Adb(adb.executable).chooseDevice() }
        gate.awaitScript()
        run.cancel()
        seeAProcessKilledByItsCancellation()
        gate.open()
        withTimeout(30.seconds) { run.join() }

        assertTrue(adb.serverIsRunning)
    }

    private suspend fun seeAProcessKilledByItsCancellation() = coroutineScope {
        val started = CompletableDeferred<Unit>()
        val run = launch(Dispatchers.IO) {
            val _ = runProcess(
                command = ["sleep", "600"],
                outputMode = ProcessOutputMode.Discard,
                input = ProcessInput.Empty,
                onStart = { started.complete(Unit) },
            )
        }
        started.await()
        run.cancelAndJoin()
    }

    @Test
    fun `a device that is still connecting is waited for`() {
        for (stateAtFirst in ["offline", "connecting", "authorizing"]) {
            val adb = FakeAdb(directory).install(devices = "1A2B3C\tdevice", devicesAtFirst = "1A2B3C\t$stateAtFirst")

            assertEquals("1A2B3C", chooseDevice(adb), stateAtFirst)
        }
    }

    @Test
    fun `a device that is still connecting counts among several`() {
        val adb = FakeAdb(directory).install(
            devices = "emulator-5554\tdevice\n1A2B3C\tdevice",
            devicesAtFirst = "emulator-5554\tdevice\n1A2B3C\tauthorizing",
        )

        val _ = assertFailsWith<AndroidDeviceTestsException> { chooseDevice(adb) }
    }

    @Test
    fun `the device named by its serial number is chosen among several`() {
        val adb = FakeAdb(directory).install(devices = "emulator-5554\tdevice\n1A2B3C\tdevice")

        assertEquals("1A2B3C", chooseDevice(adb, "1A2B3C"))
    }

    @Test
    fun `the only device that is ready is chosen without a serial number`() {
        val adb = FakeAdb(directory).install(devices = "emulator-5556\toffline\n1A2B3C\tdevice")

        assertEquals("1A2B3C", chooseDevice(adb))
    }

    @Test
    fun `several devices are an error that lists them and says how to choose`() {
        val message = failureToChoose("emulator-5554\tdevice\n1A2B3C\tdevice")

        assertContains(message, "emulator-5554")
        assertContains(message, "1A2B3C")
        assertContains(message, "serial number")
    }

    @Test
    fun `a device that is not ready is listed with its state`() {
        val message = failureToChoose("1A2B3C\tunauthorized", serialNumber = "1A2B3C")

        assertContains(message, "1A2B3C (unauthorized)")
    }

    @Test
    fun `no device is an error that says to connect one`() {
        assertContains(failureToChoose(""), "Connect")
    }

    @Test
    fun `an unknown serial number is an error that lists the connected devices`() {
        val message = failureToChoose("emulator-5554\tdevice", serialNumber = "1A2B3C")

        assertContains(message, "1A2B3C")
        assertContains(message, "emulator-5554")
    }

    private fun failureToChoose(devices: String, serialNumber: String? = null): String =
        assertFailsWith<AndroidDeviceTestsException> {
            chooseDevice(FakeAdb(directory).install(devices = devices), serialNumber)
        }.message

    private fun chooseDevice(adb: FakeAdb, serialNumber: String? = null): String {
        lateinit var device: AndroidDevice
        runTest { device = Adb(adb.executable).chooseDevice(serialNumber) }
        return device.serialNumber
    }
}

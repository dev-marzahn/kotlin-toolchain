package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@EnabledOnOs(OS.MAC, OS.LINUX)
class AdbTest {

    @TempDir
    lateinit var directory: Path

    @Test
    fun `an adb server that the run started is stopped, also after a failure`() {
        val adb = FakeAdb(directory).install(serverIsRunning = false)

        val _ = assertFailsWith<IllegalStateException> {
            runBlocking {
                withAdb(adb.executable) {
                    assertTrue(adb.serverIsRunning)
                    error("The build failed")
                }
            }
        }

        assertFalse(adb.serverIsRunning)
    }

    @Test
    fun `an adb server that already ran keeps running`() {
        val adb = FakeAdb(directory).install(serverIsRunning = true)

        assertEquals(SERIAL, chooseDevice(adb))

        assertTrue(adb.serverIsRunning)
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

    private fun chooseDevice(adb: FakeAdb, serialNumber: String? = null): String = runBlocking {
        withAdb(adb.executable) { it.chooseDevice(serialNumber).serialNumber }
    }
}

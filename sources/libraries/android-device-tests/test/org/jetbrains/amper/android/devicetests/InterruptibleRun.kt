package org.jetbrains.amper.android.devicetests

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import java.nio.file.Path
import kotlin.concurrent.thread
import kotlin.io.path.Path
import kotlin.io.path.pathString
import kotlin.test.assertFailsWith

object InterruptibleRun {

    fun start(directoryOfAdb: Path): Process = ProcessBuilder(
        ProcessHandle.current().info().command().get(),
        "-cp", System.getProperty("java.class.path"),
        InterruptibleRun::class.java.name,
        directoryOfAdb.pathString,
    ).start()

    @JvmStatic
    fun main(arguments: Array<String>) = runBlocking {
        val directory = Path(arguments.single())
        val adb = FakeAdb(directory)
        val run = launch(Dispatchers.Default) {
            val _ = Adb(adb.executable).chooseDevice().runTests(testApp) { println("A test started") }
        }
        Runtime.getRuntime().addShutdownHook(thread(start = false) { cancelDuringShutdown(run, Gate(directory)) })
        run.join()
    }

    private fun cancelDuringShutdown(run: Job, stopping: Gate) = runBlocking {
        val _ = launch(Dispatchers.IO) {
            stopping.awaitScript()
            seeAProcessKilledByTheShutdown()
            stopping.open()
        }
        run.cancelAndJoin()
    }

    private suspend fun seeAProcessKilledByTheShutdown() {
        val _ = assertFailsWith<IllegalStateException> {
            runProcess(command = ["sleep", "600"], outputMode = ProcessOutputMode.Discard, input = ProcessInput.Empty)
        }
    }
}

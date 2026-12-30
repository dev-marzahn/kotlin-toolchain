package org.jetbrains.amper.cli.profiling

import jdk.jfr.consumer.RecordingFile
import org.jetbrains.amper.cli.cliCommand
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val COMMAND_OUTPUT = "This build of the Kotlin Toolchain sends no usage statistics."

@EnabledOnOs(OS.MAC, OS.LINUX)
class ProfilerTest {

    @TempDir
    lateinit var tempDir: Path

    private val snapshot by lazy { tempDir / "snapshot.jfr" }

    @Test
    fun `a profiled command writes a snapshot with samples`() = runTestWithMdc {
        val output = runProfiledCommand()

        assertContains(output, COMMAND_OUTPUT)
        assertContains(RecordingFile.readAllEvents(snapshot).map { it.eventType.name }, "profiler.WallClockSample")
    }

    @Test
    fun `on Windows a profiled command says that there is no profiler and still runs`() = runTestWithMdc {
        val output = runProfiledCommand(jvmOptions = "-Dos.name=Windows -Dstdout.encoding=UTF-8")

        assertContains(output, "The profiler is not available on Windows")
        assertContains(output, COMMAND_OUTPUT)
        assertFalse(snapshot.exists(), output)
    }

    private suspend fun runProfiledCommand(jvmOptions: String = ""): String {
        val result = runProcess(
            workingDir = tempDir,
            command = cliCommand(
                home = tempDir,
                sharedCache = tempDir / "cache",
                "--profile", "--profiler-snapshot-path=${snapshot.pathString}", "data-collection-consent", "show",
            ),
            configureEnvironment = {
                put("CLASSPATH", System.getProperty("java.class.path"))
                put("LOCALAPPDATA", tempDir.pathString)
                put("JAVA_TOOL_OPTIONS", jvmOptions)
            },
            outputMode = ProcessOutputMode.captureMergedStreams(),
            input = ProcessInput.Empty,
        )
        assertEquals(0, result.exitCode.value, result.stdoutAndStderr)
        return result.stdoutAndStderr
    }
}

package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.processes.output.ProcessOutputListener
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val atMostTwoTasksAtOnce = "-XX:ActiveProcessorCount=1"
private val printedProcess = Regex("process (\\d+) started by (\\d+)")
private val printedChildProcess = Regex("child process (\\d+)")

@Tag("cli-test-group-plugins")
class PluginTaskProcessTest : CliTestBase() {

    @Test
    fun `a task gets every kind of argument in a Java process of its own`() = runSlowTest {
        val result = runCli(taskProcessProject(), "task", ":app:describe@plugin")

        with(result) {
            assertStdoutContains(
                """text=[one, two "quoted" ü] count=8 flag=true names=[first, second] ports={http=80, https=443}""",
            )
            assertStdoutContains("owner=Ada true null 36 {age: 36, level: High, name: Ada, nickname: null}")
            assertStdoutContains("same module=true true")
            assertStdoutContains("directory=src KotlinJavaSources=[src]")
            assertStdoutContains("classpath has the jar=true jar exists=true")
            assertStdoutContains("java=${DefaultVersions.jdk}")
        }
    }

    @Test
    fun `the process of a task ends with the run although the plugin left a thread running`() = runSlowTest {
        val projectDir = taskProcessProject()

        runCli(projectDir, "task", ":app:linger@plugin").assertTaskRanInEndedProcess()
        runCli(
            projectDir, "task", ":app:lingerAndFail@plugin",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        ).assertTaskRanInEndedProcess()
    }

    @Test
    fun `the process of a task ends with a cancelled run`() = runSlowTest {
        val cancelRunOnceTheTaskRuns = object : ProcessOutputListener {
            override fun onStdoutLine(line: String, pid: Long) {
                if (printedProcess in line) assertTrue(ProcessHandle.of(pid).get().destroy())
            }

            override fun onStderrLine(line: String, pid: Long) = Unit
        }

        runCli(
            taskProcessProject(), "task", ":app:waitForever@plugin",
            expectedExitCode = null,
            assertEmptyStdErr = false,
            outputListener = cancelRunOnceTheTaskRuns,
        ).assertTaskRanInEndedProcess()
    }

    @Test
    fun `a line that an interrupted thread prints after its task ended still names the task`() = runSlowTest {
        val result = runCli(taskProcessProject(), "task", ":app:waitForLeftThread@plugin")

        result.assertStdoutContains("[app][leaveThread@plugin] printed after the task ended")
        result.assertStdoutContains("[app][waitForLeftThread@plugin] found marker")
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "The plugin starts 'sleep'")
    fun `a task that ends its process fails the build and leaves no child process`() = runSlowTest {
        val result = runCli(
            taskProcessProject(), "task", ":app:exitWithChild@plugin",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )

        assertProcessEnded(printedChildProcess.pidIn(result.stdout))
        result.assertStderrContains(
            "ERROR: Task ':app:exitWithChild@plugin' failed: " +
                    "The Java process for the tasks of plugins ended with exit code 3"
        )
    }

    @Test
    fun `a check that ends its process does not fail the checks that start later`() = runSlowTest {
        val result = runCli(
            taskProcessProject(), "check", "exit", "exitToo", "exitAsWell",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
            amperJvmArgs = [atMostTwoTasksAtOnce],
        )

        val processes = printedProcess.findAll(result.stdout).map { it.groupValues[1] }.toSet()
        assertTrue(processes.size > 1, "The last check should run in a new process, but all ran in $processes")
        result.assertStderrContains(
            "ERROR: Tasks ':app:exit@plugin', ':app:exitAsWell@plugin', ':app:exitToo@plugin' failed: " +
                    "The Java process for the tasks of plugins ended with exit code 3"
        )
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "The Java that can't start is a shell script")
    fun `a check whose process can't start fails with its name`() = runSlowTest {
        val jdkHome = createJdk(insteadOfRunningPluginTasks = "exit 7")

        runCli(
            taskProcessProject(), "check", "exit",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
            configureEnvironment = { put("JAVA_HOME", jdkHome.pathString) },
        ).assertStderrContains(
            "ERROR: Task ':app:exit@plugin' failed: " +
                    "The Java process for the tasks of plugins can't start: it ended with exit code 7"
        )
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "The Java that never connects is a shell script")
    fun `a failed task ends the run while the process of another task has not connected`() = runSlowTest {
        val processStarted = tempRoot / "process-started"
        assertEquals(0, ProcessBuilder("mkfifo", processStarted.pathString).start().waitFor())
        val jdkHome = createJdk(
            insteadOfRunningPluginTasks = "echo \"process $$ started by \$PPID\"; echo > '$processStarted'; " +
                    "sleep 60 && echo 'nothing ended the process'; exit 1"
        )
        val projectDir = taskProcessProject()
        (projectDir / "app/src/main.kt").writeText(
            """
            fun main() {
                error("Failing on purpose" + java.io.File("$processStarted").readText())
            }
            """.trimIndent()
        )

        val result = runCli(
            projectDir, "task", ":app:linger@plugin", ":app:runJvm",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
            configureEnvironment = { put("JAVA_HOME", jdkHome.pathString) },
        )

        result.assertStderrContains("ERROR: Task ':app:runJvm' failed: Process failed with exit code 1")
        assertFalse("nothing ended the process" in result.stdout, result.stdout)
        result.assertTaskRanInEndedProcess()
    }

    private fun taskProcessProject(): Path = testProject("extensibility/task-process")

    private fun AmperCliResult.assertTaskRanInEndedProcess() {
        val [_, taskPid, parentPid] = checkNotNull(printedProcess.find(stdout)) { stdout }.groupValues
        assertEquals(pid, parentPid.toLong(), "The CLI should start the process of the task")
        assertProcessEnded(taskPid.toLong())
    }

    private fun Regex.pidIn(output: String): Long = checkNotNull(find(output)) { output }.groupValues[1].toLong()

    private fun assertProcessEnded(pid: Long) {
        assertTrue(ProcessHandle.of(pid).isEmpty, "Process $pid should have ended")
    }

    private fun createJdk(insteadOfRunningPluginTasks: String): Path {
        val realJdkHome = Path(System.getProperty("java.home"))
        val jdkHome = tempRoot / "jdk"
        linkEntries(from = realJdkHome, to = jdkHome, except = "bin")
        linkEntries(from = realJdkHome / "bin", to = jdkHome / "bin", except = "java")

        val java = jdkHome / "bin/java"
        java.writeText(
            """
            #!/bin/sh
            case "$*" in *amper.plugins.runner*) $insteadOfRunningPluginTasks ;; esac
            exec "${realJdkHome / "bin/java"}" "$@"
            """.trimIndent()
        )
        java.setPosixFilePermissions(PosixFilePermissions.fromString("rwxr-xr-x"))
        return jdkHome
    }

    private fun linkEntries(from: Path, to: Path, except: String) {
        to.createDirectories()
        for (entry in from.listDirectoryEntries().filter { it.name != except }) {
            val _ = (to / entry.name).createSymbolicLinkPointingTo(entry)
        }
    }
}

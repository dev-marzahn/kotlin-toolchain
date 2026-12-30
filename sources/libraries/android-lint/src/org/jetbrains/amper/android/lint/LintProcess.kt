package org.jetbrains.amper.android.lint

import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import java.io.File
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.writeText

private const val MAX_HEAP = "2g"

private val LAUNCHER_ENDING_ALL_THREADS_AFTER_A_CRASH = """
    public class LintLauncher {
        public static void main(String[] arguments) {
            int exitCode = 1;
            try {
                exitCode = new com.android.tools.lint.Main().run(arguments);
            } catch (Throwable crash) {
                crash.printStackTrace();
            } finally {
                System.exit(exitCode);
            }
        }
    }
""".trimIndent()

internal class LintProcess(private val java: Path, private val classpath: List<Path>, directory: Path) {
    private val launcher = directory / "LintLauncher.java"

    suspend fun run(arguments: List<String>): ProcessResult.WithOutputs {
        launcher.writeText(LAUNCHER_ENDING_ALL_THREADS_AFTER_A_CRASH)
        return runProcess(
            command = [
                java.pathString,
                "-Xmx$MAX_HEAP",
                "-XX:+ExitOnOutOfMemoryError",
                "-Djava.awt.headless=true",
                "-cp",
                classpath.joinToString(File.pathSeparator),
                launcher.pathString,
            ] + arguments,
            outputMode = ProcessOutputMode.capture(),
            input = ProcessInput.Empty,
        )
    }
}

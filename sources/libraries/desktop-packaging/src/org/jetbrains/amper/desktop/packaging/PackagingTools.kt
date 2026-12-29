package org.jetbrains.amper.desktop.packaging

import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.system.info.OsFamily
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.pathString

internal suspend fun runJdkTool(jdkHome: Path, name: String, arguments: List<String>) {
    val executable = jdkHome / "bin" / if (OsFamily.current.isWindows) "$name.exe" else name
    if (!executable.exists()) {
        throw DesktopPackagingException("The JDK in '$jdkHome' has no $name, which packaging a desktop app needs")
    }
    runPackagingTool(executable, arguments)
}

@IgnorableReturnValue
internal suspend fun runPackagingTool(executable: Path, arguments: List<String>): String {
    val result = runProcess(
        command = [executable.pathString] + arguments,
        outputMode = ProcessOutputMode.captureMergedStreams(),
    )
    if (result.exitCode.value != 0) {
        throw DesktopPackagingException(
            "${executable.name} failed with exit code ${result.exitCode.value}:\n${result.stdoutAndStderr.trim()}"
        )
    }
    return result.stdoutAndStderr
}

package org.jetbrains.amper.cli.test.utils

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import java.nio.file.Path
import kotlin.io.path.pathString

internal suspend fun withMounted(dmg: Path, volume: Path, block: suspend (volume: Path) -> Unit) {
    runTool("/usr/bin/hdiutil", "attach", "-nobrowse", "-readonly", "-mountpoint", volume.pathString, dmg.pathString)
    try {
        block(volume)
    } finally {
        withContext(NonCancellable) {
            runTool("/usr/bin/hdiutil", "detach", "-force", volume.pathString)
        }
    }
}

@IgnorableReturnValue
internal suspend fun runTool(vararg command: String): String =
    runProcess(command = command.toList(), outputMode = ProcessOutputMode.capture()).checkExitCodeIsZero().stdout

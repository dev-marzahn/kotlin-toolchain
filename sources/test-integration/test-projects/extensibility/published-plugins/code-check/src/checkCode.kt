package com.example.check

import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.Configurable
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText

@Configurable
interface CodeCheckSettings {
    val maxLineLength: Int get() = 120
}

@TaskAction
fun checkCode(settings: CodeCheckSettings, @Input logging: Classpath, @Output report: Path) {
    LoggerFactory.getLogger("code-check").info("Checking with {}", logging.resolvedFiles)
    report.createParentDirectories().writeText("max: ${settings.maxLineLength}")
}

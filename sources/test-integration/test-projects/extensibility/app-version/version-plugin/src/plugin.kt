package com.example

import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists

@TaskAction
fun writeAppVersion(@Input source: Path, @Output output: Path) {
    if (!source.exists()) return
    println("writing the version")
    source.copyTo(output.createParentDirectories(), overwrite = true)
}

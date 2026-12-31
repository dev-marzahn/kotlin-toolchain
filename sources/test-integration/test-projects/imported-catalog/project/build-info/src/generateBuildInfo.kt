package com.example.build.info

import org.jetbrains.amper.plugins.Configurable
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText

@Configurable
interface BuildInfoSettings {
    val serverVersion: String
}

@TaskAction
fun generateBuildInfo(serverVersion: String, @Output directory: Path) {
    (directory.createDirectories() / "buildInfo.kt").writeText("const val SERVER_VERSION = \"$serverVersion\"\n")
}

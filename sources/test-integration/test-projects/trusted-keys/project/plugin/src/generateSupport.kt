package com.example.plugin

import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText

@TaskAction
fun generateSupport(@Output directory: Path) {
    val support = checkNotNull(object {}.javaClass.getResource("/plugin-support.txt")) {
        "plugin-support.txt is missing"
    }.readText()
    (directory.createDirectories() / "support.kt").writeText("const val PLUGIN_SUPPORT = \"$support\"\n")
}

package com.example

import org.jetbrains.amper.plugins.CompilationType
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.ModuleSources
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.PlatformSources
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.writeText

@TaskAction
fun printModuleSources(@Input sources: ModuleSources) {
    println("directories=${sources.sourceDirectories.map { it.name }}")
}

@TaskAction
fun printPlatformSources(@Input sources: PlatformSources) {
    println("elements=${sources.sources.size}")
    for (compilationSources in sources.sources) {
        val suffix = if (compilationSources.compilation == CompilationType.Test) " tests" else ""
        println("${compilationSources.platform}$suffix=${compilationSources.sourceDirectories.map { it.name }}")
    }
}

@TaskAction
fun generateTests(@Output directory: Path) {
    (directory.createDirectories() / "GeneratedTest.kt").writeText("class GeneratedTest")
}

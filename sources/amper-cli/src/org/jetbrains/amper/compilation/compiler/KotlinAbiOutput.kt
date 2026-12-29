package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.stdlib.io.path.mergeDirectory
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

internal class KotlinAbiOutput(private val directory: Path, private val classesDirectory: Path) {

    private val compiledDirectory: Path = directory.resolveSibling("${directory.name}-new")

    val compilerArguments: List<String>
        get() {
            val pluginJar = ExtraClasspath.KOTLIN_ABI_PLUGIN.findJarsInDistribution().single()
            return [
                "-Xplugin=${pluginJar.pathString}",
                "-P",
                "plugin:org.jetbrains.kotlin.jvm.abi:outputDir=${compiledDirectory.pathString}",
            ]
        }

    inline fun update(compile: () -> Unit) {
        compiledDirectory.deleteRecursively()
        compiledDirectory.createDirectories()
        val timesBefore = modificationTimes()
        compile()
        val notCompiled = modificationTimes().filter { [path, time] -> timesBefore[path] == time }.keys
        directory.mergeDirectory(newFiles = compiledDirectory, keptFiles = notCompiled)
    }

    private fun modificationTimes(): Map<Path, FileTime> =
        classesDirectory.walk().associate { it.relativeTo(classesDirectory) to it.getLastModifiedTime() }
}

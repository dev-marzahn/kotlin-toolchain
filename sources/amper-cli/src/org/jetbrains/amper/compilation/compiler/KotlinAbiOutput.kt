package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.stdlib.io.path.replaceDirectoryIfDifferent
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.name
import kotlin.io.path.pathString

internal class KotlinAbiOutput(private val directory: Path) {

    private val newDirectory: Path = directory.resolveSibling("${directory.name}-new")

    val compilerArguments: List<String>
        get() {
            val pluginJar = ExtraClasspath.KOTLIN_ABI_PLUGIN.findJarsInDistribution().single()
            return [
                "-Xplugin=${pluginJar.pathString}",
                "-P",
                "plugin:org.jetbrains.kotlin.jvm.abi:outputDir=${newDirectory.pathString}",
            ]
        }

    fun prepare() {
        newDirectory.deleteRecursively()
        newDirectory.createDirectories()
    }

    fun publish() {
        directory.replaceDirectoryIfDifferent(newDirectory)
    }
}

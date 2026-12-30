package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.runtime.fallBackToJvmCompiler
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.kotlin.native.KonanDistribution
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.pathString

private val bundledPluginNames: List<String> = [
    "kotlin-allopen-compiler-plugin",
    "kotlin-compose-compiler-plugin",
    "kotlin-noarg-compiler-plugin",
    "kotlin-power-assert-compiler-plugin",
    "kotlin-serialization-compiler-plugin",
]

internal fun findBundledKonanCommand(
    konanDistribution: KonanDistribution,
    jdk: Jdk,
    toolArguments: List<String>,
): List<String>? {
    val reasonAgainstBundled = reasonAgainstBundledKonanCompiler(konanDistribution, toolArguments)
    if (reasonAgainstBundled != null) return fallBackToJvmCompiler(reasonAgainstBundled)
    val executable = findBundledExecutable("konan-compiler")
        ?: return fallBackToJvmCompiler("the distribution contains no konan-compiler")
    val konanHome = konanDistribution.homeDir.pathString
    return [
        executable.pathString,
        "-Xmx3g",
        "-Dkonan.home=$konanHome",
        "-Dkotlin.home=$konanHome",
        "-Djava.home=${jdk.homeDir.pathString}",
    ]
}

internal fun reasonAgainstBundledKonanCompiler(
    konanDistribution: KonanDistribution,
    toolArguments: List<String>,
): String? {
    val requestedVersion = konanDistribution.kotlinVersion
    if (KotlinVersion(requestedVersion) != bundledKotlinVersion) {
        return "the bundled Kotlin/Native compiler has version ${bundledKotlinVersion.notation}, not $requestedVersion"
    }
    val missingPlugin = pluginClasspathNamedIn(toolArguments, compilerDirectory = konanDistribution.homeDir)
        .find { !isBundledPlugin(it) }
        ?: return null
    return "the bundled Kotlin/Native compiler doesn't contain the plugin ${missingPlugin.pathString}"
}

private fun isBundledPlugin(plugin: Path): Boolean = bundledPluginNames.any(plugin.name::startsWith)

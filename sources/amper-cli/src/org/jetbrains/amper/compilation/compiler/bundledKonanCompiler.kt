package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.kotlin.native.KonanDistribution
import kotlin.io.path.Path
import kotlin.io.path.name
import kotlin.io.path.pathString

private const val pluginOption = "-Xplugin="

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
    if (KotlinVersion(konanDistribution.kotlinVersion) != bundledKotlinVersion) return null
    if (!toolArguments.all(::usesOnlyBundledPlugins)) return null
    val executable = findBundledExecutable("konan-compiler") ?: return null
    val konanHome = konanDistribution.homeDir.pathString
    return [
        executable.pathString,
        "-Xmx3g",
        "-Dkonan.home=$konanHome",
        "-Dkotlin.home=$konanHome",
        "-Djava.home=${jdk.homeDir.pathString}",
    ]
}

private fun usesOnlyBundledPlugins(argument: String): Boolean {
    if (!argument.startsWith(pluginOption)) return true
    return argument.removePrefix(pluginOption).split(",").all { path ->
        bundledPluginNames.any(Path(path).name::startsWith)
    }
}

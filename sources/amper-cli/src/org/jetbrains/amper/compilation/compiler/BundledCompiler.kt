package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.lazyload.distributionRoot
import org.jetbrains.amper.cli.runtime.fallBackToJvmCompiler
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.jdk.provisioning.majorVersion
import java.nio.file.Path
import kotlin.io.path.pathString

private val bundledJavaVersion = Runtime.version().feature()

private val supportedPlugins =SupportedCompilerPlugins(
    kotlinPluginIds = standalonePluginIds + "org.jetbrains.kotlin.parcelize",
    thirdPartyPlugins = bundledThirdPartyPlugins,
)

private val prefixesOfJavacOptionsLoadingClasses: List<String> = ["-J", "-proc", "--processor", "-Xplugin"]

internal class BundledCompiler private constructor(private val executable: Path) {

    fun kotlinCompiler(version: KotlinVersion): StandaloneKotlinCompiler? {
        if (version != bundledKotlinVersion) return null
        return StandaloneKotlinCompiler(
            command = [executable.pathString, "kotlinc"],
            incrementalCommand = [executable.pathString, "kotlinc-incremental"],
            home = distributionRoot,
            sourceExtensions = ["kt", "java"],
            supportedPlugins = supportedPlugins,
            readableJdks = ReadableJdks.OfBundledCompiler,
            generatesAbi = true,
        )
    }

    fun javacCommand(jdk: Jdk, options: List<String>): List<String>? {
        val unsupportedOption = options.find { option -> prefixesOfJavacOptionsLoadingClasses.any(option::startsWith) }
        if (unsupportedOption != null) {
            return fallBackToJvmCompiler("the bundled Java compiler doesn't support the option $unsupportedOption")
        }
        if (jdk.majorVersion != bundledJavaVersion) {
            return fallBackToJvmCompiler("the bundled Java compiler has version $bundledJavaVersion, not ${jdk.majorVersion}")
        }
        return [executable.pathString, "-Djava.home=${jdk.homeDir.pathString}", "javac"]
    }

    companion object {
        fun findInDistribution(): BundledCompiler? = findBundledExecutable("kotlin-compiler")?.let(::BundledCompiler)
    }
}

internal fun bundledOrJdkJavacCommand(jdk: Jdk, options: List<String>): List<String> {
    val bundledCompiler = BundledCompiler.findInDistribution()
        ?: fallBackToJvmCompiler("the distribution contains no kotlin-compiler")
    return bundledCompiler?.javacCommand(jdk, options) ?: listOf(jdk.javacExecutable.pathString)
}

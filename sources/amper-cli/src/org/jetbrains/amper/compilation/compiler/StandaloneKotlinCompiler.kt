/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.context.AmperProjectTempRoot
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.compilation.KotlinUserSettings
import org.jetbrains.amper.compilation.ProblemReportingCompilerOutputListener
import org.jetbrains.amper.compilation.withKotlinCompilerArgFile
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.core.downloader.Downloader
import org.jetbrains.amper.core.extract.ExtractOptions
import org.jetbrains.amper.core.extract.extractFileToCacheLocation
import org.jetbrains.amper.events.sink.OperationEventSink
import org.jetbrains.amper.events.sink.operationEventScope
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.stdlib.url.CustomizableUrl
import org.jetbrains.amper.system.info.Arch
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.system.info.SystemInfo
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.pathString

private val kotlinReleases = CustomizableUrl(
    "https://github.com/JetBrains/kotlin/releases/download", "KOTLIN_TOOLCHAIN_KOTLIN_RELEASES_DOWNLOAD_ROOT_URL")

internal val standalonePluginIds: Set<String> = [
    "androidx.compose.compiler.plugins.kotlin",
    "org.jetbrains.kotlin.allopen",
    "org.jetbrains.kotlin.lombok",
    "org.jetbrains.kotlin.noarg",
    "org.jetbrains.kotlin.powerassert",
    "org.jetbrains.kotlinx.serialization",
]

internal class KotlinIncrementalState(val cacheDirectory: Path, val classpathSnapshotsDirectory: Path)

internal class StandaloneKotlinCompiler(
    private val command: List<String>,
    private val incrementalCommand: List<String>?,
    private val home: Path,
    private val sourceExtensions: Set<String>,
    private val supportedPlugins: SupportedCompilerPlugins,
    private val readableJdks: ReadableJdks,
    val generatesAbi: Boolean,
) {
    val compilesIncrementally: Boolean
        get() = incrementalCommand != null

    fun supports(sourceFiles: List<Path>, settings: KotlinUserSettings): Boolean =
        sourceFiles.all { it.extension in sourceExtensions } && supportedPlugins.containsAllOf(settings)

    context(problemReporter: ProblemReporter)
    suspend fun compile(
        processRunner: ProcessRunner,
        tempRoot: AmperProjectTempRoot,
        jdk: Jdk,
        moduleName: String,
        arguments: List<String>,
        incrementalState: KotlinIncrementalState?,
    ) {
        readableJdks.requireReadable(jdk, moduleName)
        val outputListener = ProblemReportingCompilerOutputListener(
            reporter = problemReporter,
            moduleName = moduleName,
            workingDir = tempRoot.path,
            logger = logger,
            formatText = ::undoDecapitalization,
        )
        val result = withKotlinCompilerArgFile(arguments, tempRoot) { argumentsFile ->
            processRunner.runProcess(
                workingDir = tempRoot.path,
                command = commandFor(incrementalState) + listOf(
                    "-Djava.home=${jdk.homeDir.pathString}",
                    "-Dkotlin.home=${home.pathString}",
                    "@${argumentsFile.pathString}",
                ),
                outputMode = ProcessOutputMode.listen(outputListener),
            )
        }
        if (result.exitCode.value != 0) {
            userReadableError("Kotlin compilation failed with ${outputListener.errorCount} errors (see above)")
        }
    }

    private fun commandFor(incrementalState: KotlinIncrementalState?): List<String> {
        if (incrementalState == null) return command
        val incrementalCommand = checkNotNull(incrementalCommand) { "This compiler doesn't compile incrementally" }
        return incrementalCommand +
                incrementalState.cacheDirectory.pathString +
                incrementalState.classpathSnapshotsDirectory.pathString
    }

    companion object {
        private val logger = LoggerFactory.getLogger(StandaloneKotlinCompiler::class.java)

        fun isAvailableFor(settings: KotlinUserSettings): Boolean =
            supportedPlugins(settings.compilerVersion)?.containsAllOf(settings) == true

        private fun supportedPlugins(version: KotlinVersion): SupportedCompilerPlugins? {
            BundledCompiler.findInDistribution()?.kotlinCompiler(version)?.let { return it.supportedPlugins }
            return if (releasedArchiveSuffix(version) != null) SupportedCompilerPlugins(standalonePluginIds) else null
        }

        context(_: OperationEventSink)
        suspend fun provision(version: KotlinVersion, userCacheRoot: AmperUserCacheRoot): StandaloneKotlinCompiler? =
            BundledCompiler.findInDistribution()?.kotlinCompiler(version) ?: downloadRelease(version, userCacheRoot)

        context(_: OperationEventSink)
        private suspend fun downloadRelease(
            version: KotlinVersion,
            userCacheRoot: AmperUserCacheRoot,
        ): StandaloneKotlinCompiler? {
            val archiveSuffix = releasedArchiveSuffix(version) ?: return null
            val url = "${kotlinReleases.url}/v${version.notation}/kotlin-compiler-graalvm-native-image-$archiveSuffix"
            val archive = operationEventScope("downloading Kotlin compiler ${version.notation}") {
                Downloader.downloadFileToCacheLocation(url, userCacheRoot)
            }
            val home = operationEventScope("extracting Kotlin compiler ${version.notation}") {
                extractFileToCacheLocation(archive, userCacheRoot, ExtractOptions.STRIP_ROOT)
            }
            return StandaloneKotlinCompiler(
                command = [(home / "bin" / releaseExecutableName).pathString],
                incrementalCommand = null,
                home = home,
                sourceExtensions = ["kt"],
                supportedPlugins = SupportedCompilerPlugins(standalonePluginIds),
                readableJdks = ReadableJdks.OfReleasedCompiler,
                generatesAbi = false,
            )
        }
    }
}

private fun SupportedCompilerPlugins.containsAllOf(settings: KotlinUserSettings): Boolean =
    settings.freeCompilerArgs.none(::namesPlugin) && containsAll(settings.compilerPlugins)

private fun undoDecapitalization(message: String): String = message.replaceFirstChar { it.uppercaseChar() }

private val releaseExecutableName: String
    get() = if (OsFamily.current.isWindows) "kotlinc-native-image.exe" else "kotlinc-native-image"

private fun releasedArchiveSuffix(version: KotlinVersion): String? {
    if (!executablesRunOnThisMachine || !version.hasStandaloneCompiler()) return null
    val host = SystemInfo.CurrentHost
    return when (host.family to host.arch) {
        OsFamily.MacOs to Arch.Arm64 -> "macos-aarch64-${version.notation}.tar.gz"
        OsFamily.Linux to Arch.X64 -> "linux-x86_64-${version.notation}.tar.gz"
        OsFamily.Windows to Arch.X64 -> "windows-x86_64-${version.notation}.zip"
        else -> null
    }
}

package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.context.AmperProjectTempRoot
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.compilation.ProblemReportingCompilerOutputListener
import org.jetbrains.amper.compilation.ResolvedCompilerPlugin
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

private val builtInPluginIds: Set<String> = [
    "androidx.compose.compiler.plugins.kotlin",
    "org.jetbrains.kotlin.allopen",
    "org.jetbrains.kotlin.lombok",
    "org.jetbrains.kotlin.noarg",
    "org.jetbrains.kotlin.powerassert",
    "org.jetbrains.kotlinx.serialization",
]

internal class StandaloneKotlinCompiler(private val home: Path) {

    private val executable: Path
        get() = home / "bin" / if (OsFamily.current.isWindows) "kotlinc-native-image.exe" else "kotlinc-native-image"

    fun supports(sourceFiles: List<Path>, plugins: List<ResolvedCompilerPlugin>): Boolean =
        sourceFiles.all { it.extension == "kt" } && plugins.all { it.config.id in builtInPluginIds }

    context(problemReporter: ProblemReporter)
    suspend fun compile(
        processRunner: ProcessRunner,
        tempRoot: AmperProjectTempRoot,
        jdk: Jdk,
        moduleName: String,
        arguments: List<String>,
    ) {
        val outputListener = ProblemReportingCompilerOutputListener(
            reporter = problemReporter,
            moduleName = moduleName,
            workingDir = tempRoot.path,
            logger = logger,
        )
        val result = withKotlinCompilerArgFile(arguments, tempRoot) { argumentsFile ->
            processRunner.runProcess(
                workingDir = tempRoot.path,
                command = [
                    executable.pathString,
                    "-Djava.home=${jdk.homeDir.pathString}",
                    "-Dkotlin.home=${home.pathString}",
                    "@${argumentsFile.pathString}",
                ],
                outputMode = ProcessOutputMode.listen(outputListener),
            )
        }
        if (result.exitCode.value != 0) {
            userReadableError("Kotlin compilation failed with ${outputListener.errorCount} errors (see above)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(StandaloneKotlinCompiler::class.java)

        context(_: OperationEventSink)
        suspend fun provision(version: KotlinVersion, userCacheRoot: AmperUserCacheRoot): StandaloneKotlinCompiler? {
            if (!version.hasStandaloneCompiler()) return null
            val archiveSuffix = archiveSuffixFor(version, SystemInfo.CurrentHost) ?: return null
            val url = "${kotlinReleases.url}/v${version.notation}/kotlin-compiler-graalvm-native-image-$archiveSuffix"
            val archive = operationEventScope("downloading Kotlin compiler ${version.notation}") {
                Downloader.downloadFileToCacheLocation(url, userCacheRoot)
            }
            val home = operationEventScope("extracting Kotlin compiler ${version.notation}") {
                extractFileToCacheLocation(archive, userCacheRoot, ExtractOptions.STRIP_ROOT)
            }
            return StandaloneKotlinCompiler(home)
        }
    }
}

private fun archiveSuffixFor(version: KotlinVersion, host: SystemInfo): String? = when (host.family to host.arch) {
    OsFamily.MacOs to Arch.Arm64 -> "macos-aarch64-${version.notation}.tar.gz"
    OsFamily.Linux to Arch.X64 -> "linux-x86_64-${version.notation}.tar.gz"
    OsFamily.Windows to Arch.X64 -> "windows-x86_64-${version.notation}.zip"
    else -> null
}

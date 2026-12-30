package org.jetbrains.amper.android.packaging

import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString

enum class ResourceFormat { Binary, Proto }

class ResourceLinkRequest(
    val manifest: Path,
    val compiledResourcesByIncreasingPriority: List<Path>,
    val format: ResourceFormat,
    val outputs: LinkedResources,
)

class LinkedResources(directory: Path) {
    val archive: Path = directory.resolve("resources.ap_")
    val symbols: Path = directory.resolve("R.txt")
    val keepRules: Path = directory.resolve("aapt-rules.txt")
}

class Aapt2(private val buildTools: Path) {
    private val executable: Path
        get() = ["aapt2.exe", "aapt2"].map { buildTools / it }.first { it.exists() }

    suspend fun compile(resources: Path, output: Path) {
        run("compile", "--legacy", "--no-crunch", "--dir", resources.pathString, "-o", output.pathString)
    }

    suspend fun link(androidJar: Path, request: ResourceLinkRequest) {
        val overlays = request.compiledResourcesByIncreasingPriority.flatMap { listOf("-R", it.pathString) }
        val linkArguments = listOf(
            "link", "--auto-add-overlay", "--override-styles-instead-of-overlaying", "--no-version-vectors",
            "-I", androidJar.pathString,
            "--manifest", request.manifest.pathString,
            "-o", request.outputs.archive.pathString,
            "--output-text-symbols", request.outputs.symbols.pathString,
            "--proguard", request.outputs.keepRules.pathString,
        )
        run(linkArguments + formatArguments(request.format) + overlays)
    }

    private fun formatArguments(format: ResourceFormat): List<String> = when (format) {
        ResourceFormat.Binary -> []
        ResourceFormat.Proto -> ["--proto-format"]
    }

    suspend fun convertToBinary(protoArchive: Path, output: Path) {
        run("convert", "--output-format", "binary", "-o", output.pathString, protoArchive.pathString)
    }

    private suspend fun run(vararg arguments: String) = run(arguments.asList())

    private suspend fun run(arguments: List<String>) {
        val result = runProcess(
            command = listOf(executable.pathString) + arguments,
            outputMode = ProcessOutputMode.captureStderr(),
        )
        if (result.exitCode.value != 0) {
            throw AndroidPackagingException("Android resource processing failed:\n${result.stderr.trim()}")
        }
    }
}

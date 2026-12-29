package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.writeLines

private const val pluginName = "koin-compiler-plugin"
private const val hintsPackage = "org/koin/plugin/hints"
private const val unresolvedCallHint = "callsite_"

private val graphParts = Regex(
    """org\.koin\.([a-z0-9]+\.)*(dsl|module|annotation|context)\b|\b(jakarta|javax)\.inject\b|"""
            + """\b(koinApplication|koinConfiguration|withConfiguration)\b|\bKoinApplication\s*\(|\binstall\s*\(\s*Koin\b"""
)

internal class KoinGraph private constructor(
    contents: Map<File, String>,
    classpath: List<Path>,
    private val classesDirectory: Path,
    private val stateFile: Path,
) {
    val sources: Set<File> = contents.keys

    private val state: List<String> =
        contents.map { [file, content] -> "$file ${hashOf(content.toByteArray())}" } +
                classpath.flatMap(::describeHints)

    fun needsWholeModule(): Boolean = !stateFile.exists() || stateFile.readLines() != state || hasUnresolvedCalls()

    fun save() {
        stateFile.writeLines(state)
    }

    private fun hasUnresolvedCalls(): Boolean =
        hintsIn(classesDirectory).any { it.name.startsWith(unresolvedCallHint, ignoreCase = true) }

    companion object {
        fun from(arguments: K2JVMCompilerArguments, stateFile: Path): KoinGraph? {
            if (arguments.pluginClasspaths.orEmpty().none { File(it).name.startsWith(pluginName) }) return null
            return KoinGraph(
                contents = arguments.freeArgs.associate { File(it) to File(it).readText() }.filterValues(graphParts::containsMatchIn),
                classpath = arguments.classpathEntries(),
                classesDirectory = Path(checkNotNull(arguments.destination)),
                stateFile = stateFile,
            )
        }
    }
}

private fun describeHints(classpathEntry: Path): List<String> =
    if (classpathEntry.isDirectory()) hintsIn(classpathEntry).map { "$it ${hashOf(it.readBytes())}" }
    else ["$classpathEntry"]

private fun hintsIn(classesDirectory: Path): List<Path> {
    val directory = classesDirectory / hintsPackage
    return if (directory.isDirectory()) directory.listDirectoryEntries().sorted() else []
}

private fun hashOf(content: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(content).toHexString()

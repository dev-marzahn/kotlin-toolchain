package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity.OUTPUT
import org.jetbrains.kotlin.cli.common.messages.FilteringMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.ChangedFiles
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled
import org.jetbrains.kotlin.incremental.ClasspathSnapshotFiles
import org.jetbrains.kotlin.incremental.ConfigurationInputs
import org.jetbrains.kotlin.metadata.deserialization.BinaryVersion
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.platform.TargetPlatform
import java.io.File
import java.nio.file.Path
import java.util.function.Predicate
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.readLines
import kotlin.io.path.writeLines

private val prefixesOfArgumentsWithFiles = listOf("-classpath=", "-Xfragment-sources=")
private val sourceExtensions = setOf("kt", "java")

internal class IncrementalKotlinCompiler(
    private val cacheDirectory: Path,
    private val classpathSnapshots: ClasspathSnapshots,
    commandLine: List<String>,
) : CLICompiler<K2JVMCompilerArguments>() {

    private val compiler = K2JVMCompiler()
    private val lastSnapshotsFile = cacheDirectory / "classpath-snapshots.txt"
    private val configuration = ConfigurationInputs(
        icConfigurationInputsSnapshot = mapOf("kotlinVersion" to KotlinCompilerVersion.VERSION),
        compilerArgumentsInputsSnapshot = commandLine.filterNot(::namesFiles),
    )

    override val platform: TargetPlatform
        get() = compiler.platform

    override fun createArguments(): K2JVMCompilerArguments = compiler.createArguments()
    override fun executableScriptFileName(): String = compiler.executableScriptFileName()
    override fun createMetadataVersion(versionArray: IntArray): BinaryVersion = MetadataVersion(*versionArray)

    override fun doExecutePhased(
        arguments: K2JVMCompilerArguments,
        services: Services,
        basicMessageCollector: MessageCollector,
    ): ExitCode {
        val sources = arguments.freeArgs.map(::File)
        val koinGraph = KoinGraph.from(arguments, stateFile = cacheDirectory / "koin-graph.txt")
        if (koinGraph?.needsWholeModule() == true) cacheDirectory.deleteRecursively()
        cacheDirectory.createDirectories()
        val snapshots = classpathSnapshots.of(arguments.classpathEntries())
        val classpathChanges = classpathChanges(snapshots)
        lastSnapshotsFile.deleteIfExists()

        arguments.freeArgs = sources.filter { it.extension == "java" }.map { it.path }
        arguments.incrementalCompilation = true
        val runner = FragmentAwareCompilerRunner(
            workingDirectory = cacheDirectory,
            classpathChanges = classpathChanges,
            fragments = SourceFragments.from(arguments),
            alwaysCompiled = koinGraph?.sources.orEmpty(),
            reporter = VerboseReporter(basicMessageCollector),
        )
        val exitCode = runner.compile(
            allSourceFiles = sources,
            args = arguments,
            messageCollector = FilteringMessageCollector(basicMessageCollector, Predicate.isEqual(OUTPUT)),
            changedFiles = ChangedFiles.DeterminableFiles.ToBeComputed,
            configurationInputs = configuration,
        )
        if (exitCode == ExitCode.OK) {
            koinGraph?.save()
            lastSnapshotsFile.writeLines(snapshots.map { it.pathString })
        }
        return exitCode
    }

    private fun classpathChanges(snapshots: List<Path>): ClasspathSnapshotEnabled {
        val files = ClasspathSnapshotFiles(snapshots.map { it.toFile() }, cacheDirectory.toFile())
        return when {
            !files.shrunkPreviousClasspathSnapshotFile.exists() ->
                ClasspathSnapshotEnabled.NotAvailableDueToMissingClasspathSnapshot(files)
            lastSnapshotsFile.exists() && lastSnapshotsFile.readLines() == snapshots.map { it.pathString } ->
                ClasspathSnapshotEnabled.IncrementalRun.NoChanges(files)
            else -> ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler(files)
        }
    }
}

private fun namesFiles(argument: String): Boolean =
    prefixesOfArgumentsWithFiles.any(argument::startsWith) || argument.substringAfterLast('.') in sourceExtensions

internal fun K2JVMCompilerArguments.classpathEntries(): List<Path> =
    classpath.orEmpty().split(File.pathSeparator).filter { it.isNotEmpty() }.map(::Path)

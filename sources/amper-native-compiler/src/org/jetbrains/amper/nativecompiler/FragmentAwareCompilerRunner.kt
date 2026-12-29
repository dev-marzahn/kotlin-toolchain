package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.build.GeneratedFile
import org.jetbrains.kotlin.build.report.BuildReporter
import org.jetbrains.kotlin.build.report.ICReporter
import org.jetbrains.kotlin.build.report.metrics.DoNothingBuildMetricsReporter
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.AbiSnapshot
import org.jetbrains.kotlin.incremental.ChangedFiles
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.IncrementalCompilationFeatures
import org.jetbrains.kotlin.incremental.IncrementalJvmCachesManager
import org.jetbrains.kotlin.incremental.IncrementalJvmCompilerRunner
import org.jetbrains.kotlin.incremental.components.ExpectActualTracker
import org.jetbrains.kotlin.incremental.components.ICFileMappingTracker
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import java.io.File
import java.nio.file.Path

private val incrementalFeatures = IncrementalCompilationFeatures(
    preciseCompilationResultsBackup = true,
    keepIncrementalCompilationCachesInMemory = true,
    enableUnsafeIncrementalCompilationForMultiplatform = true,
)

internal class FragmentAwareCompilerRunner(
    workingDirectory: Path,
    classpathChanges: ClasspathChanges,
    private val fragments: SourceFragments,
    private val alwaysCompiled: Set<File>,
    reporter: ICReporter,
) : IncrementalJvmCompilerRunner(
    workingDir = workingDirectory.toFile(),
    reporter = BuildReporter(reporter, DoNothingBuildMetricsReporter),
    outputDirs = null,
    classpathChanges = classpathChanges,
    icFeatures = incrementalFeatures,
) {
    private var compiledSources: Set<File> = emptySet()

    override fun calculateSourcesToCompile(
        caches: IncrementalJvmCachesManager,
        changedFiles: ChangedFiles.DeterminableFiles.Known,
        args: K2JVMCompilerArguments,
        messageCollector: MessageCollector,
        classpathAbiSnapshots: Map<String, AbiSnapshot>,
    ): CompilationMode {
        val mode = super.calculateSourcesToCompile(caches, changedFiles, args, messageCollector, classpathAbiSnapshots)
        if (mode is CompilationMode.Incremental) {
            val dirtySources = mode.dirtyFiles.toMutableLinkedSet() + alwaysCompiled
            mode.dirtyFiles.add(sourcesCompiledTogetherWith(dirtySources, caches, RecordedLookups(caches.lookupCache)), reason = null)
        }
        return mode
    }

    override fun makeServices(
        args: K2JVMCompilerArguments,
        lookupTracker: LookupTracker,
        expectActualTracker: ExpectActualTracker,
        fileMappingTracker: ICFileMappingTracker,
        caches: IncrementalJvmCachesManager,
        dirtySources: Set<File>,
        isIncremental: Boolean,
        compilationCanceledStatus: CompilationCanceledStatus,
    ): Services.Builder {
        compiledSources = dirtySources
        return super.makeServices(
            args = args,
            lookupTracker = lookupTracker,
            expectActualTracker = ExpectDeclarationTracker(expectActualTracker),
            fileMappingTracker = fileMappingTracker,
            caches = caches,
            dirtySources = dirtySources,
            isIncremental = isIncremental,
            compilationCanceledStatus = compilationCanceledStatus,
        )
    }

    override fun additionalDirtyFiles(
        caches: IncrementalJvmCachesManager,
        generatedFiles: List<GeneratedFile>,
        services: Services,
    ): Iterable<File> =
        super.additionalDirtyFiles(caches, generatedFiles, services) +
                sourcesCompiledTogetherWith(compiledSources, caches, TrackedLookups(services))

    private tailrec fun sourcesCompiledTogetherWith(
        sources: Set<File>,
        caches: IncrementalJvmCachesManager,
        lookups: SourceLookups,
    ): Set<File> {
        val expanded = sources +
                caches.platformCache.getComplementaryFilesRecursive(sources) +
                refiningSourcesSeenBy(sources, caches, lookups)
        return if (expanded == sources) sources else sourcesCompiledTogetherWith(expanded, caches, lookups)
    }

    private fun refiningSourcesSeenBy(
        sources: Set<File>,
        caches: IncrementalJvmCachesManager,
        lookups: SourceLookups,
    ): Set<File> {
        val refiningSources = fragments.sourcesRefining(sources)
        val refiningSymbols = DeclaredSymbols.of(refiningSources - sources, caches.platformCache)
        val areSeen = lookups.sourcesLookingUp(refiningSymbols).any { it in sources && fragments.isRefined(it) }
        return if (areSeen) refiningSources else emptySet()
    }
}

/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import com.github.ajalt.mordant.terminal.Terminal
import io.opentelemetry.api.OpenTelemetry
import io.opentelemetry.api.trace.SpanBuilder
import kotlinx.serialization.json.Json
import org.jetbrains.amper.BuildPrimitives
import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.cli.context.AmperProjectRoot
import org.jetbrains.amper.cli.context.AmperProjectTempRoot
import org.jetbrains.amper.cli.logging.infoNoConsole
import org.jetbrains.amper.cli.logging.withoutConsoleLogging
import org.jetbrains.amper.cli.runtime.CODE_LOADED_AT_RUN_TIME
import org.jetbrains.amper.cli.runtime.fallBackToJvmCompiler
import org.jetbrains.amper.cli.telemetry.setAmperModule
import org.jetbrains.amper.cli.telemetry.setFragments
import org.jetbrains.amper.cli.terminal.printCompilationSuccess
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.compilation.CompilationUserSettings
import org.jetbrains.amper.compilation.CompilerBuildProblem
import org.jetbrains.amper.compilation.JavaUserSettings
import org.jetbrains.amper.compilation.ProblemReportingCompilerMessageRenderer
import org.jetbrains.amper.compilation.ResolvedCompilerPlugin
import org.jetbrains.amper.compilation.bta.CombiningKotlinLogger
import org.jetbrains.amper.compilation.bta.CompilationDetectingBuildMetricsCollector
import org.jetbrains.amper.compilation.bta.ErrorsCollectorKotlinLogger
import org.jetbrains.amper.compilation.bta.OpenTelemetryBuildMetricsCollector
import org.jetbrains.amper.compilation.bta.TerminalPrintingKotlinLogger
import org.jetbrains.amper.compilation.bta.asKotlinLogger
import org.jetbrains.amper.compilation.bta.makeClasspathEntrySnapshot
import org.jetbrains.amper.compilation.bta.metrics.CombiningMetricsCollector
import org.jetbrains.amper.compilation.compiler.BundledCompiler
import org.jetbrains.amper.compilation.compiler.KotlinAbiOutput
import org.jetbrains.amper.compilation.compiler.KotlinIncrementalState
import org.jetbrains.amper.compilation.compiler.StandaloneKotlinCompiler
import org.jetbrains.amper.compilation.compiler.pluginClasspathNamedIn
import org.jetbrains.amper.compilation.jvmModuleName
import org.jetbrains.amper.compilation.kotlinJvmCompilerArgs
import org.jetbrains.amper.compilation.serializableCompilationSettings
import org.jetbrains.amper.compilation.serializableKotlinSettings
import org.jetbrains.amper.compilation.singleLeafFragment
import org.jetbrains.amper.concurrency.mapConcurrently
import org.jetbrains.amper.engine.BuildTask
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.aomBuilder.javaAnnotationProcessingGeneratedSourcesPath
import org.jetbrains.amper.incrementalcache.CacheHit
import org.jetbrains.amper.incrementalcache.CacheMiss
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.incrementalcache.TrackedElementType
import org.jetbrains.amper.incrementalcache.executeForFiles
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.plus
import org.jetbrains.amper.processes.LoggingProcessOutputListener
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.withJavaArgFile
import org.jetbrains.amper.tasks.ClasspathElementType
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.CommonTaskUtils.userReadableList
import org.jetbrains.amper.tasks.DownloadCompilerPluginsTask
import org.jetbrains.amper.tasks.SourceRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.android.foldersOfVariant
import org.jetbrains.amper.tasks.artifacts.ArtifactTaskBase
import org.jetbrains.amper.tasks.artifacts.JvmResourcesDirArtifact
import org.jetbrains.amper.tasks.artifacts.KotlinJavaSourceDirArtifact
import org.jetbrains.amper.tasks.artifacts.Selectors
import org.jetbrains.amper.tasks.artifacts.api.Quantifier
import org.jetbrains.amper.tasks.artifacts.generatedCodeRoot
import org.jetbrains.amper.tasks.artifacts.usableIn
import org.jetbrains.amper.tasks.identificationPhrase
import org.jetbrains.amper.tasks.java.JavaAnnotationProcessorClasspathTask
import org.jetbrains.amper.tasks.maven.MavenPhaseResult
import org.jetbrains.amper.telemetry.setListAttribute
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use
import org.jetbrains.amper.util.BuildVariant
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.COMPILER_MESSAGE_RENDERER
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.MODULE_BUILD_DIR
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.ROOT_PROJECT_DIR
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.TRACK_CONFIGURATION_INPUTS
import org.jetbrains.kotlin.buildtools.api.BuildOperation
import org.jetbrains.kotlin.buildtools.api.CompilationResult.COMPILATION_SUCCESS
import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.getToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.jvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation.Companion.INCREMENTAL_COMPILATION
import org.jetbrains.kotlin.buildtools.api.jvm.operations.snapshotBasedIcConfiguration
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.walk

/**
 * Incremental-cache output key used to persist compiler messages produced during JVM compilation.
 *
 * This allows replaying them in case of a cache hit.
 *
 * @see JvmCompileTask.replayCachedCompilerBuildProblems
 */
private const val JVM_COMPILER_BUILD_PROBLEMS_OUTPUT_KEY = "jvmCompilerBuildProblems"

@OptIn(ExperimentalBuildToolsApi::class)
internal class JvmCompileTask(
    override val module: AmperModule,
    override val isTest: Boolean,
    private val fragments: List<Fragment>,
    private val projectRoot: AmperProjectRoot,
    private val tempRoot: AmperProjectTempRoot,
    override val taskName: TaskName,
    private val incrementalCache: IncrementalCache,
    private val buildOutputRoot: AmperBuildOutputRoot,
    override val variant: BuildVariant? = null,
    override val platform: Platform = Platform.JVM,
    private val processRunner: ProcessRunner,
    private val terminal: Terminal,
    private val openTelemetry: OpenTelemetry,
) : ArtifactTaskBase(), BuildTask, BuildVariantAware {

    init {
        require(platform == Platform.JVM || platform == Platform.ANDROID) {
            "Illegal platform for JvmCompileTask: $platform"
        }
    }

    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    override val reasonForJvmRuntime: String?
        get() = CODE_LOADED_AT_RUN_TIME.takeUnless {
            StandaloneKotlinCompiler.isAvailableFor(fragments.singleLeafFragment().serializableKotlinSettings())
        }

    private val compiledJvmArtifact by CompiledJvmArtifact(
        buildOutputRoot = buildOutputRoot,
        module = module,
        platform = platform,
        isTest = isTest,
        variant = variant,
    )

    private val additionalKotlinJavaSourceDirs by Selectors.fromMatchingFragments(
        type = KotlinJavaSourceDirArtifact::class,
        module = module,
        isTest = isTest,
        hasPlatforms = setOf(platform),
        quantifier = Quantifier.AnyOrNone,
    ).usableIn(variant)

    private val additionalResourcesDirs by Selectors.fromMatchingFragments(
        type = JvmResourcesDirArtifact::class,
        module = module,
        isTest = isTest,
        hasPlatforms = setOf(platform),
        quantifier = Quantifier.AnyOrNone,
    ).usableIn(variant)

    private val variantFolders = module.foldersOfVariant(variant, isTest)

    val taskOutputRoot get() = compiledJvmArtifact.path

    // This path is voluntarily not tied to the current module, so the snapshots are shared
    private val icSnapshotsDir: Path = buildOutputRoot.path / "ic-cache/classpath-snapshots"

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): TaskResult {
        require(fragments.isNotEmpty()) {
            "fragments list is empty for jvm compile task, module=${module.userReadableName}"
        }

        logger.debug("compile ${module.userReadableName} -- ${fragments.userReadableList()}")

        val compileModuleDependencies = dependenciesResult.filterIsInstance<Result>()
        val javaAnnotationProcessorClasspath = dependenciesResult
            .filterIsInstance<JavaAnnotationProcessorClasspathTask.Result>()
            .singleOrNull()
            ?.processorClasspath
            ?: emptyList()

        val productionJvmCompileResult = if (isTest) {
            compileModuleDependencies.firstOrNull { it.module == module && !it.isTest }
                ?: error("jvm compilation result from production compilation result was not found for module=${module.userReadableName}, task=$taskName")
        } else null

        val userSettings = fragments.singleLeafFragment().serializableCompilationSettings()

        val localModulesClasspath = compileModuleDependencies.flatMap { it.abiRoots }
        val otherClasspath = dependenciesResult.filterIsInstance<ClasspathProvider>().flatMap { it.compileClasspath }
        val classpath = localModulesClasspath + otherClasspath

        // Collect additional source roots.
        val additionalArtifactSources = additionalKotlinJavaSourceDirs.map { artifact ->
            SourceRoot(
                fragmentName = artifact.fragmentName,
                path = artifact.path,
            )
        }
        val additionalSourceRootsFromMaven = dependenciesResult
            .filterIsInstance<MavenPhaseResult>()
            .flatMap { it.sourceRoots }
            .distinctBy { it.path } // Need to remove duplicates, because a same path can be provided by multiple providers.

        val variantSources = variantFolders?.let { SourceRoot(fragments.singleLeafFragment().name, it.sources) }

        val additionalSources = additionalArtifactSources + additionalSourceRootsFromMaven + listOfNotNull(variantSources)

        val additionalResources = additionalResourcesDirs.map { artifact ->
            SourceRoot(
                fragmentName = artifact.fragmentName,
                path = artifact.path,
            )
        }

        val jdk = dependenciesResult.requireSingleDependency<ProvideJdkTask.Result>().jdk

        val javaAnnotationProcessorsGeneratedDir =
            fragments.singleLeafFragment().javaAnnotationProcessingGeneratedSourcesPath(buildOutputRoot.generatedCodeRoot(variant))

        val kotlinToolchainsResult = dependenciesResult.requireSingleDependency<ProvideKotlinToolchainsTask.Result>()
        val compilerPlugins =
            dependenciesResult.requireSingleDependency<DownloadCompilerPluginsTask.Result>().plugins
        val pluginClasspath = compilerPlugins.flatMap { it.classpath } +
                pluginClasspathNamedIn(userSettings.kotlin.freeCompilerArgs, compilerDirectory = Path("").absolute())

        val inputValues = mapOf(
            "jdk.version" to jdk.version,
            "jdk.home" to jdk.homeDir.pathString,
            "user.settings" to Json.encodeToString(userSettings),
            "task.output.root" to taskOutputRoot.pathString,
            "target.platforms" to module.leafPlatforms.map { it.name }.sorted().joinToString(),
            "java.annotation.processor.generated.dir" to javaAnnotationProcessorsGeneratedDir.pathString,
            "toolchains.identifiy" to kotlinToolchainsResult.identity,
            "plugins.config" to Json.encodeToString(compilerPlugins.map { it.config }),
        )

        val sources = fragments.flatMap { it.sourceRoots }.map { it.toAbsolutePath() } + additionalSources.map { it.path }
        val resources = fragments.map { it.resourcesPath }.map { it.toAbsolutePath() } + additionalResources.map { it.path } +
                listOfNotNull(variantFolders?.javaResources)
        val inputFiles = buildList {
            addAll(sources)
            addAll(resources)
            addAll(classpath)
            addAll(javaAnnotationProcessorClasspath)
            addAll(pluginClasspath)
        }

        val result = incrementalCache.execute(taskName.id.value, inputValues, inputFiles) {
            javaAnnotationProcessorsGeneratedDir.deleteRecursively()
            compiledJvmArtifact.resourcesRoot.deleteRecursively() // we want to remove obsolete resources

            val compileJavaIncrementally =
                shouldCompileJavaIncrementally(userSettings.java, javaAnnotationProcessorClasspath)
            val shouldWipeICCache = when (val reason = recalculationReason) {
                is CacheMiss.NoPreviousState,
                is CacheMiss.StateDiscarded -> true
                // Both Kotlin's and Java's incremental compilations don't track output files (see KT-89397), so if any
                // output changed, we need to discard the caches along with the outputs and compile from scratch.
                is CacheMiss.DataChanged -> TrackedElementType.OutputFile in reason.changes
            }
            val nonEmptySourceDirs = sources
                .filter {
                    when {
                        it.isDirectory() -> it.listDirectoryEntries().isNotEmpty()
                        it.exists() ->
                            error("Source directory at '$it' exists, but it's not a directory, this is currently unsupported")
                        else -> false
                    }
                }

            val sourceFiles = SourceFiles.inDirectories(nonEmptySourceDirs)
            if (shouldWipeICCache || !compileJavaIncrementally || sourceFiles.java.isEmpty()) {
                discardJavaOutput()
            }
            if (shouldWipeICCache || !userSettings.kotlin.compileIncrementally || sourceFiles.kotlin.isEmpty()) {
                discardKotlinOutput()
            }
            discardCompilerOutputIfPluginsChanged(pluginClasspath)
            if (sourceFiles.kotlin.isEmpty()) compiledJvmArtifact.kotlinAbiRoot.deleteRecursively()

            val outputPaths = mutableListOf<Path>()
            val allCompilerProblems = mutableListOf<CompilerBuildProblem>()

            if (nonEmptySourceDirs.isNotEmpty()) {
                logger.infoNoConsole("Compiling module '${module.userReadableName}' for platform '${platform.pretty}'...")
                val result = compileSources(
                    jdk = jdk,
                    sourceDirectories = nonEmptySourceDirs,
                    sourceFiles = sourceFiles,
                    additionalSources = additionalSources,
                    userSettings = userSettings,
                    kotlinToolchainsResult = kotlinToolchainsResult,
                    compilerPlugins = compilerPlugins,
                    classpath = classpath,
                    friendPaths = productionJvmCompileResult?.abiRoots.orEmpty(),
                    javaAnnotationProcessorClasspath = javaAnnotationProcessorClasspath,
                    javaAnnotationProcessorsGeneratedDir = javaAnnotationProcessorsGeneratedDir,
                    tempRoot = tempRoot,
                )
                allCompilerProblems.addAll(result.problems)
                if (compiledJvmArtifact.kotlinCompilerOutputRoot.exists()) {
                    outputPaths.add(compiledJvmArtifact.kotlinCompilerOutputRoot.toAbsolutePath())
                }
                if (compiledJvmArtifact.kotlinAbiRoot.exists()) {
                    outputPaths.add(compiledJvmArtifact.kotlinAbiRoot.toAbsolutePath())
                }
                if (compiledJvmArtifact.javaCompilerOutputRoot.exists()) {
                    outputPaths.add(compiledJvmArtifact.javaCompilerOutputRoot.toAbsolutePath())
                }
                if (javaAnnotationProcessorsGeneratedDir.exists()) {
                    outputPaths.add(javaAnnotationProcessorsGeneratedDir)
                }
                if (result.didCompileSomething) {
                    terminal.printCompilationSuccess(module, platform, isTest)
                } else {
                    logger.debug("Up-to-date compilation result for ${fragments.identificationPhrase()}")
                }
            } else {
                logger.debug("No sources were found for ${fragments.identificationPhrase()}, skipping compilation")
            }

            val presentResources = resources.filter { it.exists() }
            if (presentResources.isNotEmpty()) {
                compiledJvmArtifact.resourcesRoot.createDirectories()
                outputPaths.add(compiledJvmArtifact.resourcesRoot.toAbsolutePath())
            }
            for (resource in presentResources) {
                val dest = if (resource.isDirectory()) {
                    compiledJvmArtifact.resourcesRoot
                } else {
                    compiledJvmArtifact.resourcesRoot / resource.fileName
                }
                logger.debug("Copying resources from '{}' to '{}'...", resource, dest)

                BuildPrimitives.copy(from = resource, to = dest, overwrite = true)
            }

            return@execute IncrementalCache.ExecutionResult(
                outputFiles = outputPaths,
                outputValues = mapOf(
                    JVM_COMPILER_BUILD_PROBLEMS_OUTPUT_KEY to Json.encodeToString(allCompilerProblems),
                ),
            )
        }
        if (result.cacheStatus is CacheHit) {
            replayCachedCompilerBuildProblems(result)
        }

        return Result(
            classesOutputRoots = compiledJvmArtifact.existingOutputRoots(),
            abiRoots = compiledJvmArtifact.existingAbiRoots(),
            module = module,
            isTest = isTest,
            changes = result.changes,
        )
    }

    private suspend fun discardCompilerOutputIfPluginsChanged(pluginClasspath: List<Path>) {
        incrementalCache.executeForFiles(
            key = "${taskName.id.value}-kotlin-plugins",
            inputValues = emptyMap(),
            inputFiles = pluginClasspath,
        ) {
            discardKotlinOutput()
            discardJavaOutput()
            []
        }
    }

    private fun discardJavaOutput() {
        compiledJvmArtifact.javaCompilerOutputRoot.deleteRecursively()
        compiledJvmArtifact.jicDataDir.deleteRecursively()
    }

    private fun discardKotlinOutput() {
        compiledJvmArtifact.kotlinCompilerOutputRoot.deleteRecursively()
        compiledJvmArtifact.kotlinIcDataDir.deleteRecursively()
    }

    context(_: ProblemReporter)
    private suspend fun compileSources(
        jdk: Jdk,
        sourceDirectories: List<Path>,
        sourceFiles: SourceFiles,
        additionalSources: List<SourceRoot>,
        userSettings: CompilationUserSettings,
        kotlinToolchainsResult: ProvideKotlinToolchainsTask.Result,
        compilerPlugins: List<ResolvedCompilerPlugin>,
        classpath: List<Path>,
        friendPaths: List<Path>,
        javaAnnotationProcessorClasspath: List<Path>,
        tempRoot: AmperProjectTempRoot,
        javaAnnotationProcessorsGeneratedDir: Path,
    ): CompilationResult {
        for (friendPath in friendPaths) {
            require(classpath.contains(friendPath)) {
                "The classpath must contain all friend paths, but '$friendPath' is not in '${classpath.joinToString(File.pathSeparator)}'"
            }
        }

        val allCompilerProblems = mutableListOf<CompilerBuildProblem>()
        var didCompileSomething = false

        if (sourceFiles.kotlin.isNotEmpty()) {
            // Enable multi-platform support only if targeting other than JVM platforms
            // or having a common and JVM fragments (like src and src@jvm directories)
            val isMultiplatform = (module.leafPlatforms - Platform.JVM).isNotEmpty() || sourceDirectories.size > 1

            val result = compileKotlinSources(
                userSettings = userSettings,
                kotlinToolchainsResult = kotlinToolchainsResult,
                compilerPlugins = compilerPlugins,
                isMultiplatform = isMultiplatform,
                classpath = classpath,
                jdk = jdk,
                sourceFiles = sourceFiles.kotlin + sourceFiles.java,
                additionalSourceRoots = additionalSources,
                friendPaths = friendPaths,
                tempRoot = tempRoot,
            )
            allCompilerProblems.addAll(result.problems)
            didCompileSomething = result.didCompileSomething
        }

        if (sourceFiles.java.isNotEmpty()) {
            compileJavaSources(
                jdk = jdk,
                userSettings = userSettings,
                classpath = classpath + listOf(compiledJvmArtifact.kotlinCompilerOutputRoot),
                processorClasspath = javaAnnotationProcessorClasspath,
                processorGeneratedDir = javaAnnotationProcessorsGeneratedDir,
                javaSourceFiles = sourceFiles.java,
                tempRoot = tempRoot,
            )
            didCompileSomething = true // we don't have the information for Java compilation for now
        }
        return CompilationResult(
            problems = allCompilerProblems,
            didCompileSomething = didCompileSomething,
        )
    }

    context(problemReporter: ProblemReporter)
    private suspend fun compileKotlinSources(
        userSettings: CompilationUserSettings,
        kotlinToolchainsResult: ProvideKotlinToolchainsTask.Result,
        compilerPlugins: List<ResolvedCompilerPlugin>,
        isMultiplatform: Boolean,
        classpath: List<Path>,
        jdk: Jdk,
        sourceFiles: List<Path>,
        additionalSourceRoots: List<SourceRoot>,
        friendPaths: List<Path>,
        tempRoot: AmperProjectTempRoot,
    ): CompilationResult {
        logger.debug("Compiling Kotlin/JVM sources for module '${module.userReadableName}'...")

        val compilerArgs = kotlinJvmCompilerArgs(
            moduleName = module.jvmModuleName(userSettings.kotlin.compilerVersion, isTest),
            isMultiplatform = isMultiplatform,
            userSettings = userSettings,
            classpath = classpath,
            jdkHome = jdk.homeDir,
            compilerPlugins = compilerPlugins,
            fragments = fragments,
            additionalSourceRoots = additionalSourceRoots,
            friendPaths = friendPaths,
        )

        val standaloneCompiler = kotlinToolchainsResult.standaloneCompiler
            ?.takeIf { it.supports(sourceFiles, userSettings.kotlin) }
        if (standaloneCompiler != null) {
            return compileKotlinWithStandaloneCompiler(
                compiler = standaloneCompiler,
                jdk = jdk,
                userSettings = userSettings,
                sourceFiles = sourceFiles,
                compilerArgs = compilerArgs,
                tempRoot = tempRoot,
            )
        }
        return compileKotlinWithBuildTools(
            kotlinToolchains = kotlinToolchainsResult.loadToolchains(),
            userSettings = userSettings,
            classpath = classpath,
            sourceFiles = sourceFiles,
            compilerArgs = compilerArgs,
        )
    }

    context(problemReporter: ProblemReporter)
    private suspend fun compileKotlinWithStandaloneCompiler(
        compiler: StandaloneKotlinCompiler,
        jdk: Jdk,
        userSettings: CompilationUserSettings,
        sourceFiles: List<Path>,
        compilerArgs: List<String>,
        tempRoot: AmperProjectTempRoot,
    ): CompilationResult {
        val classesDirectory = compiledJvmArtifact.kotlinCompilerOutputRoot
        val incrementalState = if (compiler.compilesIncrementally && userSettings.kotlin.compileIncrementally) {
            KotlinIncrementalState(compiledJvmArtifact.kotlinIcDataDir, icSnapshotsDir)
        } else {
            compiledJvmArtifact.kotlinIcDataDir.deleteRecursively()
            classesDirectory.deleteRecursively()
            null
        }
        classesDirectory.createDirectories()

        val collectedProblems = CollectingProblemReporter()
        suspend fun compile(abiArguments: List<String>) {
            kotlinCompilationSpanBuilder(userSettings, sourceFiles, compilerArgs).use {
                context(problemReporter + collectedProblems) {
                    compiler.compile(
                        processRunner = processRunner,
                        tempRoot = tempRoot,
                        jdk = jdk,
                        moduleName = module.userReadableName,
                        arguments = compilerArgs +
                                abiArguments +
                                listOf("-d", classesDirectory.pathString) +
                                sourceFiles.map { it.pathString },
                        incrementalState = incrementalState,
                    )
                }
            }
        }
        if (compiler.generatesAbi) {
            val abiOutput = KotlinAbiOutput(compiledJvmArtifact.kotlinAbiRoot, classesDirectory)
            abiOutput.update { compile(abiOutput.compilerArguments) }
        } else {
            compiledJvmArtifact.kotlinAbiRoot.deleteRecursively()
            compile(abiArguments = [])
        }
        return CompilationResult(
            problems = collectedProblems.problems.map { it as CompilerBuildProblem },
            didCompileSomething = true,
        )
    }

    context(problemReporter: ProblemReporter)
    private suspend fun compileKotlinWithBuildTools(
        kotlinToolchains: KotlinToolchains,
        userSettings: CompilationUserSettings,
        classpath: List<Path>,
        sourceFiles: List<Path>,
        compilerArgs: List<String>,
    ): CompilationResult {
        compiledJvmArtifact.kotlinAbiRoot.deleteRecursively()

        // TODO should we allow users to choose in-process vs daemon?
        // TODO settings for daemon JVM args?
        // FIXME Daemon strategy currently fails with "Can't get connection"
        val executionPolicy = kotlinToolchains.createInProcessExecutionPolicy()

        val errorsCollector = ErrorsCollectorKotlinLogger()
        val isCompilerMessageRendererAPIAvailable =
            userSettings.kotlin.compilerVersion.supportsCompilerMessageRendererInBTA()
        val compilationLogger = CombiningKotlinLogger(buildList {
            add(logger.asKotlinLogger())
            add(errorsCollector)
            // Compiler message renderer is supported only since 2.4.0-Beta2.
            // For previous versions we simply print messages provided to KotlinLogger to the terminal with an
            // appropriate style.
            if (!isCompilerMessageRendererAPIAvailable) {
                add(TerminalPrintingKotlinLogger(terminal, module))
            }
        })

        val collectingMessageProcessor = CollectingProblemReporter()
        val compilationDetectingBuildMetricsCollector = CompilationDetectingBuildMetricsCollector()
        val openTelemetryBuildMetricsCollector = OpenTelemetryBuildMetricsCollector(openTelemetry)
        val metricsCollector = CombiningMetricsCollector(
            [
                compilationDetectingBuildMetricsCollector,
                openTelemetryBuildMetricsCollector
            ]
        )

        val kotlinCompilationResult = kotlinCompilationSpanBuilder(userSettings, sourceFiles, compilerArgs)
            .use {
                // TODO maybe share the build session with the whole Amper build (across all JVM compile tasks)?
                kotlinToolchains.createBuildSession().use { session ->
                    val jvmToolchain = kotlinToolchains.getToolchain<JvmPlatformToolchain>()
                    val classpathSnapshots = session.makeClasspathSnapshots(
                        classpath = classpath,
                        outputDir = icSnapshotsDir,
                        kotlinLogger = compilationLogger,
                    )
                    val compilationOperation = jvmToolchain.jvmCompilationOperation(
                        sources = sourceFiles,
                        destinationDirectory = compiledJvmArtifact.kotlinCompilerOutputRoot,
                    ) {
                        try {
                            compilerArguments.applyArgumentStrings(compilerArgs)
                        } catch (e: CompilerArgumentsParseException) {
                            // The Build Tools API crashes in case of invalid compiler arguments instead of letting the
                            // compiler report the error, so we catch this exception to provide a nice user error.
                            userReadableError("Invalid compiler arguments: ${e.message}", cause = e)
                        }
                        if (isCompilerMessageRendererAPIAvailable) {
                            this[COMPILER_MESSAGE_RENDERER] = ProblemReportingCompilerMessageRenderer(
                                reporter = problemReporter + collectingMessageProcessor,
                                moduleName = module.userReadableName,
                            )
                        }
                        if (userSettings.kotlin.compileIncrementally) {
                            this[INCREMENTAL_COMPILATION] = snapshotBasedIcConfiguration(
                                workingDirectory = compiledJvmArtifact.kotlinIcDataDir.createDirectories(),
                                sourcesChanges = SourcesChanges.ToBeCalculated,
                                dependenciesSnapshotFiles = classpathSnapshots,
                            ) {
                                this[ROOT_PROJECT_DIR] = projectRoot.path

                                // Not the module's build dir because there is no such thing.
                                // This is the closest we have.
                                this[MODULE_BUILD_DIR] = buildOutputRoot.path

                                // Necessary to avoid a cache hit when important compiler args change (e.g. JVM target).
                                // Surprisingly, this is not the default!
                                // Note: has no effect in Kotlin < 2.4.0, but we warn users about it in the frontend
                                this[TRACK_CONFIGURATION_INPUTS] = true
                            }
                        }
                        this[BuildOperation.METRICS_COLLECTOR] = metricsCollector
                    }
                    spanBuilder("BTA compilation operation").use {
                        session.executeOperation(
                            operation = compilationOperation,
                            executionPolicy = executionPolicy,
                            logger = compilationLogger,
                        ).also {
                            openTelemetryBuildMetricsCollector.reportSpans()
                        }
                    }
                }
            }

        if (kotlinCompilationResult != COMPILATION_SUCCESS) {
            userReadableError("Kotlin compilation failed with ${errorsCollector.errors.size} errors (see above)")
        }

        return CompilationResult(
            problems = collectingMessageProcessor.problems.map { it as CompilerBuildProblem },
            didCompileSomething = compilationDetectingBuildMetricsCollector.didCompileSomething,
        )
    }

    private fun kotlinCompilationSpanBuilder(
        userSettings: CompilationUserSettings,
        sourceFiles: List<Path>,
        compilerArgs: List<String>,
    ): SpanBuilder = spanBuilder("kotlin-compilation")
        .setAmperModule(module)
        .setFragments(fragments)
        .setListAttribute("source-files", sourceFiles.map { it.pathString })
        .setListAttribute("compiler-args", compilerArgs)
        .setAttribute("compiler-version", userSettings.kotlin.compilerVersion.notation)

    data class CompilationResult(
        val problems: List<CompilerBuildProblem>,
        val didCompileSomething: Boolean,
    )

    context(problemReporter: ProblemReporter)
    private fun replayCachedCompilerBuildProblems(result: IncrementalCache.ExecutionResult) {
        val serializedProblems = result.outputValues[JVM_COMPILER_BUILD_PROBLEMS_OUTPUT_KEY] ?: return
        val problems = try {
            Json.decodeFromString<List<CompilerBuildProblem>>(serializedProblems)
        } catch (e: Exception) {
            logger.warn("Failed to deserialize cached Kotlin compiler warnings for task '${taskName.id.value}'", e)
            return
        }
        if (problems.isEmpty()) return

        problems.forEach(problemReporter::reportMessage)
    }

    /**
     * Creates an ABI snapshot of the given [classpath], and writes the resulting files (per entry) in the given [outputDir].
     *
     * Currently, only JARs and directories of classes are supported.
     *
     * @return the paths to the saved snapshot files
     */
    @OptIn(ExperimentalBuildToolsApi::class)
    internal suspend fun KotlinToolchains.BuildSession.makeClasspathSnapshots(
        classpath: List<Path>,
        outputDir: Path,
        kotlinLogger: KotlinLogger?,
    ): List<Path> {
        val [snapshottableClasspath, nonSnapshottable] = classpath.partition { it.isDirectory() || it.extension == "jar" }
        nonSnapshottable.forEach {
            // We sometimes have .aar or .zip here. These are most likely bugs that we should investigate, not the
            // responsibility of the user, so there is no need for us to warn them, hence the file-only log.
            withoutConsoleLogging {
                logger.warn("Unsupported extension .${it.extension} for classpath snapshotting, skipping entry $it")
            }
        }
        return context(incrementalCache) {
            spanBuilder("Make classpath snapshot").use {
                snapshottableClasspath.mapConcurrently { entryPath ->
                    makeClasspathEntrySnapshot(
                        entryPath = entryPath,
                        entryMoniker = if (entryPath.isDirectory()) {
                            // Directories are kotlin-output and java-output under a module name (in general), so we
                            // prepend the module name (which is the parent directory) to make it more recognizable
                            "${entryPath.parent.name}-${entryPath.name}"
                        } else {
                            entryPath.name
                        },
                        outputDir = outputDir,
                        granularity = snapshotGranularity(entryPath),
                        logger = kotlinLogger,
                    )
                }
            }
        }
    }

    private fun snapshotGranularity(classpathEntry: Path): ClassSnapshotGranularity {
        val isBuiltLocally = classpathEntry.isDirectory() || classpathEntry.startsWith(buildOutputRoot.path)
        return if (isBuiltLocally) ClassSnapshotGranularity.CLASS_MEMBER_LEVEL else ClassSnapshotGranularity.CLASS_LEVEL
    }

    private suspend fun compileJavaSources(
        jdk: Jdk,
        userSettings: CompilationUserSettings,
        classpath: List<Path>,
        processorClasspath: List<Path>,
        javaSourceFiles: List<Path>,
        tempRoot: AmperProjectTempRoot,
        processorGeneratedDir: Path,
    ) {
        logger.debug("Compiling Java sources for module '${module.userReadableName}'...")

        // javac arguments that are common for plain javac and JIC
        val commonArgs = buildList {
            if (userSettings.jvmRelease != null) {
                add("--release")
                add(userSettings.jvmRelease.releaseNumber.toString())
            }

            if (userSettings.java.parameters) {
                add("-parameters")
            }

            // necessary for reproducible source jars across OS-es
            add("-encoding")
            add("utf-8")

            // TODO Should we move settings.kotlin.debug to settings.jvm.debug and use it here?
            add("-g")

            if (!processorClasspath.isEmpty()) {
                val annotationProcessorArgs = buildAnnotationProcessorArgs(userSettings.java, processorClasspath, processorGeneratedDir)
                addAll(annotationProcessorArgs)
            }
        }

        val freeCompilerArgs = userSettings.java.freeCompilerArgs

        val success = if (shouldCompileJavaIncrementally(userSettings.java, processorClasspath)) {
            compiledJvmArtifact.javaCompilerOutputRoot.createDirectories()
            compiledJvmArtifact.jicDataDir.createDirectories()
            val jicJavacArgs = commonArgs + freeCompilerArgs
            javacSpanBuilder(jicJavacArgs, jdk, incremental = true).use {
                compileJavaWithJic(
                    processRunner,
                    jdk,
                    module,
                    isTest,
                    javaSourceFiles,
                    jicJavacArgs,
                    compiledJvmArtifact.javaCompilerOutputRoot,
                    compiledJvmArtifact.jicDataDir,
                    classpath,
                    logger
                )
            }
        } else {
            compileJavaWithPlainJavac(tempRoot, jdk, commonArgs, classpath, freeCompilerArgs, javaSourceFiles)
        }
        if (!success) {
            userReadableError("Java compilation failed (see errors above)")
        }
    }

    private suspend fun compileJavaWithPlainJavac(
        tempRoot: AmperProjectTempRoot,
        jdk: Jdk,
        commonJavacArgs: List<String>,
        classpath: List<Path>,
        freeCompilerArgs: List<String>,
        javaSourceFiles: List<Path>,
    ): Boolean {
        val plainJavacArgs = buildList {
            addAll(commonJavacArgs)

            add("-classpath")
            add(classpath.joinToString(File.pathSeparator))

            // https://blog.ltgt.net/most-build-tools-misuse-javac/
            // we compile module by module, so we don't need javac lookup into other modules
            add("-sourcepath")
            add(":")
            add("-implicit:none")

            add("-d")
            add(compiledJvmArtifact.javaCompilerOutputRoot.pathString)

            addAll(freeCompilerArgs)

            addAll(javaSourceFiles.map { it.pathString })
        }

        val exitCode = withJavaArgFile(tempRoot, plainJavacArgs) { argsFile ->
            val result = javacSpanBuilder(plainJavacArgs, jdk, incremental = false).use { span ->
                processRunner.runProcess(
                    workingDir = jdk.homeDir,
                    command = javacCommand(jdk, commonJavacArgs + freeCompilerArgs) + "@${argsFile.pathString}",
                    span = span,
                    outputMode = ProcessOutputMode.listen(LoggingProcessOutputListener(logger)),
                )
            }
            result.exitCode
        }
        return exitCode.value == 0
    }

    private fun javacCommand(jdk: Jdk, options: List<String>): List<String> {
        val bundledCompiler = BundledCompiler.findInDistribution()
            ?: fallBackToJvmCompiler("the distribution contains no kotlin-compiler")
        return bundledCompiler?.javacCommand(jdk, options) ?: listOf(jdk.javacExecutable.pathString)
    }

    private fun javacSpanBuilder(args: List<String>, jdk: Jdk, incremental: Boolean): SpanBuilder {
        return spanBuilder("javac")
            .setAttribute("incremental", incremental)
            .setAmperModule(module)
            .setListAttribute("args", args)
            .setAttribute("jdk-home", jdk.homeDir.pathString)
            .setAttribute("version", jdk.version)
    }

    fun shouldCompileJavaIncrementally(javaUserSettings: JavaUserSettings, javaAnnotationProcessorsClassPath: List<Path>): Boolean {
        if (javaAnnotationProcessorsClassPath.isNotEmpty()) {
            // annotation processors are not supported by JPS yet
            return false
        }
        return javaUserSettings.compileIncrementally || System.getProperty("org.jetbrains.amper.jic").toBoolean()
    }

    class Result(
        val classesOutputRoots: List<Path>,
        val abiRoots: List<Path>,
        val module: AmperModule,
        val isTest: Boolean,
        val changes: List<IncrementalCache.Change>,
    ) : TaskResult, ClasspathProvider {
        override val runtimeClasspath: List<Path>
            get() = classesOutputRoots
        override val classpathElementType: ClasspathElementType
            get() = ClasspathElementType.LocallyCompiledClasses
    }

    private val logger = LoggerFactory.getLogger(javaClass)
}

private class SourceFiles(val kotlin: List<Path>, val java: List<Path>) {
    companion object {
        fun inDirectories(directories: List<Path>): SourceFiles {
            val files = directories.flatMap { it.walk() }
            return SourceFiles(
                kotlin = files.filter { it.extension == "kt" },
                java = files.filter { it.extension == "java" },
            )
        }
    }
}

private fun buildAnnotationProcessorArgs(
    javaSettings: JavaUserSettings,
    processorClasspath: List<Path>,
    generatedSourcesDir: Path,
): List<String> = buildList {
    add("-processorpath")
    add(processorClasspath.joinToString(File.pathSeparator))

    // Add generated sources directory
    add("-s")
    add(generatedSourcesDir.pathString)

    javaSettings.annotationProcessorOptions.forEach { (key, value) ->
        add("-A$key=$value")
    }
}

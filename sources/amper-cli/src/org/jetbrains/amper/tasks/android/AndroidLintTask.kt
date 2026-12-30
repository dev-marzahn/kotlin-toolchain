package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.amper.android.lint.LintModule
import org.jetbrains.amper.android.lint.LintModuleType
import org.jetbrains.amper.android.lint.LintReports
import org.jetbrains.amper.android.lint.LintSdkLevels
import org.jetbrains.amper.android.lint.LintSettings
import org.jetbrains.amper.android.lint.LintSources
import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ModuleAware
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.aomBuilder.javaAnnotationProcessingGeneratedSourcesPath
import org.jetbrains.amper.frontend.fragmentsTargeting
import org.jetbrains.amper.frontend.schema.effectiveNamespace
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.artifacts.ArtifactTaskBase
import org.jetbrains.amper.tasks.artifacts.KotlinJavaSourceDirArtifact
import org.jetbrains.amper.tasks.artifacts.Selectors
import org.jetbrains.amper.tasks.artifacts.api.Quantifier
import org.jetbrains.amper.tasks.artifacts.generatedCodeRoot
import org.jetbrains.amper.tasks.artifacts.usableIn
import org.jetbrains.amper.tasks.jvm.JvmClassesJarTask
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import org.jetbrains.amper.util.BuildType
import org.jetbrains.amper.util.BuildVariant
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.name

internal class AndroidLintTask(
    override val taskName: Name,
    override val variant: BuildVariant,
    private val target: AndroidLintTarget,
    private val classpaths: AndroidLintClasspaths,
    private val buildOutputRoot: AmperBuildOutputRoot,
    private val taskOutputRoot: TaskOutputRoot,
    private val processSlots: Semaphore,
    private val lintDependency: TaskDependency<ProvideAndroidLintTask.Result>,
    private val platformJar: TaskDependency<GetAndroidPlatformJarTask.Result>,
    private val compile: TaskDependency<JvmCompileTask.Result>,
    private val moduleJars: List<TaskDependency<JvmClassesJarTask.Result>>,
) : ArtifactTaskBase<EmptyTaskResult>(), ModuleAware, BuildVariantAware {
    override val module: AmperModule = target.module
    val isOfApp: Boolean = target.type == LintModuleType.Application
    val usedModules: Set<AmperModule> = classpaths.modules

    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val fragment = module.androidMainFragment()

    private val generatedSourceDirs by Selectors.fromMatchingFragments(
        type = KotlinJavaSourceDirArtifact::class,
        module = module,
        isTest = false,
        hasPlatforms = setOf(Platform.ANDROID),
        quantifier = Quantifier.AnyOrNone,
    ).usableIn(variant)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        val lint = lintDependency.result.lint
        val lintModule = lintModule()
        val reports = reports()
        val result = processSlots.withPermit {
            lint.check(lintModule, lintSettings(), reports, workDirectory = taskOutputRoot.path)
        }
        result.reportOrFail(module.userReadableName, reports.text)
        return EmptyTaskResult
    }

    context(_: TaskGraphExecutionContext)
    private suspend fun lintModule(): LintModule {
        val android = fragment.settings.android
        val generated = target.generate(directory = taskOutputRoot.path.createDirectories())
        val classpath = classpaths.resolve(moduleJars.map { it.result })
        return LintModule(
            name = module.userReadableName,
            type = target.type,
            directory = module.source.moduleDir,
            buildDirectory = buildOutputRoot.path,
            variant = variant.name,
            namespace = android.effectiveNamespace(module),
            applicationId = target.applicationId,
            sdkLevels = LintSdkLevels(
                min = android.minSdk.versionNumber,
                target = android.targetSdk.versionNumber,
                compilePlatform = platformJar.result.androidJar.parent.name,
            ),
            javaVersion = fragment.settings.jvm.release ?: fragment.settings.jvm.jdk.version,
            sources = sources(generated),
            mergedManifest = generated.mergedManifest,
            manifestOrigins = generated.manifestOrigins,
            classes = compile.result.classesOutputRoots + generated.classes,
            compileClasspath = classpath.compile,
            runtimeClasspath = classpath.runtime,
            debuggable = variant.buildType == BuildType.Debug,
            shrunk = isOfApp && variant.buildType == BuildType.Release,
            coreLibraryDesugaring = android.desugaring.enabled,
        )
    }

    private fun sources(generated: AndroidLintTarget.Generated): LintSources {
        val folders = target.folders
        val sourceRoots = module.fragmentsTargeting(Platform.ANDROID, isTest = false).flatMap { it.sourceRoots }
        val annotationProcessorOutput =
            fragment.javaAnnotationProcessingGeneratedSourcesPath(buildOutputRoot.generatedCodeRoot(variant))
        return LintSources(
            manifests = folders.map { it.manifest }.existing(),
            code = (sourceRoots + folders.map { it.sources }).distinct().existing(),
            resources = folders.map { it.androidResources }.existing(),
            assets = folders.map { it.assets }.existing(),
            generatedCode = (generatedSourceDirs.map { it.path } + listOf(annotationProcessorOutput)).existing(),
            generatedResources = generated.resources,
            shrinkerRules = target.shrinkerRules.existing(),
        )
    }

    private fun lintSettings(): LintSettings = with(fragment.settings.android.lint) {
        LintSettings(config, baseline, warningsAsErrors, disable.map { it.value })
    }

    private fun reports(): LintReports {
        val directory = buildOutputRoot.path / "reports" / module.userReadableName / "android-lint"
        val name = "lint-${variant.name}"
        return LintReports(directory / "$name.txt", directory / "$name.html", directory / "$name.xml")
    }

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "lint",
        operationMoniker = "running Android Lint",
    )
}

private fun List<Path>.existing(): List<Path> = filter { it.exists() }

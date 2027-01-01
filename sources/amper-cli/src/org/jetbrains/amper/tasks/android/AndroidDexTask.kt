package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.amper.android.packaging.DexTarget
import org.jetbrains.amper.android.packaging.JavaResourceMerger
import org.jetbrains.amper.android.packaging.dex
import org.jetbrains.amper.android.packaging.dexDesugaredLibrary
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.jvm.JvmCompileTask
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.pathString

internal class AndroidAppCode(
    val dexArchives: List<Path>,
    val javaResources: Path,
    val linkedResources: Path,
    val baselineProfile: Path?,
)

internal interface AndroidAppCodeProvider : TaskResult {
    val code: AndroidAppCode
}

internal abstract class AndroidAppCodeTaskName<out R : AndroidAppCodeProvider>(compilation: Compilation) :
    CompilationTaskName<R>(
        compilation = compilation,
        internalName = "code",
        operationMoniker = "converting classes to DEX",
    )

internal class AndroidDexTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val userCacheRoot: AmperUserCacheRoot,
    private val taskOutputRoot: TaskOutputRoot,
    private val dependencies: AndroidCodeDependencies,
) : Task<AndroidDexTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result = reportingPackagingErrors {
        val prepared = dependencies.resources.result
        val modules = dependencies.modules.map { it.result }
        val target = app.dexTarget(dependencies.platformJar.result.androidJar, dependencies.desugaredLibrary?.result?.library)
        val modulesInHostApp = dependencies.modulesInHostApp.map { it.result }
        val libraries = androidLibraries(dependencies.libraries.toPackage)
        val librariesInHostApp = androidLibraries(dependencies.libraries.inHostApp)
        val classpath = libraries.classesJars + librariesInHostApp.classesJars +
                (modules + modulesInHostApp).flatMap { it.classesOutputRoots } + listOf(prepared.rClasses)

        coroutineScope {
            val libraryDex = async { dexLibraries(libraries, librariesInHostApp, target) }
            val desugaredLibraryDex = async { if (app.hostApp == null) dexDesugaredLibrary(target) else null }
            val rClassesDex = async { dexCached("R", [prepared.rClasses], classpath, target) }
            val modulesDex = modules.map { module ->
                async { dexCached(module.module.userReadableName, module.classesOutputRoots, classpath, target) }
            }
            val javaResources = async { mergeJavaResources(libraries, modules) }
            Result(
                AndroidAppCode(
                    dexArchives = modulesDex.awaitAll() +
                            listOfNotNull(rClassesDex.await(), libraryDex.await(), desugaredLibraryDex.await()),
                    javaResources = javaResources.await(),
                    linkedResources = prepared.linkedResources.archive,
                    baselineProfile = null,
                )
            )
        }
    }

    private suspend fun dexLibraries(
        libraries: ExternalAndroidLibraries,
        librariesInHostApp: ExternalAndroidLibraries,
        target: DexTarget,
    ): Path? {
        if (libraries.classesJars.isEmpty()) return null
        val classpath = if (target.dependsOnClasspath) librariesInHostApp else ExternalAndroidLibraries([], [], [])
        return androidLibraryArtifacts(userCacheRoot).getOrCreate(
            kind = "dex",
            libraries = libraries.archives + classpath.archives,
            settings = [target.cacheKey] + classpath.archives.map { "classpath: ${it.pathString}" },
        ) {
            dex(libraries.classesJars, classpath.classesJars, target, output = it)
        }
    }

    private suspend fun dexDesugaredLibrary(target: DexTarget): Path? = target.desugaredLibrary?.let { library ->
        androidLibraryArtifacts(userCacheRoot).getOrCreate("desugared-library", library.jars, [target.cacheKey]) {
            dexDesugaredLibrary(library, target, it)
        }
    }

    private suspend fun dexCached(name: String, classes: List<Path>, classpath: List<Path>, target: DexTarget): Path {
        val output = taskOutputRoot.path / "$name.dex.zip"
        incrementalCache.execute(
            key = "${taskName.id.value}-$name",
            inputValues = mapOf("target" to target.cacheKey),
            inputFiles = if (target.dependsOnClasspath) classes + classpath else classes,
        ) {
            dex(classes, classpath, target, output)
            IncrementalCache.ExecutionResult([output])
        }
        return output
    }

    private suspend fun mergeJavaResources(libraries: ExternalAndroidLibraries, modules: List<JvmCompileTask.Result>): Path {
        val libraryResources = androidLibraryArtifacts(userCacheRoot)
            .getOrCreate("java-resources", libraries.archives, [app.javaResourceRules.toString()]) { output ->
                writeJavaResources(libraries.classesJars, output)
            }
        val output = taskOutputRoot.path / "java-resources.zip"
        val resourceRoots = modules.flatMap { it.classesOutputRoots } + listOf(libraryResources)
        incrementalCache.execute(
            key = "${taskName.id.value}-java-resources",
            inputValues = app.cacheValues,
            inputFiles = resourceRoots,
        ) {
            writeJavaResources(resourceRoots, output)
            IncrementalCache.ExecutionResult([output])
        }
        return output
    }

    private fun writeJavaResources(roots: List<Path>, output: Path) {
        val merger = JavaResourceMerger(app.javaResourceRules)
        roots.forEach(merger::addAll)
        merger.writeTo(output)
    }

    class Result(override val code: AndroidAppCode) : AndroidAppCodeProvider

    class Name(compilation: Compilation) : AndroidAppCodeTaskName<Result>(compilation)
}

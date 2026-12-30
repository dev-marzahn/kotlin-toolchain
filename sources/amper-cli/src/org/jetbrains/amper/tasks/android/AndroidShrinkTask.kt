package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.Aapt2
import org.jetbrains.amper.android.packaging.DexTarget
import org.jetbrains.amper.android.packaging.ShrinkRequest
import org.jetbrains.amper.android.packaging.ShrunkApp
import org.jetbrains.amper.android.packaging.dexDesugaredLibrary
import org.jetbrains.amper.android.packaging.shrink
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists

internal class AndroidShrinkTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
) : Task<AndroidShrinkTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val prepared = dependenciesResult.requireSingleDependency<AndroidResourcesTask.Result>()
        val moduleClasses = dependenciesResult.compiledModules().flatMap { it.classesOutputRoots }
        val target = app.dexTarget(dependenciesResult.androidJar(), dependenciesResult.desugaredLibrary())
        val shrunk = ShrunkApp(taskOutputRoot.path)
        val binaryResources = taskOutputRoot.path / "resources.ap_"
        val desugaredLibraryDex = target.desugaredLibrary?.let { taskOutputRoot.path / "desugared-library.dex.zip" }

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = dependenciesResult.externalLibraryArchives() + moduleClasses +
                    listOf(target.androidJar, prepared.rClasses, prepared.linkedResources.archive, app.keepRules),
        ) {
            taskOutputRoot.path.deleteRecursively()
            taskOutputRoot.path.createDirectories()
            val libraries = dependenciesResult.externalAndroidLibraries()
            reportingPackagingErrors {
                shrink(
                    ShrinkRequest(
                        classes = moduleClasses + listOf(prepared.rClasses) + libraries.classesJars,
                        keepRules = keepRules(libraries, prepared),
                        javaResourceRules = app.javaResourceRules,
                        protoResources = prepared.linkedResources.archive,
                        target = target,
                        outputs = shrunk,
                    )
                )
                Aapt2(dependenciesResult.androidBuildTools()).convertToBinary(shrunk.protoResources, binaryResources)
                desugaredLibraryDex?.let { writeDesugaredLibrary(target, it) }
            }
            IncrementalCache.ExecutionResult(
                listOfNotNull(
                    shrunk.dex, shrunk.javaResources, shrunk.protoResources, shrunk.mapping, binaryResources, desugaredLibraryDex,
                )
            )
        }
        return Result(
            code = AndroidAppCode(
                dexArchives = listOfNotNull(shrunk.dex, desugaredLibraryDex),
                javaResources = shrunk.javaResources,
                linkedResources = binaryResources,
            ),
            protoResources = shrunk.protoResources,
            mapping = shrunk.mapping,
        )
    }

    private fun writeDesugaredLibrary(target: DexTarget, output: Path) {
        target.desugaredLibrary?.let { dexDesugaredLibrary(it, target, output) }
    }

    private fun keepRules(libraries: ExternalAndroidLibraries, prepared: AndroidResourcesTask.Result): List<Path> =
        libraries.aars.mapNotNull { it.keepRules } +
                listOf(prepared.linkedResources.keepRules, app.keepRules).filter { it.exists() }

    class Result(
        override val code: AndroidAppCode,
        val protoResources: Path,
        val mapping: Path,
    ) : AndroidAppCodeProvider

    class Name(compilation: Compilation) : AndroidAppCodeTaskName<Result>(compilation)
}

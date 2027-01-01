package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.Aapt2
import org.jetbrains.amper.android.packaging.BaselineProfileFiles
import org.jetbrains.amper.android.packaging.ShrinkRequest
import org.jetbrains.amper.android.packaging.ShrunkApp
import org.jetbrains.amper.android.packaging.shrink
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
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
    private val dependencies: AndroidCodeDependencies,
    private val buildTools: TaskDependency<GetAndroidPlatformFileFromPackageTask.Result>,
) : Task<AndroidShrinkTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val prepared = dependencies.resources.result
        val externalDependencies = dependencies.externalDependencies.result
        val moduleClasses = dependencies.modules.flatMap { it.result.classesOutputRoots }
        val target = app.dexTarget(dependencies.platformJar.result.androidJar, dependencies.desugaredLibrary?.result?.library)
        val shrunk = ShrunkApp(taskOutputRoot.path, target)
        val binaryResources = taskOutputRoot.path / "resources.ap_"
        val baselineProfiles = app.baselineProfiles

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = externalDependencies.libraryArchives + moduleClasses + baselineProfiles +
                    listOf(target.androidJar, prepared.rClasses, prepared.linkedResources.archive, app.keepRules),
        ) {
            taskOutputRoot.path.deleteRecursively()
            taskOutputRoot.path.createDirectories()
            val libraries = externalDependencies.androidLibraries()
            reportingPackagingErrors {
                shrink(
                    ShrinkRequest(
                        projectClasses = moduleClasses,
                        otherClasses = listOf(prepared.rClasses) + libraries.classesJars,
                        baselineProfiles = BaselineProfileFiles(
                            ofApp = baselineProfiles,
                            ofLibraries = libraries.aars.mapNotNull { it.baselineProfile },
                        ),
                        keepRules = keepRules(libraries, prepared),
                        javaResourceRules = app.javaResourceRules,
                        protoResources = prepared.linkedResources.archive,
                        outputs = shrunk,
                    )
                )
                Aapt2(buildTools.result.packageDirectory).convertToBinary(shrunk.protoResources, binaryResources)
            }
            IncrementalCache.ExecutionResult(
                shrunk.dexArchives + listOf(
                    shrunk.javaResources, shrunk.protoResources, shrunk.mapping, shrunk.baselineProfile, binaryResources,
                )
            )
        }
        return Result(
            code = AndroidAppCode(
                dexArchives = shrunk.dexArchives,
                javaResources = shrunk.javaResources,
                linkedResources = binaryResources,
                baselineProfile = shrunk.baselineProfile,
            ),
            protoResources = shrunk.protoResources,
            mapping = shrunk.mapping,
        )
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

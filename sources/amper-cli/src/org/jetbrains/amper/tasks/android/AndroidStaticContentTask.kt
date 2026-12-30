package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.StaticContentRequest
import org.jetbrains.amper.android.packaging.packageStaticContent
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidStaticContentTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
    private val externalDependencies: TaskDependency<ResolveExternalDependenciesTask.Result>,
    private val generatedAssetsProviders: List<TaskDependency<AdditionalAndroidAssetsProvider>>,
) : Task<AndroidStaticContentTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val output = taskOutputRoot.path / "static-content.zip"
        val generatedAssets = generatedAssetsProviders.flatMap { it.result.assetsRoots }.map { it.path }
        val resolvedDependencies = externalDependencies.result

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = resolvedDependencies.libraryArchives + generatedAssets +
                    app.foldersByDecreasingPriority.flatMap { [it.assets, it.nativeLibraries] },
        ) {
            val libraries = resolvedDependencies.androidLibraries()
            reportingPackagingErrors {
                packageStaticContent(
                    StaticContentRequest(
                        assetDirectoriesByDecreasingPriority = app.foldersByDecreasingPriority.map { it.assets } +
                                generatedAssets + libraries.aars.mapNotNull { it.assets },
                        appNativeLibraryDirectoriesByDecreasingPriority =
                            app.foldersByDecreasingPriority.map { it.nativeLibraries },
                        dependencyNativeLibraryDirectories = libraries.aars.mapNotNull { it.nativeLibraries },
                        jars = libraries.jars,
                        abiFilters = app.settings.abiFilters.map { it.value }.toSet(),
                        storeNativeLibrariesUncompressed = app.identity.storesNativeLibrariesUncompressed,
                    ),
                    output,
                )
            }
            IncrementalCache.ExecutionResult([output])
        }
        return Result(output)
    }

    class Result(val content: Path) : TaskResult

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "staticContent",
        operationMoniker = "packaging Android assets and native libraries",
    )
}

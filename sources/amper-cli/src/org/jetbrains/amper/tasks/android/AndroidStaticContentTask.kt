package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.StaticContentRequest
import org.jetbrains.amper.android.packaging.packageStaticContent
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidStaticContentTask(
    override val taskName: TaskName,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
) : Task {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val output = taskOutputRoot.path / "static-content.zip"
        val generatedAssets = dependenciesResult
            .filterIsInstance<AdditionalAndroidAssetsProvider>()
            .flatMap { it.assetsRoots }
            .map { it.path }
        val foldersByDecreasingPriority = [app.variantFolders, app.folders]

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = dependenciesResult.externalLibraryArchives() + generatedAssets +
                    foldersByDecreasingPriority.flatMap { [it.assets, it.nativeLibraries] },
        ) {
            val libraries = dependenciesResult.externalAndroidLibraries()
            reportingPackagingErrors {
                packageStaticContent(
                    StaticContentRequest(
                        assetDirectoriesByDecreasingPriority = foldersByDecreasingPriority.map { it.assets } +
                                generatedAssets + libraries.aars.mapNotNull { it.assets },
                        appNativeLibraryDirectoriesByDecreasingPriority =
                            foldersByDecreasingPriority.map { it.nativeLibraries },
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
}

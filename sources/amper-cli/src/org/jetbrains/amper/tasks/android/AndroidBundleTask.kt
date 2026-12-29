package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.android.packaging.AppBundleRequest
import org.jetbrains.amper.android.packaging.AppContents
import org.jetbrains.amper.android.packaging.packageBundle
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.PackageTask
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.PackageTaskResult
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidBundleTask(
    override val taskName: TaskName,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
) : PackageTask {
    override val module: AmperModule
        get() = app.module
    override val buildType: BuildType
        get() = app.buildType
    override val platform: Platform
        get() = Platform.ANDROID
    override val format: PackageTask.Format
        get() = PackageTask.Format.Aab
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val bundle = taskOutputRoot.path / "${module.userReadableName}-${buildType.value}.aab"
        val shrunk = dependenciesResult.requireSingleDependency<AndroidShrinkTask.Result>()
        val contents = AppContents(
            linkedResources = shrunk.protoResources,
            dexArchives = shrunk.code.dexArchives,
            staticContent = dependenciesResult.requireSingleDependency<AndroidStaticContentTask.Result>().content,
            javaResources = shrunk.code.javaResources,
        )

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = contents.files() + listOf(shrunk.mapping, app.signingProperties),
        ) {
            reportingPackagingErrors { packageBundle(bundleRequest(contents, shrunk.mapping), bundle) }
            IncrementalCache.ExecutionResult([bundle])
        }
        checkNativeLibAbiConsistency(module, [bundle])
        return Result([bundle])
    }

    private fun bundleRequest(contents: AppContents, mapping: Path) = AppBundleRequest(
        contents = contents,
        mapping = mapping,
        minSdk = app.identity.minSdk,
        storesNativeLibrariesUncompressed = app.identity.storesNativeLibrariesUncompressed,
        signingKey = app.signingKey(AndroidLocationsSingleton.prefsLocation / "debug.keystore"),
    )

    class Result(override val packagePaths: List<Path>) : PackageTaskResult
}

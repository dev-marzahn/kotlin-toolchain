package org.jetbrains.amper.tasks.android

import com.android.prefs.AndroidLocationsSingleton
import org.jetbrains.amper.android.packaging.AppContents
import org.jetbrains.amper.android.packaging.packageApk
import org.jetbrains.amper.engine.BuildTask
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.util.BuildType
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidBuildTask(
    override val taskName: TaskName,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
) : BuildTask {
    override val module: AmperModule
        get() = app.module
    override val buildType: BuildType
        get() = app.buildType
    override val isTest: Boolean
        get() = false
    override val platform: Platform
        get() = Platform.ANDROID
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val apk = taskOutputRoot.path / "${module.userReadableName}-${buildType.value}.apk"
        val debugKeystore = AndroidLocationsSingleton.prefsLocation / "debug.keystore"
        val contents = dependenciesResult.appContents()

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues,
            inputFiles = contents.files() + listOf(app.signingProperties, debugKeystore),
        ) {
            reportingPackagingErrors {
                packageApk(contents, app.identity.minSdk, app.signingKey(debugKeystore), apk)
            }
            IncrementalCache.ExecutionResult([apk])
        }
        checkNativeLibAbiConsistency(module, [apk])
        return Result(apk)
    }

    class Result(val apk: Path) : TaskResult
}

private fun List<TaskResult>.appContents(): AppContents {
    val code = requireSingleDependency<AndroidAppCodeProvider>().code
    return AppContents(
        linkedResources = code.linkedResources,
        dexArchives = code.dexArchives,
        staticContent = requireSingleDependency<AndroidStaticContentTask.Result>().content,
        javaResources = code.javaResources,
    )
}

internal fun AppContents.files(): List<Path> = dexArchives + listOf(linkedResources, staticContent, javaResources)

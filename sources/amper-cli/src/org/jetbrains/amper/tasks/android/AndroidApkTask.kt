/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.AppContents
import org.jetbrains.amper.android.packaging.packageApk
import org.jetbrains.amper.engine.BuildTask
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.util.BuildVariant
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidApkTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
    private val code: TaskDependency<AndroidAppCodeProvider>,
    private val staticContent: TaskDependency<AndroidStaticContentTask.Result>,
    private val readEnvironment: (String) -> String? = System::getenv,
) : BuildTask<AndroidApkTask.Result>, BuildVariantAware {
    override val module: AmperModule
        get() = app.module
    override val variant: BuildVariant
        get() = app.variant
    override val isTest: Boolean
        get() = false
    override val platform: Platform
        get() = Platform.ANDROID
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val apk = taskOutputRoot.path / "${module.userReadableName}-${variant.name}.apk"
        val contents = appContents(code.result.code, staticContent.result)
        val baselineProfile = code.result.code.baselineProfile
        val signingKey = app.signing.loadKey(readEnvironment)

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues + signingKey.cacheValues,
            inputFiles = contents.files() + listOfNotNull(baselineProfile),
        ) {
            reportingPackagingErrors {
                packageApk(contents, baselineProfile, app.identity.minSdk, signingKey, apk)
            }
            IncrementalCache.ExecutionResult([apk])
        }
        checkNativeLibAbiConsistency(module, [apk])
        return Result(apk)
    }

    class Result(val apk: Path) : TaskResult

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "build",
        operationMoniker = "building Android app",
    )
}

private fun appContents(code: AndroidAppCode, staticContent: AndroidStaticContentTask.Result) = AppContents(
    linkedResources = code.linkedResources,
    dexArchives = code.dexArchives,
    staticContent = staticContent.content,
    javaResources = code.javaResources,
)

internal fun AppContents.files(): List<Path> = dexArchives + listOf(linkedResources, staticContent, javaResources)

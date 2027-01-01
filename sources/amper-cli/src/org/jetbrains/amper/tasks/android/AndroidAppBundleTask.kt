/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.AppBundleRequest
import org.jetbrains.amper.android.packaging.AppContents
import org.jetbrains.amper.android.packaging.SigningKey
import org.jetbrains.amper.android.packaging.packageBundle
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.PackageTask
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.PackageTaskResult
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.util.BuildVariant
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidAppBundleTask(
    override val taskName: Name,
    private val app: AndroidApp,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
    private val shrunkCode: TaskDependency<AndroidShrinkTask.Result>,
    private val staticContent: TaskDependency<AndroidStaticContentTask.Result>,
    private val readEnvironment: (String) -> String? = System::getenv,
): PackageTask<AndroidAppBundleTask.Result>, BuildVariantAware {
    override val module: AmperModule
        get() = app.module
    override val variant: BuildVariant
        get() = app.variant
    override val platform: Platform
        get() = Platform.ANDROID
    override val format: PackageTask.Format
        get() = PackageTask.Format.Aab
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val bundle = taskOutputRoot.path / "${module.userReadableName}-${variant.name}.aab"
        val shrunk = shrunkCode.result
        val contents = AppContents(
            linkedResources = shrunk.protoResources,
            dexArchives = shrunk.code.dexArchives,
            staticContent = staticContent.result.content,
            javaResources = shrunk.code.javaResources,
        )
        val signingKey = app.signing.loadKey(readEnvironment)

        incrementalCache.execute(
            key = taskName.id.value,
            inputValues = app.cacheValues + signingKey.cacheValues,
            inputFiles = contents.files() + listOf(shrunk.mapping),
        ) {
            reportingPackagingErrors { packageBundle(bundleRequest(contents, shrunk.mapping, signingKey), bundle) }
            IncrementalCache.ExecutionResult([bundle])
        }
        checkNativeLibAbiConsistency(module, [bundle])
        return Result([bundle])
    }

    private fun bundleRequest(contents: AppContents, mapping: Path, signingKey: SigningKey?) = AppBundleRequest(
        contents = contents,
        mapping = mapping,
        minSdk = app.identity.minSdk,
        storesNativeLibrariesUncompressed = app.identity.storesNativeLibrariesUncompressed,
        signingKey = signingKey,
    )

    class Result(override val packagePaths: List<Path>) : PackageTaskResult

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "bundle",
        operationMoniker = "bundling Android app",
    )
}

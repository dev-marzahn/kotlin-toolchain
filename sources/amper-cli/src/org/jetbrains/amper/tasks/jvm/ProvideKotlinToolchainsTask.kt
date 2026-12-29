/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.jvm

import org.jetbrains.amper.compilation.KotlinArtifactsDownloader
import org.jetbrains.amper.compilation.bta.loadMaybeCachedImpl
import org.jetbrains.amper.compilation.compiler.StandaloneKotlinCompiler
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TaskName
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains

@OptIn(ExperimentalBuildToolsApi::class)
internal class ProvideKotlinToolchainsTask(
    private val kotlinVersion: KotlinVersion,
    private val userCacheRoot: AmperUserCacheRoot,
    incrementalCache: IncrementalCache,
) : Task {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    override val taskName: TaskName = kotlinToolchainsProvisionTaskName(kotlinVersion)
    private val downloader = KotlinArtifactsDownloader(userCacheRoot, incrementalCache)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result = Result(
        kotlinVersion = kotlinVersion,
        downloader = downloader,
        standaloneCompiler = context(executionContext.eventSink) {
            StandaloneKotlinCompiler.provision(kotlinVersion, userCacheRoot)
        },
    )

    class Result(
        private val kotlinVersion: KotlinVersion,
        private val downloader: KotlinArtifactsDownloader,
        val standaloneCompiler: StandaloneKotlinCompiler?,
    ) : TaskResult {
        val identity: String
            get() = kotlinVersion.notation

        context(_: ProblemReporter)
        suspend fun loadToolchains(): KotlinToolchains =
            KotlinToolchains.loadMaybeCachedImpl(kotlinVersion, downloader)
    }
}

internal fun kotlinToolchainsProvisionTaskName(kotlinVersion: KotlinVersion): TaskName = TaskName(
    internalName = "provideKotlinToolchains${kotlinVersion.notation}",
    operationMoniker = "provisioning Kotlin JVM compiler ${kotlinVersion.notation}",
)
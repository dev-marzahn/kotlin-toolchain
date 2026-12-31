/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.android.lint.AndroidLint
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.toRepository
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.ProvideKotlinCompilerRuntimeTask
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.toIncrementalCacheResult
import java.nio.file.Path

internal class ProvideAndroidLintTask(
    override val taskName: Name,
    private val module: AmperModule,
    private val mavenResolver: CliReportingMavenResolver,
    private val incrementalCache: IncrementalCache,
    private val androidSdkHome: Path,
    private val compilerRuntime: TaskDependency<ProvideKotlinCompilerRuntimeTask.Result>,
) : Task<ProvideAndroidLintTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val version = module.androidMainFragment().settings.android.lint.version
        val repositories = module.mavenResolveRepositories.map { it.toRepository() }.distinct()
        val classpath = incrementalCache.execute(
            key = taskName.id.value,
            inputValues = mapOf("version" to version, "repositories" to repositories.joinToString("|")),
            inputFiles = [],
        ) {
            mavenResolver.resolve(
                coordinates = [MavenCoordinates("com.android.tools.lint", "lint-gradle", version)],
                repositories = repositories,
                scope = ResolutionScope.RUNTIME,
                platform = ResolutionPlatform.JVM,
                resolveSourceMoniker = "Android Lint $version",
            ).toIncrementalCacheResult()
        }.outputFiles
        return Result(AndroidLint(version, classpath, compilerRuntime.result.jdk.homeDir, androidSdkHome))
    }

    class Result(val lint: AndroidLint) : TaskResult

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "provideLint",
        operationMoniker = "provisioning Android Lint",
    )
}

/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.android.packaging.DesugaredLibrary
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.toRepository
import org.jetbrains.amper.frontend.schema.desugarJdkLibsCoordinates
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.tasks.toIncrementalCacheResult
import kotlin.io.path.name

internal class ResolveDesugaredLibraryTask(
    override val taskName: Name,
    private val module: AmperModule,
    private val userCacheRoot: AmperUserCacheRoot,
    private val incrementalCache: IncrementalCache,
) : Task<ResolveDesugaredLibraryTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): Result {
        val coordinates = module.androidMainFragment().settings.android.desugaring.desugarJdkLibsCoordinates
        val repositories = module.mavenResolveRepositories.map { it.toRepository() }.distinct()
        val jars = incrementalCache.execute(
            key = taskName.id.value,
            inputValues = mapOf("coordinates" to coordinates, "repositories" to repositories.joinToString("|")),
            inputFiles = [],
        ) {
            CliReportingMavenResolver(userCacheRoot, incrementalCache).resolve(
                coordinates = [parseCoordinates(coordinates)],
                repositories = repositories,
                scope = ResolutionScope.RUNTIME,
                platform = ResolutionPlatform.JVM,
                resolveSourceMoniker = "core library desugaring of module ${module.userReadableName}",
            ).toIncrementalCacheResult()
        }.outputFiles

        val [configurationJars, implementationJars] = jars.partition { it.name.startsWith("desugar_jdk_libs_configuration") }
        return Result(DesugaredLibrary(implementationJars, configurationJars.single()))
    }

    class Result(val library: DesugaredLibrary) : TaskResult

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "resolveDesugaredLibrary",
        operationMoniker = "resolving the core library for desugaring",
    )
}

private fun parseCoordinates(coordinates: String): MavenCoordinates {
    val [groupId, artifactId, version] = coordinates.split(":")
    return MavenCoordinates(groupId, artifactId, version)
}

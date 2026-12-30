/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.cli.logging.infoNoConsole
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.tasks.ClasspathElementType
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.tasks.TaskResult
import org.slf4j.LoggerFactory
import java.nio.file.Path

internal class TransformAarExternalDependenciesTask(
    override val taskName: Name,
    private val incrementalCache: IncrementalCache,
    private val externalDependencies: TaskDependency<ResolveExternalDependenciesTask.Result>,
) : Task<TransformAarExternalDependenciesTask.Result> {

    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val logger = LoggerFactory.getLogger(javaClass)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val resolvedAndroidDependencies = externalDependencies.result.let { it.compileClasspath + it.runtimeClasspath }

        val executionResult = incrementalCache.execute(
            key = taskName.id.value,
            inputValues = emptyMap(),
            inputFiles = resolvedAndroidDependencies,
        ) {
            if (resolvedAndroidDependencies.isNotEmpty()) {
                logger.infoNoConsole("Transforming AAR external dependencies...")
            }
            val outputs = extractAars(resolvedAndroidDependencies.distinct()).flatMap { it.classesJars }
            IncrementalCache.ExecutionResult(outputs, emptyMap())
        }
        return Result(executionResult.outputFiles, executionResult.outputFiles)
    }

    internal class Result(
        override val compileClasspath: List<Path>,
        override val runtimeClasspath: List<Path>,
    ) : TaskResult, ClasspathProvider {
        override val classpathElementType: ClasspathElementType = ClasspathElementType.TransformedDependencies
    }

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "transformDependencies",
        operationMoniker = "transforming external dependencies",
    )
}

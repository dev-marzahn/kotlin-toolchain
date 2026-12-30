/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.packaging.writeMockableAndroidJar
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
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.tasks.TaskResult
import java.nio.file.Path
import kotlin.io.path.div

internal class MockableAndroidJarTask(
    override val taskName: Name,
    private val incrementalCache: IncrementalCache,
    private val taskOutputRoot: TaskOutputRoot,
    private val platformJar: TaskDependency<GetAndroidPlatformJarTask.Result>,
) : Task<MockableAndroidJarTask.Result> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.CpuIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): Result {
        val mockableJar = taskOutputRoot.path / "mockable-android.jar"
        val androidJar = platformJar.result.androidJar
        val execution = incrementalCache.execute(taskName.id.value, inputValues = emptyMap(), inputFiles = [androidJar]) {
            writeMockableAndroidJar(androidJar, mockableJar)
            IncrementalCache.ExecutionResult([mockableJar])
        }
        return Result(execution.outputFiles)
    }

    class Result(override val runtimeClasspath: List<Path>) : TaskResult, ClasspathProvider {
        override val classpathElementType: ClasspathElementType
            get() = ClasspathElementType.PlatformJar
    }

    class Name(compilation: Compilation) : CompilationTaskName<Result>(
        compilation = compilation,
        internalName = "mockablePlatformJar",
        operationMoniker = "providing mockable platform JAR",
    )
}

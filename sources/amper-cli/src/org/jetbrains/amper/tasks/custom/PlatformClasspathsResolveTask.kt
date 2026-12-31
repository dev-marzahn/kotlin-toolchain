package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.ModuleTaskName
import org.jetbrains.amper.engine.Task
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.plugins.PlatformClasspathsRequest
import org.jetbrains.amper.frontend.plugins.RequestedCompilation
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationClasspath
import org.jetbrains.amper.tasks.ClasspathProvider
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.jvm.compilerClasspathWithoutAars

internal class PlatformClasspathsResolveTask(
    override val taskName: Name,
    private val request: PlatformClasspathsRequest,
    private val classpaths: List<ClasspathOfCompilation>,
) : Task<EmptyTaskResult> {
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        request.node.classpaths = classpaths.map { it.resolve() }
        return EmptyTaskResult
    }

    class ClasspathOfCompilation(
        private val compilation: RequestedCompilation,
        private val elements: List<TaskDependency<ClasspathProvider>>,
    ) {
        context(executionContext: TaskGraphExecutionContext)
        fun resolve(): ShadowCompilationClasspath {
            val requested = compilation
            return ShadowCompilationClasspath().apply {
                platform = requested.platform
                compilation = requested.type
                resolvedFiles = elements.map { it.result }.compilerClasspathWithoutAars().distinct()
            }
        }
    }

    class Name(
        description: TaskFromPluginDescription,
        request: PlatformClasspathsRequest,
    ) : ModuleTaskName<EmptyTaskResult>(
        module = description.enabledIn,
        internalName = description.backendTaskId.value + "*resolve-${request.propertyLocation}",
        operationMoniker = "assembling compile classpaths for `${request.propertyLocation.joinToString(".")}`",
    )
}

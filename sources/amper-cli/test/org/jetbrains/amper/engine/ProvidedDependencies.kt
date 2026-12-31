package org.jetbrains.amper.engine

import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.tasks.TaskResult

internal class ProvidedDependencies {
    private val dependencyBuilder = DependencyBuilderImpl()

    val results: Map<TaskId, TaskResult>
        field = mutableMapOf()

    fun <R : TaskResult> provide(name: TaskName<R>, result: R): TaskDependency<R> {
        results[name.id] = result
        return dependencyBuilder.dependOn(name)
    }
}

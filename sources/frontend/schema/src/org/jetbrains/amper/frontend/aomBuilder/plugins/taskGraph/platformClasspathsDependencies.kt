package org.jetbrains.amper.frontend.aomBuilder.plugins.taskGraph

import org.jetbrains.amper.frontend.plugins.PlatformClasspathsRequest
import org.jetbrains.amper.frontend.plugins.RequestedCompilation
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.generated.ShadowSourcesKind
import org.jetbrains.amper.frontend.schema.enabled

internal fun PlatformClasspathsRequest.edgesToMainCode(): List<TaskGraph.Edge> {
    if (compilations.none { it.isTest }) return []
    return [
        TaskGraph.Edge(TaskGraph.Node.Compilation(from), node.trace) {
            FrontendTaskGraphBundle.message("task.graph.reasons.classpath.resolution.local")
        }
    ]
}

internal fun PlatformClasspathsRequest.edgesToTasksGeneratingSourcesForKsp(
    tasks: List<TaskFromPluginDescription>,
): List<TaskGraph.Edge> {
    val fragmentsForKsp = compilations.filter { it.usesKsp }.flatMap { it.fragments }.toSet()
    return tasks.filter { it.generates(ShadowSourcesKind.KotlinJavaSources, fragmentsForKsp) }.map { task ->
        TaskGraph.Edge(TaskGraph.Node.PluginTask(task), node.trace) {
            FrontendTaskGraphBundle.message("task.graph.reasons.classpath.ksp")
        }
    }
}

internal val RequestedCompilation.usesKsp: Boolean
    get() = fragments.any { it.settings.kotlin.ksp.enabled }

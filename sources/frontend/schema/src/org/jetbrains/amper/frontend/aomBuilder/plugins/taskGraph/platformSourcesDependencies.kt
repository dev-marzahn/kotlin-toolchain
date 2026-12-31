package org.jetbrains.amper.frontend.aomBuilder.plugins.taskGraph

import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.plugins.GeneratedPathKind
import org.jetbrains.amper.frontend.plugins.PlatformSourcesRequest
import org.jetbrains.amper.frontend.plugins.TaskFromPluginDescription
import org.jetbrains.amper.frontend.plugins.generated.ShadowSourcesKind
import org.jetbrains.amper.frontend.types.generated.*

internal fun PlatformSourcesRequest.edgesToGeneratingTasks(tasks: List<TaskFromPluginDescription>): List<TaskGraph.Edge> {
    if (!node.includeGenerated) return []
    val requestedFragments = compilations.flatMap { it.fragments }.toSet()
    return tasks.filter { it.generates(node.kind, requestedFragments) }.map { task ->
        TaskGraph.Edge(TaskGraph.Node.PluginTask(task), node.includeGeneratedDelegate.trace) {
            FrontendTaskGraphBundle.message(node.kind.reasonMessageKey)
        }
    }
}

internal fun TaskFromPluginDescription.generates(kind: ShadowSourcesKind, fragments: Set<Fragment>): Boolean =
    outputs.mapNotNull { it.outputMark }.any { it.kind.sourcesKind == kind && it.associateWith in fragments }

private val GeneratedPathKind.sourcesKind: ShadowSourcesKind?
    get() = when (this) {
        GeneratedPathKind.KotlinSources, GeneratedPathKind.JavaSources -> ShadowSourcesKind.KotlinJavaSources
        GeneratedPathKind.JvmResources -> ShadowSourcesKind.Resources
        GeneratedPathKind.CinteropDefFile -> null
    }

internal val ShadowSourcesKind.reasonMessageKey: String
    get() = when (this) {
        ShadowSourcesKind.KotlinJavaSources -> "task.graph.reasons.generated.sources"
        ShadowSourcesKind.Resources -> "task.graph.reasons.generated.resources"
    }

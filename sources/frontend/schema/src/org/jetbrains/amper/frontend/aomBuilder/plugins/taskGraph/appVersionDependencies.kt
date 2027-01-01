package org.jetbrains.amper.frontend.aomBuilder.plugins.taskGraph

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.plugins.MergedManifestsRequest
import org.jetbrains.amper.frontend.plugins.PlatformClasspathsRequest
import org.jetbrains.amper.frontend.plugins.PlatformSourcesRequest
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.schema.ProductType
import org.jetbrains.amper.frontend.types.generated.*

internal fun AmperModule.edgesFromRClassesToAppVersion(): List<TaskGraph.Edge> =
    edgesToAppVersion(reasonMessageKey = "task.graph.reasons.r.classes.app.version")

internal fun MergedManifestsRequest.edgesToAppVersion(): List<TaskGraph.Edge> =
    from.edgesToAppVersion(reasonMessageKey = "task.graph.reasons.merged.manifest.app.version")

private fun AmperModule.edgesToAppVersion(reasonMessageKey: String): List<TaskGraph.Edge> {
    if (type != ProductType.ANDROID_APP) return []
    return tasksFromPlugins.mapNotNull { task ->
        task.appVersionFile?.let { file ->
            TaskGraph.Edge(TaskGraph.Node.PluginTask(task), file.trace) {
                FrontendTaskGraphBundle.message(reasonMessageKey)
            }
        }
    }
}

internal fun PlatformClasspathsRequest.edgesToAppVersion(): List<TaskGraph.Edge> {
    if (compilations.none { it.platform == ShadowPlatform.Android && !it.isTest }) return []
    return from.edgesFromRClassesToAppVersion()
}

internal fun PlatformSourcesRequest.edgesToMainCodeForKsp(): List<TaskGraph.Edge> {
    if (!node.includeGenerated || compilations.none { it.isTest && it.usesKsp }) return []
    return [
        TaskGraph.Edge(TaskGraph.Node.Compilation(from), node.includeGeneratedDelegate.trace) {
            FrontendTaskGraphBundle.message("task.graph.reasons.generated.sources.ksp.tests")
        }
    ]
}

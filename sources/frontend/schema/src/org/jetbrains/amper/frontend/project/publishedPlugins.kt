package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.plugins.parsePluginManifestFromModuleFile
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.Project
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.ProblemReporter
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo

context(_: ProblemReporter)
internal fun Project.publishedPluginReferences(): List<PublishedPluginReference> =
    publishedPlugins.mapNotNull { pluginImport ->
        pluginImport.readCoordinates(PublishedKind.Plugin)
            ?.let { PublishedPluginReference(it, pluginImport.repository) }
    }

context(_: ProblemReporter)
fun AmperProjectContext.diagnoseTakenPluginIds(plugins: List<FetchedPlugin>) {
    val ownerById = localPluginModulesById().toMutableMap()
    for (plugin in plugins) {
        val coordinates = plugin.reference.coordinates
        val owner = ownerById.putIfAbsent(plugin.data.id, coordinates.toString()) ?: continue
        reportBundleError(
            source = coordinates.asBuildProblemSource(),
            diagnosticId = ProjectDiagnosticId.PublishedPluginIdTaken,
            messageKey = "published.plugin.id.taken",
            coordinates,
            plugin.data.id.value,
            owner,
        )
    }
}

private fun AmperProjectContext.localPluginModulesById(): Map<PluginData.Id, String> =
    enabledLocalAmperPluginModuleFiles.mapNotNull { moduleFile ->
        val manifest = context(contentProvider, projectRoot) { parsePluginManifestFromModuleFile(moduleFile) }
        manifest?.let { it.id to moduleFile.relativeTo(projectRoot.path).invariantSeparatorsPathString }
    }.toMap()

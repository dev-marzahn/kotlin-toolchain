package org.jetbrains.amper.frontend.aomBuilder

import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.api.asTrace
import org.jetbrains.amper.frontend.api.asTraceable
import org.jetbrains.amper.frontend.contexts.Context
import org.jetbrains.amper.frontend.contexts.Contexts
import org.jetbrains.amper.frontend.contexts.ContextsInheritance
import org.jetbrains.amper.frontend.contexts.DefaultInheritance
import org.jetbrains.amper.frontend.contexts.MainTestInheritance
import org.jetbrains.amper.frontend.contexts.PathCtx
import org.jetbrains.amper.frontend.contexts.PathInheritance
import org.jetbrains.amper.frontend.contexts.plus
import org.jetbrains.amper.frontend.project.AmperFrontendProjectRoot
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.frontend.schema.Module
import org.jetbrains.amper.frontend.tree.BooleanNode
import org.jetbrains.amper.frontend.tree.MappingNode
import org.jetbrains.amper.frontend.tree.RefinedTreeNode
import org.jetbrains.amper.frontend.tree.TreeRefiner
import org.jetbrains.amper.frontend.tree.copy
import org.jetbrains.amper.frontend.tree.get
import org.jetbrains.amper.frontend.tree.mergeTrees
import org.jetbrains.amper.frontend.tree.reading.CatalogVersionsParsingMode
import org.jetbrains.amper.frontend.tree.reading.YamlDocumentsCache
import org.jetbrains.amper.frontend.tree.reading.readTree
import org.jetbrains.amper.frontend.types.SchemaTypingContext
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path

internal class PluginTemplate(val pluginId: PluginData.Id, val file: Path, val tree: MappingNode)

context(
    _: ProblemReporter,
    types: SchemaTypingContext,
    _: FileContentProvider,
    _: AmperFrontendProjectRoot,
    _: YamlDocumentsCache,
)
internal fun readPluginTemplates(plugins: List<FetchedPlugin>, versionsCatalog: VersionCatalog): List<PluginTemplate> =
    plugins.mapNotNull { plugin ->
        plugin.moduleTemplate?.let { file ->
            val tree = readTree(
                file,
                types.templateDeclaration,
                file.asPathCtx(),
                catalogVersionsMode = CatalogVersionsParsingMode.TakeFrom(versionsCatalog),
            )
            PluginTemplate(plugin.data.id, file, tree)
        }
    }

internal fun ModuleTreesReadResult.withTemplatesOfEnabledPlugins(
    file: Path,
    pluginTemplates: List<PluginTemplate>,
): ModuleTreesReadResult {
    if (pluginTemplates.isEmpty()) return this
    val pluginsTree = readPluginsBlock(file)
    val enabledTemplates = pluginTemplates.filter { template ->
        (pluginsTree[template.pluginId.value]["enabled"] as? BooleanNode)?.value == true
    }
    val appliedTemplates = enabledTemplates.map { it.file.asTraceable(it.file.asTrace()) }
    return ModuleTreesReadResult(
        trees = trees + enabledTemplates.map { it.tree },
        templateGraph = templateGraph + (file to templateGraph[file].orEmpty() + appliedTemplates),
        pluginTemplateFiles = enabledTemplates.map { it.file }.toSet(),
    )
}

internal fun ModuleTreesReadResult.refinerWith(scopes: ContextsInheritance<Context>): TreeRefiner =
    TreeRefiner(scopes, precedence = PluginTemplatesLast(pluginTemplateFiles, scopes))

private class PluginTemplatesLast(
    private val pluginTemplateFiles: Set<Path>,
    private val scopes: ContextsInheritance<Context>,
) : ContextsInheritance<Context> {

    override fun Contexts.compareContexts(other: Contexts): ContextsInheritance.Result {
        val file = definingFile()
        val otherFile = other.definingFile()
        val isFromPlugin = file in pluginTemplateFiles
        return when {
            file == null || otherFile == null || isFromPlugin == otherFile in pluginTemplateFiles ->
                with(scopes) { this@compareContexts.compareContexts(other) }
            isFromPlugin -> ContextsInheritance.Result.IS_LESS_SPECIFIC
            else -> ContextsInheritance.Result.IS_MORE_SPECIFIC
        }
    }

    private fun Contexts.definingFile(): Path? = firstNotNullOfOrNull { (it as? PathCtx)?.path }
}

private fun ModuleTreesReadResult.readPluginsBlock(file: Path): RefinedTreeNode? {
    val mergedTree = mergeTrees(trees)
    val pluginsOnly = mergedTree.copy(children = mergedTree.children.filter { it.key == Module::plugins.name })
    val refiner = TreeRefiner(PathInheritance(templateGraph, file) + MainTestInheritance + DefaultInheritance)
    return context(NoopProblemReporter) {
        refiner.refineTree(pluginsOnly, [file.asPathCtx()], withDefaults = false)
    }[Module::plugins]
}

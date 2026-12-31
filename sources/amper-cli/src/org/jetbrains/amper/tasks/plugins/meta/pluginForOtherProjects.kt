package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.CliBundle
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.catalogs.BUILT_IN_CATALOG_NAMES
import org.jetbrains.amper.frontend.project.AmperFrontendProjectRoot
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.tree.KeyValue
import org.jetbrains.amper.frontend.tree.copy
import org.jetbrains.amper.frontend.tree.diagnoseUnknownProperties
import org.jetbrains.amper.frontend.tree.reading.CatalogVersionsParsingMode
import org.jetbrains.amper.frontend.tree.reading.ReferencesParsingMode
import org.jetbrains.amper.frontend.tree.reading.UnknownPropertiesParsingMode
import org.jetbrains.amper.frontend.tree.reading.YamlDocumentsCache
import org.jetbrains.amper.frontend.tree.reading.readTree
import org.jetbrains.amper.frontend.types.SchemaTypingContext
import org.jetbrains.amper.plugins.published.PublishedPlugin
import org.jetbrains.amper.plugins.published.PublishedPluginInfo
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.plugins.schema.model.asSuccessOrNull
import org.jetbrains.amper.plugins.schema.model.withoutOrigin
import org.jetbrains.amper.problems.reporting.DiagnosticId
import org.jetbrains.amper.problems.reporting.ProblemReporter
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.isRegularFile

internal enum class PublishedPluginDiagnosticId : DiagnosticId {
    PathOfOwnProject,
    TemplatePropertyNotSupported,
}

private val templatePropertiesOfOwnProject: Set<String> = ["apply", "plugins"]

context(_: ProblemReporter)
internal fun AmperProjectContext.pluginForOtherProjects(
    pluginModule: AmperModule,
    pluginData: PluginData,
): PublishedPlugin = context(contentProvider, projectRoot, YamlDocumentsCache()) {
    val templateFile = pluginModule.source.moduleDir / "module-template.yaml"
    PublishedPlugin(
        info = PublishedPluginInfo(
            id = pluginData.id,
            description = pluginData.description,
            settingsClass = pluginData.pluginSettingsSearchResult.asSuccessOrNull()?.name,
            declarations = pluginData.declarations.withoutOrigin(),
        ),
        pluginYaml = pluginYamlForOtherProjects(pluginModule, pluginData),
        moduleTemplate = if (templateFile.isRegularFile()) {
            templateForOtherProjects(templateFile, pluginModule)
        } else {
            null
        },
    )
}

context(_: ProblemReporter, _: FileContentProvider, _: AmperFrontendProjectRoot, _: YamlDocumentsCache)
private fun pluginYamlForOtherProjects(pluginModule: AmperModule, pluginData: PluginData): String {
    val file = pluginModule.source.moduleDir / "plugin.yaml"
    val tree = readTree(
        file = file,
        declaration = SchemaTypingContext([pluginData]).pluginYamlDeclaration(pluginData.id),
        referenceParsingMode = ReferencesParsingMode.Parse,
        parseContexts = false,
    )
    reportPathsOfOwnProject(tree)
    return textForOtherProjects(file, tree, pluginModule.usedCatalog, catalogsOfOtherProjects = [])
}

context(_: ProblemReporter, _: FileContentProvider, _: AmperFrontendProjectRoot, _: YamlDocumentsCache)
private fun templateForOtherProjects(file: Path, pluginModule: AmperModule): String {
    val tree = readTree(
        file = file,
        declaration = SchemaTypingContext().templateDeclaration,
        unknownPropertiesMode = UnknownPropertiesParsingMode.BestEffortSilently,
        catalogVersionsMode = CatalogVersionsParsingMode.TakeFrom(pluginModule.usedCatalog),
    )
    val [propertiesOfOwnProject, otherProperties] = tree.children.partition { it.key in templatePropertiesOfOwnProject }
    reportPropertiesOfOwnProject(propertiesOfOwnProject)
    val treeForOtherProjects = tree.copy(children = otherProperties)
    diagnoseUnknownProperties(treeForOtherProjects)
    reportPathsOfOwnProject(treeForOtherProjects)
    return textForOtherProjects(
        file = file,
        tree = treeForOtherProjects,
        catalog = pluginModule.usedCatalog,
        catalogsOfOtherProjects = BUILT_IN_CATALOG_NAMES,
    )
}

context(_: ProblemReporter)
private fun reportPropertiesOfOwnProject(properties: List<KeyValue>) {
    properties.forEach { property ->
        reportBundleError(
            source = property.keyTrace.asBuildProblemSource(),
            diagnosticId = PublishedPluginDiagnosticId.TemplatePropertyNotSupported,
            messageKey = "published.plugin.template.property",
            property.key,
            bundle = CliBundle,
        )
    }
}

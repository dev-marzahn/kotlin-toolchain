package org.jetbrains.amper.cli.project

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.frontend.project.ProjectDiagnosticId
import org.jetbrains.amper.frontend.project.PublishedPluginReference
import org.jetbrains.amper.frontend.project.diagnoseTakenPluginIds
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.plugins.published.PublishedPluginInfo
import org.jetbrains.amper.plugins.published.PublishedPluginResult
import org.jetbrains.amper.plugins.published.readPublishedPlugin
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.plugins.schema.model.PluginSettingsSearchResult
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempFile
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

context(_: ProblemReporter)
internal suspend fun AmperProjectContext.fetchPublishedPlugins(
    userCacheRoot: AmperUserCacheRoot,
): List<FetchedPlugin> {
    if (publishedPluginReferences.isEmpty()) return []
    return spanBuilder("Fetch published plugins").use {
        val plugins = context(contentProvider) {
            publishedPluginReferences.fetchEach(userCacheRoot) { reference, jar ->
                reference.readFetchedJar(jar, templatesDir = projectBuildDir / "published-plugins")
            }
        }
        diagnoseTakenPluginIds(plugins)
        plugins
    }
}

context(_: ProblemReporter)
private fun PublishedPluginReference.readFetchedJar(jar: Path, templatesDir: Path): FetchedPlugin? =
    when (val result = readPublishedPlugin(jar, toolchainVersion = AmperBuild.mavenVersion)) {
        is PublishedPluginResult.Read -> FetchedPlugin(
            reference = this,
            data = result.plugin.info.toPluginData(PluginData.Source.Published(coordinates.toString())),
            moduleTemplate = result.plugin.moduleTemplate?.let { template ->
                templateFileIn(templatesDir).apply { replaceTextIfChanged(template) }
            },
        )
        is PublishedPluginResult.BuiltWithOtherToolchain -> {
            reportBundleError(
                source = coordinates.asBuildProblemSource(),
                diagnosticId = ProjectDiagnosticId.PublishedPluginForOtherToolchain,
                messageKey = "published.plugin.for.other.toolchain",
                coordinates,
                result.toolchainVersion,
                AmperBuild.mavenVersion,
            )
            null
        }
        PublishedPluginResult.NotAPlugin -> {
            reportBundleError(
                source = coordinates.asBuildProblemSource(),
                diagnosticId = ProjectDiagnosticId.PublishedFileIsNoPlugin,
                messageKey = "published.plugin.malformed",
                coordinates,
                repository.url,
                jar,
            )
            null
        }
    }

private fun PublishedPluginInfo.toPluginData(source: PluginData.Source) = PluginData(
    id = id,
    pluginSettingsSearchResult = settingsClass?.let(PluginSettingsSearchResult::Success),
    description = description,
    source = source,
    declarations = declarations,
)

private fun PublishedPluginReference.templateFileIn(templatesDir: Path): Path =
    templatesDir / coordinates.groupId / "${coordinates.artifactId}-${coordinates.version}.module-template.yaml"

private fun Path.replaceTextIfChanged(text: String) {
    if (isRegularFile() && readText() == text) return
    createParentDirectories()
    val newFile = createTempFile(directory = parent, prefix = name)
    newFile.writeText(text)
    newFile.moveTo(this, StandardCopyOption.ATOMIC_MOVE)
}

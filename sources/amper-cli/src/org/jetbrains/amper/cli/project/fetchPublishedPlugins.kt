package org.jetbrains.amper.cli.project

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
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
    resolutionSettings: AmperResolutionSettings,
): List<FetchedPlugin> {
    if (publishedPluginReferences.isEmpty()) return []
    return spanBuilder("Fetch published plugins").use {
        val plugins = context(contentProvider) {
            publishedPluginReferences.fetchEach(resolutionSettings) { reference, jar ->
                reference.readFetchedJar(jar, filesDir = projectBuildDir / "published-plugins")
            }
        }
        diagnoseTakenPluginIds(plugins)
        plugins
    }
}

context(_: ProblemReporter)
private fun PublishedPluginReference.readFetchedJar(jar: FetchedFile, filesDir: Path): FetchedPlugin? =
    when (val result = readPublishedPlugin(jar.path, toolchainVersion = AmperBuild.mavenVersion)) {
        is PublishedPluginResult.Read -> FetchedPlugin(
            source = PublishedPluginJar(
                coordinates = coordinates,
                repository = jar.repository,
                pluginYaml = writeFile(filesDir, "plugin.yaml", result.plugin.pluginYaml),
            ),
            data = result.plugin.info.toPluginData(PluginData.Source.Published(coordinates.toString())),
            moduleTemplate = result.plugin.moduleTemplate?.let { writeFile(filesDir, "module-template.yaml", it) },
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
                jar.path,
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

private fun PublishedPluginReference.writeFile(filesDir: Path, name: String, text: String): Path {
    val file = filesDir / coordinates.groupId / "${coordinates.artifactId}-${coordinates.version}.$name"
    file.replaceTextIfChanged(text)
    return file
}

private fun Path.replaceTextIfChanged(text: String) {
    if (isRegularFile() && readText() == text) return
    createParentDirectories()
    val newFile = createTempFile(directory = parent, prefix = name)
    newFile.writeText(text)
    newFile.moveTo(this, StandardCopyOption.ATOMIC_MOVE)
}

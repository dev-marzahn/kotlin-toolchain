package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.aomBuilder.defaultMavenRepositories
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.toRepository
import org.jetbrains.amper.frontend.dr.resolver.toDrMavenCoordinates
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.BuildProblemImpl
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.run.ToolingArtifactsDownloader
import java.nio.file.Path

context(_: ProblemReporter)
internal suspend fun CliReportingMavenResolver.resolvePublishedPlugin(plugin: PublishedPluginJar): List<Path> =
    resolveFor(
        plugin = plugin,
        libraries = [plugin.coordinates.toDrMavenCoordinates()],
        repositories = [plugin.repository] + defaultMavenRepositories,
    )

context(_: ProblemReporter)
internal suspend fun CliReportingMavenResolver.checkLibrariesNamedByPublishedPlugins(model: Model) {
    val repositories = model.modules.flatMap { it.mavenResolveRepositories }
    val librariesByPlugin = model.modules.flatMap { it.tasksFromPlugins }.flatMap { task ->
        task.requestedClasspaths.map { request ->
            task.codeSource to request.externalDependencies.map { it.toDrMavenCoordinates() }
        }
    }
    for ([plugin, libraries] in librariesByPlugin.distinct()) {
        if (plugin is PublishedPluginJar && libraries.isNotEmpty()) {
            val _ = resolveFor(plugin, libraries, repositories)
        }
    }
}

context(problemReporter: ProblemReporter)
private suspend fun CliReportingMavenResolver.resolveFor(
    plugin: PublishedPluginJar,
    libraries: List<MavenCoordinates>,
    repositories: List<ResolutionRepository>,
): List<Path> = context(ProblemReporterAt(plugin.coordinates.asBuildProblemSource(), problemReporter)) {
    ToolingArtifactsDownloader(this).downloadToolingArtifacts(
        resolveSourceMoniker = "the plugin ${plugin.coordinates}",
        coordinates = libraries,
        repositories = repositories.map { it.toRepository() }.distinct(),
    )
}

private class ProblemReporterAt(
    private val source: BuildProblemSource,
    private val problemReporter: ProblemReporter,
) : ProblemReporter {
    override fun reportMessage(message: BuildProblem) = problemReporter.reportMessage(
        BuildProblemImpl(source, message.message, message.level, message.type, message.diagnosticId)
    )
}

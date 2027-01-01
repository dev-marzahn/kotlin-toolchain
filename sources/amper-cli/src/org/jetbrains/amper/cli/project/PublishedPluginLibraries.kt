package org.jetbrains.amper.cli.project

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.PublishedPluginJar
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies.Companion.toRepository
import org.jetbrains.amper.frontend.dr.resolver.toDrMavenCoordinates
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.BuildProblemImpl
import org.jetbrains.amper.problems.reporting.BuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.mapConcurrentlyPreservingProblemOrder
import org.jetbrains.amper.run.ToolingArtifactsDownloader
import java.nio.file.Path

internal fun Model.repositoriesForLibrariesOf(plugin: PublishedPluginJar): List<ResolutionRepository> =
    ([plugin.repository] + modules.flatMap { it.mavenResolveRepositories }).distinct()

internal class PublishedPluginLibraries(private val model: Model, mavenResolver: CliReportingMavenResolver) {
    private val downloader = ToolingArtifactsDownloader(mavenResolver)

    context(problemReporter: ProblemReporter)
    suspend fun resolve(jar: PublishedPluginJar, libraries: List<MavenCoordinates> = [jar.coordinates]): List<Path> =
        context(ProblemReporterAt(jar.coordinates.asBuildProblemSource(), problemReporter)) {
            downloader.downloadToolingArtifacts(
                resolveSourceMoniker = "the plugin ${jar.coordinates}",
                coordinates = libraries.map { it.toDrMavenCoordinates() },
                repositories = model.repositoriesForLibrariesOf(jar).map { it.toRepository() }.distinct(),
            )
        }

    context(_: ProblemReporter)
    suspend fun checkAll() {
        val failures = model.amperPlugins.map { it.source }.filterIsInstance<PublishedPluginJar>()
            .flatMap { plugin -> classpathsOf(plugin).map { plugin to it } }
            .mapConcurrentlyPreservingProblemOrder { [plugin, libraries], reporter ->
                try {
                    val _ = context(reporter) { resolve(plugin, libraries) }
                    null
                } catch (e: UserReadableError) {
                    e
                }
            }
        failures.firstNotNullOfOrNull { it }?.let { throw it }
    }

    private fun classpathsOf(plugin: PublishedPluginJar): List<List<MavenCoordinates>> {
        val namedInPluginYaml = model.modules.flatMap { it.tasksFromPlugins }
            .filter { it.codeSource == plugin }
            .flatMap { it.requestedClasspaths }
            .map { it.externalDependencies }
            .filter { it.isNotEmpty() }
        return ([[plugin.coordinates]] + namedInPluginYaml)
            .distinctBy { libraries -> libraries.map { it.toDrMavenCoordinates() } }
    }
}

private class ProblemReporterAt(
    private val source: BuildProblemSource,
    private val problemReporter: ProblemReporter,
) : ProblemReporter {
    override fun reportMessage(message: BuildProblem) = problemReporter.reportMessage(
        BuildProblemImpl(source, message.message, message.level, message.type, message.diagnosticId)
    )
}

package org.jetbrains.amper.cli.project

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.aomBuilder.readCredentials
import org.jetbrains.amper.frontend.api.Traceable
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.dr.resolver.isInsecureRepositoryUrl
import org.jetbrains.amper.frontend.dr.resolver.toDrMavenCoordinates
import org.jetbrains.amper.frontend.dr.resolver.warnAboutInsecureRepository
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.FetchedPlugin
import org.jetbrains.amper.frontend.project.ProjectDiagnosticId
import org.jetbrains.amper.frontend.project.PublishedReference
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.anyErrorsReported
import org.jetbrains.amper.problems.reporting.mapConcurrentlyPreservingProblemOrder
import org.jetbrains.amper.problems.reporting.replayProblemsTo
import org.jetbrains.amper.published.files.PublishedFileResult
import org.jetbrains.amper.published.files.fetchPublishedFile
import org.slf4j.LoggerFactory
import java.nio.file.Path

private val logger = LoggerFactory.getLogger("fetchPublishedReferences")

internal class FetchedFile(val path: Path, val repository: ResolutionRepository)

internal class FetchedReferences(val catalogs: List<VersionCatalog>, val plugins: List<FetchedPlugin>)

context(problemReporter: ProblemReporter)
internal suspend fun AmperProjectContext.fetchPublishedReferences(
    resolutionSettings: AmperResolutionSettings,
): FetchedReferences {
    val catalogProblems = CollectingProblemReporter()
    val pluginProblems = CollectingProblemReporter()
    val fetched = coroutineScope {
        val catalogs = async { context(catalogProblems) { fetchImportedCatalogs(resolutionSettings) } }
        val plugins = async { context(pluginProblems) { fetchPublishedPlugins(resolutionSettings) } }
        FetchedReferences(catalogs.await(), plugins.await())
    }
    catalogProblems.replayProblemsTo(problemReporter)
    pluginProblems.replayProblemsTo(problemReporter)
    if (catalogProblems.anyErrorsReported || pluginProblems.anyErrorsReported) {
        userReadableError("failed to fetch the published catalogs and plugins of the project, refer to the errors above")
    }
    return fetched
}

context(_: ProblemReporter, contentProvider: FileContentProvider)
internal suspend fun <R : PublishedReference, T : Any> List<R>.fetchEach(
    resolutionSettings: AmperResolutionSettings,
    readFile: context(ProblemReporter) (reference: R, file: FetchedFile) -> T?,
): List<T> {
    warnAboutInsecureRepositories()
    return mapConcurrentlyPreservingProblemOrder { reference, referenceReporter ->
        context(referenceReporter) {
            reference.fetch(resolutionSettings)?.let { file -> readFile(reference, file) }
        }
    }.filterNotNull()
}

private fun List<PublishedReference>.warnAboutInsecureRepositories() {
    map { it.repository.url }
        .distinct()
        .filter(::isInsecureRepositoryUrl)
        .forEach(logger::warnAboutInsecureRepository)
}

context(_: ProblemReporter, _: FileContentProvider)
private suspend fun PublishedReference.fetch(resolutionSettings: AmperResolutionSettings): FetchedFile? {
    val credentials = repository.credentials?.let { it.readCredentials() ?: return null }
    val resolutionRepository = ResolutionRepository(repository.id, repository.url, credentials)
    val result = fetchPublishedFile(
        coordinates = coordinates.toDrMavenCoordinates(),
        extension = kind.fileExtension,
        repository = with(ModuleDependencies) { resolutionRepository.toRepository() },
        userCacheRoot = resolutionSettings.userCacheRoot,
        trustCheck = resolutionSettings.trustCheck,
    )
    return when (result) {
        is PublishedFileResult.Fetched -> FetchedFile(result.path, resolutionRepository)
        is PublishedFileResult.Failure -> {
            reportFailure(result)
            null
        }
    }
}

context(_: ProblemReporter)
private fun PublishedReference.reportFailure(failure: PublishedFileResult.Failure) {
    val [mistake: Traceable, diagnosticId, messageKey] = when (failure) {
        is PublishedFileResult.NotInRepository ->
            Triple(coordinates, ProjectDiagnosticId.PublishedFileNotInRepository, "published.file.not.in.repository")
        is PublishedFileResult.RepositoryUnavailable ->
            Triple(repository, ProjectDiagnosticId.PublishedRepositoryUnavailable, "published.repository.unavailable")
        is PublishedFileResult.ChecksumNotConfirmed ->
            Triple(coordinates, ProjectDiagnosticId.PublishedChecksumNotConfirmed, "published.checksum.not.confirmed")
        is PublishedFileResult.Refused ->
            Triple(coordinates, ProjectDiagnosticId.PublishedFileRefused, "published.file.refused")
    }
    reportBundleError(
        source = mistake.asBuildProblemSource(),
        diagnosticId = diagnosticId,
        messageKey = messageKey,
        coordinates,
        repository.url,
        failure.reason,
        kind.displayName,
    )
}

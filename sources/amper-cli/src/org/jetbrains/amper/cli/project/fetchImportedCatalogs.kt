package org.jetbrains.amper.cli.project

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.ResolutionRepository
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.aomBuilder.readCredentials
import org.jetbrains.amper.frontend.api.Traceable
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.catalogs.readFetchedFile
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.dr.resolver.ModuleDependencies
import org.jetbrains.amper.frontend.dr.resolver.isInsecureRepositoryUrl
import org.jetbrains.amper.frontend.dr.resolver.toDrMavenCoordinates
import org.jetbrains.amper.frontend.dr.resolver.warnAboutInsecureRepository
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.frontend.project.ImportedCatalog
import org.jetbrains.amper.frontend.project.ProjectDiagnosticId
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.problems.reporting.anyErrorsReported
import org.jetbrains.amper.problems.reporting.mapConcurrentlyPreservingProblemOrder
import org.jetbrains.amper.problems.reporting.plus
import org.jetbrains.amper.published.files.PublishedFileResult
import org.jetbrains.amper.published.files.fetchPublishedFile
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("fetchImportedCatalogs")

context(problemReporter: ProblemReporter)
internal suspend fun AmperProjectContext.fetchImportedCatalogs(
    resolutionSettings: AmperResolutionSettings,
): List<VersionCatalog> {
    if (importedCatalogs.isEmpty()) return []
    warnAboutInsecureRepositories()

    val collecting = CollectingProblemReporter()
    val catalogs = spanBuilder("Fetch imported catalogs").use {
        context(collecting + problemReporter) {
            importedCatalogs.mapConcurrentlyPreservingProblemOrder { catalog, catalogReporter ->
                context(catalogReporter, contentProvider) { catalog.fetch(resolutionSettings) }
            }
        }
    }
    if (collecting.anyErrorsReported) {
        userReadableError("failed to import the catalogs of the project, refer to the errors above")
    }
    return catalogs.filterNotNull()
}

private fun AmperProjectContext.warnAboutInsecureRepositories() {
    importedCatalogs.map { it.repository.url }
        .distinct()
        .filter(::isInsecureRepositoryUrl)
        .forEach(logger::warnAboutInsecureRepository)
}

context(_: ProblemReporter, _: FileContentProvider)
private suspend fun ImportedCatalog.fetch(resolutionSettings: AmperResolutionSettings): VersionCatalog? {
    val credentials = repository.credentials?.let { it.readCredentials() ?: return null }
    val resolutionRepository = ResolutionRepository(repository.id, repository.url, credentials)
    val result = fetchPublishedFile(
        coordinates = coordinates.toDrMavenCoordinates(),
        extension = "toml",
        repository = with(ModuleDependencies) { resolutionRepository.toRepository() },
        userCacheRoot = resolutionSettings.userCacheRoot,
        trustCheck = resolutionSettings.trustCheck,
    )
    return when (result) {
        is PublishedFileResult.Fetched -> readFetchedFile(result.path)
        is PublishedFileResult.Failure -> {
            reportFailure(result)
            null
        }
    }
}

context(_: ProblemReporter)
private fun ImportedCatalog.reportFailure(failure: PublishedFileResult.Failure) {
    val [mistake: Traceable, diagnosticId, messageKey] = when (failure) {
        is PublishedFileResult.NotInRepository ->
            Triple(coordinates, ProjectDiagnosticId.CatalogNotInRepository, "imported.catalog.not.in.repository")
        is PublishedFileResult.RepositoryUnavailable ->
            Triple(
                repository,
                ProjectDiagnosticId.CatalogRepositoryUnavailable,
                "imported.catalog.repository.unavailable",
            )
        is PublishedFileResult.ChecksumNotConfirmed ->
            Triple(
                coordinates,
                ProjectDiagnosticId.CatalogChecksumNotConfirmed,
                "imported.catalog.checksum.not.confirmed",
            )
        is PublishedFileResult.Refused ->
            Triple(coordinates, ProjectDiagnosticId.CatalogRefused, "imported.catalog.refused")
    }
    reportBundleError(
        source = mistake.asBuildProblemSource(),
        diagnosticId = diagnosticId,
        messageKey = messageKey,
        coordinates,
        repository.url,
        failure.reason,
    )
}

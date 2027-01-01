package org.jetbrains.amper.cli.project

import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.catalogs.readFetchedFile
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use

context(_: ProblemReporter)
internal suspend fun AmperProjectContext.fetchImportedCatalogs(
    resolutionSettings: AmperResolutionSettings,
): List<VersionCatalog> {
    if (importedCatalogs.isEmpty()) return []
    return spanBuilder("Fetch imported catalogs").use {
        context(contentProvider) {
            importedCatalogs.fetchEach(resolutionSettings) { catalog, file -> catalog.readFetchedFile(file.path) }
        }
    }
}

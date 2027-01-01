package org.jetbrains.amper.cli.project

import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.catalogs.readFetchedFile
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.telemetry.spanBuilder
import org.jetbrains.amper.telemetry.use

context(_: ProblemReporter)
internal suspend fun AmperProjectContext.fetchImportedCatalogs(
    userCacheRoot: AmperUserCacheRoot,
): List<VersionCatalog> {
    if (importedCatalogs.isEmpty()) return []
    return spanBuilder("Fetch imported catalogs").use {
        context(contentProvider) {
            importedCatalogs.fetchEach(userCacheRoot) { catalog, file -> catalog.readFetchedFile(file.path) }
        }
    }
}

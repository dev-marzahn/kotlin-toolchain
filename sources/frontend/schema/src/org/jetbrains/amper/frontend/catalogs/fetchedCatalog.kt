package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.FileContentProvider
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.project.ImportedCatalog
import org.jetbrains.amper.frontend.project.ProjectDiagnosticId
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.tomlj.TomlTable
import java.nio.file.Path

context(contentProvider: FileContentProvider, _: ProblemReporter)
fun ImportedCatalog.readFetchedFile(file: Path): VersionCatalog? {
    val catalogToml = readCatalogToml(file, contentProvider)
        ?: return reportNoCatalog("imported.catalog.unreadable", file)

    val syntaxError = catalogToml.parseResult.errors().firstOrNull()
    if (syntaxError != null) {
        val line = syntaxError.position().line().toString()
        return reportNoCatalog("imported.catalog.syntax.error", file, line, syntaxError.message)
    }
    if (!catalogToml.hasCatalogTable()) return reportNoCatalog("imported.catalog.malformed", file)

    return catalogToml.toVersionCatalog(name)
}

private val catalogTables = ["versions", "libraries", "plugins", "bundles"]

private fun CatalogToml.hasCatalogTable(): Boolean = catalogTables.any { parseResult.get(it) is TomlTable }

context(_: ProblemReporter)
private fun ImportedCatalog.reportNoCatalog(messageKey: String, file: Path, vararg details: String?): Nothing? {
    reportBundleError(
        source = coordinates.asBuildProblemSource(),
        diagnosticId = ProjectDiagnosticId.ImportedFileIsNoCatalog,
        messageKey = messageKey,
        coordinates,
        repository.url,
        file,
        *details,
    )
    return null
}

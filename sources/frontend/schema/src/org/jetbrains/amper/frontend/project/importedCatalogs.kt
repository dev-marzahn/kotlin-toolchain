package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.catalogs.BUILT_IN_CATALOG_NAMES
import org.jetbrains.amper.frontend.catalogs.CATALOG_NAME_PATTERN
import org.jetbrains.amper.frontend.catalogs.PROJECT_CATALOG_NAME
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.Project
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(_: ProblemReporter)
internal fun Project.importedCatalogs(): List<ImportedCatalog> = catalogs.mapNotNull { [name, catalogImport] ->
    val isNameUsable = checkCatalogName(name)
    val coordinates = catalogImport.readCoordinates(PublishedKind.Catalog)
    if (isNameUsable && coordinates != null) {
        ImportedCatalog(name.value, coordinates, catalogImport.repository)
    } else {
        null
    }
}

context(_: ProblemReporter)
private fun checkCatalogName(name: TraceableString): Boolean {
    val [diagnosticId, messageKey] = when {
        name.value == PROJECT_CATALOG_NAME || name.value in BUILT_IN_CATALOG_NAMES ->
            ProjectDiagnosticId.CatalogNameTaken to "imported.catalog.name.taken"
        !name.value.matches(catalogName) ->
            ProjectDiagnosticId.CatalogNameInvalid to "imported.catalog.name.invalid"
        else -> return true
    }
    reportBundleError(name.asBuildProblemSource(), diagnosticId, messageKey, name.value)
    return false
}

private val catalogName = Regex(CATALOG_NAME_PATTERN)

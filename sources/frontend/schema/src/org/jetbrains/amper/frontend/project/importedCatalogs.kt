package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.catalogs.BUILT_IN_CATALOG_NAMES
import org.jetbrains.amper.frontend.catalogs.CATALOG_NAME_PATTERN
import org.jetbrains.amper.frontend.catalogs.PROJECT_CATALOG_NAME
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.CatalogImport
import org.jetbrains.amper.frontend.schema.Project
import org.jetbrains.amper.frontend.schema.toMavenCoordinates
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(_: ProblemReporter)
internal fun Project.importedCatalogs(): List<ImportedCatalog> = catalogs.mapNotNull { [name, catalogImport] ->
    val isNameUsable = checkCatalogName(name)
    val coordinates = catalogImport.readCoordinates()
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

context(_: ProblemReporter)
private fun CatalogImport.readCoordinates(): MavenCoordinates? {
    val parts = from.split(":")
    val [diagnosticId, messageKey, refusedText] = when {
        parts.size != 3 || parts.last().isEmpty() || !parts.take(2).all { it.matches(coordinatesPart) } ->
            Triple(ProjectDiagnosticId.CatalogCoordinatesInvalid, "imported.catalog.coordinates.invalid", from)
        !isExactVersion(parts.last()) ->
            Triple(ProjectDiagnosticId.CatalogVersionNotExact, "imported.catalog.version.not.exact", parts.last())
        else -> return from.toMavenCoordinates(fromDelegate.trace)
    }
    reportBundleError(fromDelegate.asBuildProblemSource(), diagnosticId, messageKey, refusedText)
    return null
}

private fun isExactVersion(version: String): Boolean =
    version.matches(exactVersion) && !version.matches(changingVersion)

private val catalogName = Regex(CATALOG_NAME_PATTERN)
private val coordinatesPart = Regex("[A-Za-z0-9._-]+")
private val exactVersion = Regex("[A-Za-z0-9._+-]*[A-Za-z0-9_]")
private val changingVersion = Regex("latest(\\..*)?|release|.*-SNAPSHOT", RegexOption.IGNORE_CASE)

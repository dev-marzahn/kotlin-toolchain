package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.PlainCatalogVersion
import org.jetbrains.amper.frontend.RichCatalogVersion
import org.jetbrains.amper.frontend.UnquotedCatalogVersion
import org.jetbrains.amper.frontend.UnusableCatalogVersion
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.api.Trace
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.diagnostics.FrontendDiagnosticId
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.problems.reporting.BuildProblemType
import org.jetbrains.amper.problems.reporting.ProblemReporter

private val catalogVersionReference = Regex("\\$$CATALOG_NAME_PATTERN\\.versions\\..*")

internal fun isCatalogVersionReference(text: String): Boolean = text.matches(catalogVersionReference)

context(_: ProblemReporter)
internal fun VersionCatalog.findVersionWithReport(reference: String, referenceTrace: Trace): PlainCatalogVersion? {
    val key = reference.removePrefix("$")
    return when (val version = versions[key]) {
        is PlainCatalogVersion -> version
        is UnusableCatalogVersion -> {
            reportUnusableVersion(version, reference, referenceTrace)
            null
        }
        null -> {
            reportBundleError(
                source = referenceTrace.asBuildProblemSource(),
                diagnosticId = FrontendDiagnosticId.NoCatalogValue,
                messageKey = "no.catalog.version",
                key,
                problemType = BuildProblemType.UnresolvedReference,
            )
            null
        }
    }
}

context(_: ProblemReporter)
internal fun reportUnusableVersion(version: UnusableCatalogVersion, reference: String, referenceTrace: Trace) {
    reportBundleError(
        source = referenceTrace.asBuildProblemSource(),
        diagnosticId = when (version) {
            is RichCatalogVersion -> FrontendDiagnosticId.RichCatalogVersion
            is UnquotedCatalogVersion -> FrontendDiagnosticId.UnquotedCatalogVersion
        },
        messageKey = when (version) {
            is RichCatalogVersion -> "rich.catalog.version"
            is UnquotedCatalogVersion -> "unquoted.catalog.version"
        },
        reference,
        version.entryName,
        "${version.trace.file}:${version.trace.range.start.line + 1}",
    )
}

package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.api.FileWithRangeTrace
import org.jetbrains.amper.frontend.api.Trace
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.asFileBuildProblemSource
import org.jetbrains.amper.frontend.diagnostics.FrontendDiagnosticId
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.tree.reading.maven.validateAndReportMavenCoordinates
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(_: ProblemReporter)
internal fun checkLibraryCoordinates(library: TraceableString, reference: String, referenceTrace: Trace): Boolean {
    val declaration = library.trace as? FileWithRangeTrace ?: return true
    val coordinatesProblems = CollectingProblemReporter()
    val isValid = context(coordinatesProblems) {
        validateAndReportMavenCoordinates(library.asFileBuildProblemSource(), library.value)
    }
    if (isValid) return true

    reportBundleError(
        source = referenceTrace.asBuildProblemSource(),
        diagnosticId = FrontendDiagnosticId.InvalidCatalogLibrary,
        messageKey = "invalid.catalog.library",
        reference,
        library.value,
        "${declaration.file}:${declaration.range.start.line + 1}",
        coordinatesProblems.problems.first().message,
    )
    return false
}

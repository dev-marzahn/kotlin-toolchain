package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.asBuildProblemSource
import org.jetbrains.amper.frontend.reportBundleError
import org.jetbrains.amper.frontend.schema.PublishedImport
import org.jetbrains.amper.frontend.schema.toMavenCoordinates
import org.jetbrains.amper.frontend.types.generated.*
import org.jetbrains.amper.problems.reporting.ProblemReporter

context(_: ProblemReporter)
internal fun PublishedImport.readCoordinates(kind: PublishedKind): MavenCoordinates? {
    val parts = from.split(":")
    val [diagnosticId, messageKey] = when {
        parts.size != 3 || parts.last().isEmpty() || !parts.take(2).all { it.matches(coordinatesPart) } ->
            ProjectDiagnosticId.PublishedCoordinatesInvalid to "published.coordinates.invalid"
        !isExactVersion(parts.last()) ->
            ProjectDiagnosticId.PublishedVersionNotExact to "published.version.not.exact"
        else -> return from.toMavenCoordinates(fromDelegate.trace)
    }
    reportBundleError(
        source = fromDelegate.asBuildProblemSource(),
        diagnosticId = diagnosticId,
        messageKey = messageKey,
        from,
        kind.displayName,
        kind.exampleArtifact,
    )
    return null
}

private fun isExactVersion(version: String): Boolean =
    version.matches(exactVersion) && !version.matches(changingVersion)

private val coordinatesPart = Regex("[A-Za-z0-9._-]+")
private val exactVersion = Regex("[A-Za-z0-9._+-]*[A-Za-z0-9_]")
private val changingVersion = Regex("latest(\\..*)?|release|.*-SNAPSHOT", RegexOption.IGNORE_CASE)

package org.jetbrains.amper.frontend

import org.jetbrains.amper.frontend.api.DerivedValueTrace
import org.jetbrains.amper.frontend.api.FileWithRangeTrace
import org.jetbrains.amper.frontend.api.ResolvedReferenceTrace
import org.jetbrains.amper.problems.reporting.FileWithRangeBuildProblemSource
import org.jetbrains.amper.problems.reporting.SourceRange
import java.nio.file.Path

data class CatalogVersionBuildProblemSource(
    override val file: Path,
    override val range: SourceRange,
    val versionOrigin: String,
) : FileWithRangeBuildProblemSource

internal fun DerivedValueTrace.asCatalogVersionBuildProblemSourceOrNull(): CatalogVersionBuildProblemSource? {
    if (this !is ResolvedReferenceTrace || resolvedValue !is PlainCatalogVersion) return null
    val reference = referenceTrace as? FileWithRangeTrace ?: return null
    return CatalogVersionBuildProblemSource(
        file = reference.file,
        range = reference.range,
        versionOrigin = "$resolvedValue $description",
    )
}

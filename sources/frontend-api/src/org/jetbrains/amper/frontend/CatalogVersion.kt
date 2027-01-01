package org.jetbrains.amper.frontend

import org.jetbrains.amper.frontend.api.FileWithRangeTrace
import org.jetbrains.amper.frontend.api.Trace
import org.jetbrains.amper.frontend.api.Traceable
import org.jetbrains.amper.frontend.api.TraceableVersion

sealed interface CatalogVersion : Traceable

class PlainCatalogVersion(value: String, trace: Trace) : TraceableVersion(value, trace), CatalogVersion

sealed interface UnusableCatalogVersion : CatalogVersion {
    val entryName: String
    override val trace: FileWithRangeTrace
}

class RichCatalogVersion(
    override val entryName: String,
    override val trace: FileWithRangeTrace,
) : UnusableCatalogVersion

class UnquotedCatalogVersion(
    override val entryName: String,
    override val trace: FileWithRangeTrace,
) : UnusableCatalogVersion


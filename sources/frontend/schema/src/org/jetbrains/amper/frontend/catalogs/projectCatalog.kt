package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.InMemoryVersionCatalog
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.project.AmperProjectContext

internal const val PROJECT_CATALOG_NAME = "libs"

internal val AmperProjectContext.projectVersionsCatalogOrMissing: VersionCatalog
    get() = projectVersionsCatalog ?: MissingProjectCatalog

private object MissingProjectCatalog : InMemoryVersionCatalog {
    override val names: Set<String> = [PROJECT_CATALOG_NAME]
    override val entries: Map<String, TraceableString> = emptyMap()
}

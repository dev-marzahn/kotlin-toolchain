package org.jetbrains.amper.frontend.catalogs

import org.jetbrains.amper.frontend.EmptyVersionCatalog
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.plus
import org.jetbrains.amper.frontend.project.AmperProjectContext

internal const val CATALOG_NAME_PATTERN = "[A-Za-z][A-Za-z0-9_-]*"

internal const val PROJECT_CATALOG_NAME = "libs"

internal fun AmperProjectContext.projectCatalogWith(fetchedCatalogs: List<VersionCatalog>): VersionCatalog =
    fetchedCatalogs.fold(projectVersionsCatalog ?: EmptyVersionCatalog, VersionCatalog::plus)

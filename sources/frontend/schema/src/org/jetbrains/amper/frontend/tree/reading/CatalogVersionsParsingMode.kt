package org.jetbrains.amper.frontend.tree.reading

import org.jetbrains.amper.frontend.VersionCatalog

sealed interface CatalogVersionsParsingMode {
    data object LeaveAsText : CatalogVersionsParsingMode

    class TakeFrom(val catalog: VersionCatalog) : CatalogVersionsParsingMode
}

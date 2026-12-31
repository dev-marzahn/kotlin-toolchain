package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode

class CatalogImport : SchemaNode() {

    @SchemaDoc("The Maven coordinates of the catalog, `group:artifact:version`, with an exact version")
    val from by value<String>()

    @SchemaDoc("The Maven repository that the catalog is published to")
    val repository by value<Repository>()
}

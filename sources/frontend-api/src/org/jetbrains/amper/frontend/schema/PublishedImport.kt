package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode

class PublishedImport : SchemaNode() {

    @SchemaDoc("The Maven coordinates, `group:artifact:version`, with an exact version")
    val from by value<String>()

    @SchemaDoc("The Maven repository to download it from")
    val repository by value<Repository>()
}

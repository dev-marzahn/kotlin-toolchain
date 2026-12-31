package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.schema.Repository

class ImportedCatalog(
    val name: String,
    val coordinates: MavenCoordinates,
    val repository: Repository,
)

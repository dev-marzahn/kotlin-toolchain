package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.schema.Repository

class ImportedCatalog(
    val name: String,
    override val coordinates: MavenCoordinates,
    override val repository: Repository,
) : PublishedReference {
    override val kind = PublishedKind.Catalog
}

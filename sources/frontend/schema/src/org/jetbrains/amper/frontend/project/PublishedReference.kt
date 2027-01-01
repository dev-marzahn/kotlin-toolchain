package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.schema.Repository

sealed interface PublishedReference {
    val coordinates: MavenCoordinates
    val repository: Repository
    val kind: PublishedKind
}

enum class PublishedKind(val displayName: String, val fileExtension: String, internal val exampleArtifact: String) {
    Catalog(displayName = "catalog", fileExtension = "toml", exampleArtifact = "company-catalog"),
    Plugin(displayName = "plugin", fileExtension = "jar", exampleArtifact = "code-check"),
}

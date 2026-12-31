package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.frontend.MavenCoordinates
import org.jetbrains.amper.frontend.schema.Repository
import org.jetbrains.amper.plugins.schema.model.PluginData
import java.nio.file.Path

class PublishedPluginReference(
    override val coordinates: MavenCoordinates,
    override val repository: Repository,
) : PublishedReference {
    override val kind = PublishedKind.Plugin
}

class FetchedPlugin(
    val reference: PublishedPluginReference,
    val data: PluginData,
    val moduleTemplate: Path?,
)

package org.jetbrains.amper.frontend

import java.nio.file.Path
import kotlin.io.path.div

sealed interface AmperPluginSource {
    val pluginYaml: Path
}

class LocalPluginModule(val module: AmperModule) : AmperPluginSource {
    override val pluginYaml: Path get() = module.source.moduleDir / "plugin.yaml"
}

class PublishedPluginJar(
    val coordinates: MavenCoordinates,
    val repository: ResolutionRepository,
    override val pluginYaml: Path,
) : AmperPluginSource


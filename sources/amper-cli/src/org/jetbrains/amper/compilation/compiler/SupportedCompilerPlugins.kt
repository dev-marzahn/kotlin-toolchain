package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.compilation.SCompilerPluginConfig
import org.jetbrains.amper.compilation.SCompilerPluginConfig.MavenCoordinates

internal val bundledThirdPartyPlugins: Set<MavenCoordinates> = [
    MavenCoordinates("io.insert-koin", "koin-compiler-plugin", "1.3.0-Beta1"),
]

internal class SupportedCompilerPlugins(
    private val kotlinPluginIds: Set<String>,
    private val thirdPartyPlugins: Set<MavenCoordinates> = [],
) {
    fun containsAll(plugins: List<SCompilerPluginConfig>): Boolean =
        plugins.all { it.id in kotlinPluginIds || it.coordinates in thirdPartyPlugins }
}

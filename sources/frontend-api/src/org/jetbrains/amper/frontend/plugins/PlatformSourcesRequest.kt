package org.jetbrains.amper.frontend.plugins

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatformSources

class PlatformSourcesRequest(
    val node: ShadowPlatformSources,
    val from: AmperModule,
    val propertyLocation: List<String>,
) {
    val compilations: List<RequestedCompilation>
        get() = from.requestedCompilations(node.platforms, node.compilations)

    val missingPlatforms: List<ShadowPlatform>
        get() = node.platforms.distinct() - from.platformsForPlugins.toSet()
}

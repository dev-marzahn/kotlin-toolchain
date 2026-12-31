package org.jetbrains.amper.frontend.plugins

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatformClasspaths

private val platformsWithCompileClasspath: Set<ShadowPlatform> = [ShadowPlatform.Jvm, ShadowPlatform.Android]

class PlatformClasspathsRequest(
    val node: ShadowPlatformClasspaths,
    val from: AmperModule,
    val propertyLocation: List<String>,
) {
    val compilations: List<RequestedCompilation>
        get() = from.requestedCompilations(node.platforms, node.compilations)
            .filter { it.platform in platformsWithCompileClasspath }

    val missingPlatforms: List<ShadowPlatform>
        get() = node.platforms.distinct() - from.platformsForPlugins.intersect(platformsWithCompileClasspath)
}

package org.jetbrains.amper.frontend.plugins

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Fragment
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.fragmentsTargeting
import org.jetbrains.amper.frontend.plugins.generated.ShadowCompilationType
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform

class RequestedCompilation(
    val module: AmperModule,
    val platform: ShadowPlatform,
    val type: ShadowCompilationType,
) {
    val isTest: Boolean
        get() = type == ShadowCompilationType.Test

    val fragments: List<Fragment>
        get() = module.fragmentsTargeting(platform.inModel, isTest)
}

fun AmperModule.requestedCompilations(
    platforms: List<ShadowPlatform>,
    types: List<ShadowCompilationType>,
): List<RequestedCompilation> {
    val requestedPlatforms = platformsForPlugins.filter { platforms.isEmpty() || it in platforms }
    val requestedTypes = ShadowCompilationType.entries.filter { types.isEmpty() || it in types }
    return requestedPlatforms.flatMap { platform ->
        requestedTypes.map { type -> RequestedCompilation(this, platform, type) }
    }
}

val AmperModule.platformsForPlugins: List<ShadowPlatform>
    get() = ShadowPlatform.entries.filter { it.inModel in leafPlatforms }

val ShadowPlatform.inModel: Platform
    get() = Platform.leafPlatforms.single { it.schemaValue == schemaValue }

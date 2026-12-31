package org.jetbrains.amper.frontend.dr.resolver

import org.jetbrains.amper.dependency.resolution.Cache
import org.jetbrains.amper.dependency.resolution.Context
import org.jetbrains.amper.dependency.resolution.SettingsBuilder
import org.jetbrains.amper.dependency.resolution.trust.MustSetTrustCheck

@OptIn(MustSetTrustCheck::class)
internal fun AmperResolutionSettings.createContext(
    resolutionCache: Cache = Cache(),
    configure: SettingsBuilder.() -> Unit = {},
): Context {
    val projectSettings = this
    return Context(resolutionCache) {
        cache = projectSettings.fileCacheBuilder
        openTelemetry = projectSettings.openTelemetry
        incrementalCache = projectSettings.incrementalCache
        trustCheck = projectSettings.trustCheck
        configure()
    }
}

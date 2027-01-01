package org.jetbrains.amper.frontend.dr.resolver

import org.jetbrains.amper.dependency.resolution.ResolvedGraph
import org.jetbrains.amper.dependency.resolution.dependencyPaths
import org.jetbrains.amper.incrementalcache.IncrementalCache
import java.nio.file.Path
import kotlin.io.path.pathString

val AmperResolutionSettings.cacheInputs: Map<String, String>
    get() = mapOf(
        "userCacheRoot" to userCacheRoot.path.pathString,
        "trustedKeys" to trustCheck?.keysFingerprint.orEmpty(),
    )

suspend fun MavenResolver.resolveFilesCached(
    cacheKey: String,
    inputValues: Map<String, String>,
    resolve: suspend () -> ResolvedGraph,
): List<Path> {
    val incrementalCache = resolutionSettings.incrementalCache ?: return resolve().root.dependencyPaths()
    return incrementalCache.execute(
        key = cacheKey,
        inputValues = resolutionSettings.cacheInputs + inputValues,
        inputFiles = [],
    ) {
        val resolved = resolve()
        IncrementalCache.ExecutionResult(
            outputFiles = resolved.root.dependencyPaths(),
            expirationTime = resolved.expirationTime,
        )
    }.outputFiles
}

package org.jetbrains.amper.android.lint

import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkPackageRequest
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProvider
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkResult
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.dependency.resolution.dependencyPaths
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.dr.resolver.MavenResolver
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.test.Dirs
import org.jetbrains.amper.test.android.AndroidTools
import org.jetbrains.amper.test.dr.toMavenCoordinates
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.test.assertIs

internal const val LINT_VERSION = "32.5.3"
internal const val COMPILE_SDK = 36
internal val testJavaHome = Path(System.getProperty("java.home"))

private val repositories = [
    MavenRepository("https://cache-redirector.jetbrains.com/repo.maven.apache.org/maven2"),
    MavenRepository("https://cache-redirector.jetbrains.com/dl.google.com/dl/android/maven2"),
]

internal class LintTools(cacheState: Path) {
    private val userCacheRoot = AmperUserCacheRoot(Dirs.userCacheRoot)
    private val incrementalCache = IncrementalCache(cacheState / "tools.state", codeVersion = "1")
    private val mavenResolver =
        MavenResolver(AmperResolutionSettings(userCacheRoot, trustCheck = null, incrementalCache))

    suspend fun androidLint() = AndroidLint(
        version = LINT_VERSION,
        classpath = resolve("com.android.tools.lint:lint-gradle:$LINT_VERSION", ResolutionPlatform.JVM, transitive = true),
        javaHome = testJavaHome,
        androidSdkHome = androidSdkHome(),
    )

    suspend fun aar(coordinates: String): Path =
        resolve(coordinates, ResolutionPlatform.ANDROID, transitive = false).single()

    private suspend fun androidSdkHome(): Path {
        val sdkHome = AndroidTools.prepareForTests().androidSdkHome
        val provider = AndroidSdkProvider(userCacheRoot, incrementalCache, sdkRoot = sdkHome)
        val platform = AndroidSdkPackageRequest.Platform(COMPILE_SDK, minorApiLevel = 0, sdkExtension = null)
        val provisioned = context(NoopProblemReporter, NoopEventSink) { provider.provision(platform) }
        assertIs<AndroidSdkResult.Success>(provisioned)
        return sdkHome
    }

    private suspend fun resolve(coordinates: String, platform: ResolutionPlatform, transitive: Boolean): List<Path> =
        context(NoopProblemReporter) {
            mavenResolver.resolve(
                coordinates = [coordinates.toMavenCoordinates()],
                repositories = repositories,
                scope = ResolutionScope.RUNTIME,
                platform = platform,
                resolveSourceMoniker = coordinates,
                transitive = transitive,
            ).root.dependencyPaths()
        }
}

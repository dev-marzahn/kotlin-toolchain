package org.jetbrains.amper.compilation

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

private const val POM = "com/example/code-check/1.0.0/code-check-1.0.0.pom"
private const val JAR = "com/example/code-check/1.0.0/code-check-1.0.0.jar"

class KotlinArtifactsDownloaderTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    private val published by lazy { (tempDir / "published").createDirectories().toRealPath() }
    private val cache by lazy { tempDir / "cache" }
    private val downloader by lazy {
        val incrementalCache = IncrementalCache(tempDir / "incremental.state", codeVersion = "1")
        val settings = AmperResolutionSettings(AmperUserCacheRoot(cache), trustCheck = null, incrementalCache)
        KotlinArtifactsDownloader(CliReportingMavenResolver(settings))
    }

    @Test
    fun `modules with different repositories do not resolve the same compiler plugin again`() = runTestWithMdc {
        publish(
            POM,
            """
            <project>
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>code-check</artifactId>
              <version>1.0.0</version>
            </project>
            """.trimIndent(),
        )
        publish(JAR, "a compiler plugin")
        lateinit var repository: MavenRepository
        lateinit var otherRepository: MavenRepository
        val _ = withFileServer(published, testReporter) { url ->
            repository = MavenRepository(url)
            otherRepository = MavenRepository("$url/other")
            val _ = downloadPlugin([repository])
            val _ = downloadPlugin([repository, otherRepository])
        }
        (cache / ".m2.cache" / POM).deleteExisting()

        assertEquals(["code-check-1.0.0.jar"], downloadPlugin([repository]))
        assertEquals(["code-check-1.0.0.jar"], downloadPlugin([repository, otherRepository]))
    }

    private fun publish(path: String, content: String) {
        val file = (published / path).createParentDirectories()
        file.writeText(content)
        file.resolveSibling("${file.name}.sha256").writeText(content.sha256String())
    }

    private suspend fun downloadPlugin(repositories: List<Repository>): List<String> {
        val plugin = SCompilerPluginConfig(
            id = "code-check",
            options = [],
            coordinates = SCompilerPluginConfig.MavenCoordinates("com.example", "code-check", "1.0.0"),
        )
        return context(CollectingProblemReporter()) {
            downloader.downloadKotlinCompilerPlugin(plugin, repositories)
        }.map { it.name }
    }
}

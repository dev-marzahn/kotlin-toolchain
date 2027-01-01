package org.jetbrains.amper.resolver

import org.jetbrains.amper.CliReportingMavenResolver
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.ResolutionPlatform
import org.jetbrains.amper.dependency.resolution.ResolutionScope
import org.jetbrains.amper.dependency.resolution.trust.FileToCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustDecision
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.dr.toMavenCoordinates
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RefusedMetadataTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `a refused POM is the same problem for modules with different repositories`() = runTestWithMdc {
        val published = (tempDir / "published").createDirectories().toRealPath()
        publishPom(published / "com/example/changed/1.0.0/changed-1.0.0.pom")

        val _ = withFileServer(published, testReporter) { url ->
            val repository = MavenRepository(url)

            assertEquals(["changed-1.0.0.pom is refused"], problemsOfResolution([repository]))
            assertEquals(
                ["changed-1.0.0.pom is refused"],
                problemsOfResolution([repository, MavenRepository("$url/other")]),
            )
        }
    }

    private suspend fun problemsOfResolution(repositories: List<Repository>): List<String> {
        val incrementalCache = IncrementalCache(tempDir / "incremental.state", codeVersion = "1")
        val resolver = CliReportingMavenResolver(
            AmperResolutionSettings(AmperUserCacheRoot(tempDir / "cache"), RefuseEveryFile, incrementalCache)
        )
        val reporter = CollectingProblemReporter()
        val _ = assertFailsWith<UserReadableError> {
            context(reporter) {
                resolver.resolve(
                    coordinates = ["com.example:changed:1.0.0".toMavenCoordinates()],
                    repositories = repositories,
                    scope = ResolutionScope.RUNTIME,
                    platform = ResolutionPlatform.JVM,
                    resolveSourceMoniker = "test",
                )
            }
        }
        return reporter.problems.map { it.message }
    }

    private fun publishPom(file: Path) {
        val content = """
            <project>
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>changed</artifactId>
              <version>1.0.0</version>
            </project>
        """.trimIndent()
        file.createParentDirectories().writeText(content)
        file.resolveSibling("${file.name}.sha256").writeText(content.sha256String())
    }

    private object RefuseEveryFile : TrustCheck {
        override val keysFingerprint = "refuse every file"
        override fun checksGroup(groupId: String) = true
        override suspend fun check(file: FileToCheck) = TrustDecision.Refused("${file.name} is refused")
    }
}

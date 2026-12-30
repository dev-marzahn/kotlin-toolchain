package org.jetbrains.amper.cli.commands

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.wrapper.AmperWrappers
import org.jetbrains.amper.wrapper.GitHubRelease
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.UnknownHostException
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ForkReleasesTest {

    @TempDir
    lateinit var tempDir: Path

    @ParameterizedTest
    @ValueSource(strings = ["https://github.com/dev-marzahn/kotlin-toolchain/releases", "https://proxy.example/releases"])
    fun `the newest stable release is the one that GitHub calls latest, also behind a proxy`(releasesPage: String) = runTestWithMdc {
        val scripts = generateScripts()
        val answers = mapOf(
            "$releasesPage/latest/download/kotlin" to scripts.getValue("kotlin"),
            "$releasesPage/latest/download/kotlin.bat" to scripts.getValue("kotlin.bat"),
        )

        val fetched = releasesAnswering("$releasesPage/download") { respond(answers.getValue(it.url.toString())) }
            .fetchScripts(DesiredRelease.NewestStable)

        assertEquals("100.1.0", fetched.version)
    }

    @Test
    fun `a version the fork never released is named`() = runTestWithMdc {
        val releases = releasesAnswering { respondError(HttpStatusCode.NotFound) }

        val error = assertFailsWith<UserReadableError> { releases.fetchScripts(DesiredRelease.Version("100.9.0")) }

        assertContains(error.message, "This fork never released version 100.9.0")
        assertEquals([], error.suppressedExceptions)
    }

    @Test
    fun `a script with an invalid release tag is refused`() = runTestWithMdc {
        val scripts = generateScripts()
        val releases = releasesAnswering { request ->
            respond(scripts.getValue(request.url.segments.last()).replace("v100.1.0", "v100 1 0"))
        }

        val error = assertFailsWith<UserReadableError> { releases.fetchScripts(DesiredRelease.NewestStable) }

        assertContains(error.message, "is not a script of the Kotlin Toolchain")
        assertContains(error.message, "v100 1 0")
    }

    @Test
    fun `without a network the message names the address and the cause`() = runTestWithMdc {
        val releases = releasesAnswering { throw UnknownHostException("github.com") }

        val error = assertFailsWith<UserReadableError> { releases.fetchScripts(DesiredRelease.Nightly) }

        assertContains(error.message, "https://github.com/dev-marzahn/kotlin-toolchain/releases/download/nightly/kotlin")
        assertContains(error.message, "UnknownHostException: github.com")
    }

    private fun generateScripts(): Map<String, String> {
        val folder = (tempDir / "published").createDirectory()
        val release = GitHubRelease("v100.1.0", macosAarch64Sha256 = "a".repeat(64), linuxX64Sha256 = "b".repeat(64))
        val _ = AmperWrappers.generate(folder, "100.1.0", amperDistTgzSha256 = "c".repeat(64), release = release)
        return ["kotlin", "kotlin.bat"].associateWith { script -> (folder / script).readText() }
    }

    private fun releasesAnswering(
        downloadRoot: String = GITHUB_DOWNLOAD_ROOT,
        handler: MockRequestHandler,
    ) = ForkReleases(
        DownloadRoot(downloadRoot, customizedBy = null),
        scriptsCache = tempDir / "cache",
        httpClient = HttpClient(MockEngine(handler)) { expectSuccess = true },
    )
}

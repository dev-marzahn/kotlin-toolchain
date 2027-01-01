package org.jetbrains.amper.cli.project

import com.sun.net.httpserver.Authenticator
import com.sun.net.httpserver.BasicAuthenticator
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.frontend.VersionCatalog
import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.RequestHistory
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FetchImportedCatalogsTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { (tempDir / "project").createDirectories().toRealPath() }
    private val published by lazy { (tempDir / "published").createDirectories().toRealPath() }
    private val resolutionSettings by lazy {
        AmperResolutionSettings(AmperUserCacheRoot(tempDir / "cache"), trustCheck = null)
    }

    @Test
    fun `a fetched catalog needs no network until its version changes`() = runTestWithMdc {
        publish("1.0.0", "[versions]\nkotlin = \"2.3.10\"")
        publish("1.1.0", "[versions]\nkotlin = \"2.3.20\"")

        val _ = withRepository { url ->
            writeImport("1.0.0", url)
            assertEquals("2.3.10", fetch().single().kotlinVersion())
        }
        val requestsOfSecondFetch = withRepository { url ->
            writeImport("1.0.0", url)
            assertEquals("2.3.10", fetch().single().kotlinVersion())
        }.requests
        assertEquals([], requestsOfSecondFetch)

        val _ = withRepository { url ->
            writeImport("1.1.0", url)
            assertEquals("2.3.20", fetch().single().kotlinVersion())
        }
    }

    @Test
    fun `a version that the repository does not have is an error at the coordinates`() = runTestWithMdc {
        val _ = withRepository { url ->
            writeImport("1.0.0", url)
            assertEquals(
                "project.yaml:3:11: The repository $url does not have the catalog " +
                        "`com.example:company-catalog:1.0.0`: The repository has no file company-catalog-1.0.0.toml",
                problemOfFetch(),
            )
        }
    }

    @Test
    fun `a file that does not match its checksum is an error at the coordinates`() = runTestWithMdc {
        publish("1.0.0", "[versions]", checksum = "[libraries]".sha256String())

        val _ = withRepository { url ->
            writeImport("1.0.0", url)
            assertContains(
                problemOfFetch(),
                "project.yaml:3:11: The repository $url has no matching checksum for the catalog " +
                        "`com.example:company-catalog:1.0.0`: ",
            )
        }
    }

    @Test
    fun `a repository that does not answer is an error at the repository`() = runTestWithMdc {
        lateinit var stoppedServer: String
        val _ = withRepository { url -> stoppedServer = url }
        writeImport("1.0.0", stoppedServer)

        assertContains(
            problemOfFetch(),
            "project.yaml:4:17: Cannot download the catalog `com.example:company-catalog:1.0.0` from the " +
                    "repository $stoppedServer: ",
        )
    }

    @Test
    fun `a repository that is no URL is an error at the repository`() = runTestWithMdc {
        writeImport("1.0.0", "repo.example.com/maven")

        assertContains(problemOfFetch(), "project.yaml:4:17: Cannot download the catalog")
    }

    @Test
    fun `a file that is no catalog is an error that names the repository`() = runTestWithMdc {
        publish("1.0.0", "<html></html>")

        val _ = withRepository { url ->
            writeImport("1.0.0", url)
            assertContains(
                problemOfFetch(),
                "project.yaml:3:11: The file for `com.example:company-catalog:1.0.0` in the repository $url is not " +
                        "a version catalog",
            )
        }
    }

    @Test
    fun `credentials that cannot be read are the only error and send no request`() = runTestWithMdc {
        val requests = withRepository { url ->
            writeImport(
                "1.0.0",
                "{ url: '$url', credentials: { file: missing.properties, usernameKey: user, passwordKey: password } }",
            )
            assertContains(problemOfFetch(), "missing.properties` does not exist")
        }.requests

        assertEquals([], requests)
    }

    @Test
    fun `a repository gets the credentials that the project file names`() = runTestWithMdc {
        publish("1.0.0", "[versions]\nkotlin = \"2.3.10\"")
        (project / "login.properties").writeText("user=alice\npassword=secret")
        val onlyAlice = object : BasicAuthenticator("published catalogs") {
            override fun checkCredentials(username: String, password: String) =
                username == "alice" && password == "secret"
        }

        val _ = withRepository(onlyAlice) { url ->
            writeImport(
                "1.0.0",
                "{ url: '$url', credentials: { file: login.properties, usernameKey: user, passwordKey: password } }",
            )
            assertEquals("2.3.10", fetch().single().kotlinVersion())
        }
    }

    private suspend fun withRepository(
        authenticator: Authenticator? = null,
        block: suspend (url: String) -> Unit,
    ): RequestHistory = withFileServer(published, testReporter, authenticator, block = block)

    private fun publish(version: String, content: String, checksum: String = content.sha256String()) {
        val file = published / "com/example/company-catalog/$version/company-catalog-$version.toml"
        file.createParentDirectories().writeText(content)
        (file.parent / "${file.fileName}.sha256").writeText(checksum)
    }

    private fun writeImport(version: String, repository: String) {
        (project / "module.yaml").writeText("product: jvm/app")
        (project / "project.yaml").writeText(
            """
            catalogs:
              company:
                from: com.example:company-catalog:$version
                repository: $repository
            """.trimIndent()
        )
    }

    private suspend fun fetch(): List<VersionCatalog> = context(CollectingProblemReporter()) {
        checkNotNull(AmperProjectContext.create(rootDir = project, buildDir = null))
            .fetchPublishedReferences(resolutionSettings)
            .catalogs
    }

    private suspend fun problemOfFetch(): String {
        val problemReporter = CollectingProblemReporter()
        val _ = context(problemReporter) {
            val projectContext = checkNotNull(AmperProjectContext.create(rootDir = project, buildDir = null))
            assertFailsWith<UserReadableError> { projectContext.fetchPublishedReferences(resolutionSettings) }
        }
        return renderMessage(problemReporter.problems.single()).replace("$project/", "")
    }

    private fun VersionCatalog.kotlinVersion(): String = versions.getValue("company.versions.kotlin").toString()
}

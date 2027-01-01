package org.jetbrains.amper.cli.test.dependencies

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.walk
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse

private const val MAVEN_CENTRAL = "https://repo1.maven.org/maven2"
private val standardLibraryJar = Regex(".*/kotlin-stdlib-[0-9.]+\\.jar")

@Tag("cli-test-group-dependencies")
class StandardLibraryDownloadTest : CliTestBase() {

    private val sharedCache by lazy { (tempRoot / "shared-cache").createDirectories() }

    @Volatile
    private var isStandardLibraryRefused = false

    @Test
    fun `a first build stops without the standard library and passes once it can be downloaded`() = runSlowTest {
        withMavenCentralThatCanRefuseTheStandardLibrary { build ->
            isStandardLibraryRefused = true
            build(1).assertStopsWithoutTheStandardLibrary()

            isStandardLibraryRefused = false
            val _ = build(0)
        }
    }

    @Test
    fun `a build stops when the standard library is damaged in the cache and can't be downloaded`() = runSlowTest {
        withMavenCentralThatCanRefuseTheStandardLibrary { build ->
            val _ = build(0)
            val jar = sharedCache.walk().single { standardLibraryJar.matches(it.invariantSeparatorsPathString) }
            val content = jar.readBytes()
            val damages: List<() -> Unit> = [
                { jar.deleteExisting() },
                { jar.writeBytes(ByteArray(0)) },
                { jar.writeBytes(content.copyOf(content.size / 2)) },
            ]

            for (damage in damages) {
                damage()
                isStandardLibraryRefused = true
                build(1).assertStopsWithoutTheStandardLibrary()

                isStandardLibraryRefused = false
                val _ = build(0)
                assertContentEquals(content, jar.readBytes())
            }
        }
    }

    private fun AmperCliResult.assertStopsWithoutTheStandardLibrary() {
        assertStderrContains("Unable to download file kotlin-stdlib-")
        assertStderrContains("actual: 503")
        assertFalse("greeting.kt" in stderr, "No error may point at the code, but stderr was:\n$stderr")
    }

    private suspend fun withMavenCentralThatCanRefuseTheStandardLibrary(
        block: suspend (build: suspend (expectedExitCode: Int) -> AmperCliResult) -> Unit,
    ) {
        val certificate = LocalhostCertificate.create(tempRoot / "certificate")
        val server = HttpsServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 10)
        server.httpsConfigurator = HttpsConfigurator(certificate.serverContext)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        server.createContext("/") { it.use { exchange -> exchange.refuseOrRedirectToMavenCentral() } }
        server.start()
        try {
            val project = projectWithMavenCentral("https://127.0.0.1:${server.address.port}")
            block { expectedExitCode -> build(project, certificate.trustStore, expectedExitCode) }
        } finally {
            server.stop(0)
            executor.shutdown()
        }
    }

    private fun HttpExchange.refuseOrRedirectToMavenCentral() {
        if (isStandardLibraryRefused && standardLibraryJar.matches(requestURI.path) && requestMethod == "GET") {
            sendResponseHeaders(503, -1)
        } else {
            responseHeaders.add("Location", MAVEN_CENTRAL + requestURI.path)
            sendResponseHeaders(307, -1)
        }
    }

    private fun projectWithMavenCentral(url: String): Path {
        val project = newEmptyProjectDir(setupWrappers = true)
        (project / "module.yaml").writeText(
            """
            product: jvm/lib

            repositories:
              - id: mavenCentral
                url: $url
              - id: mavenGoogle
                url: $url
            """.trimIndent()
        )
        ((project / "src").createDirectories() / "greeting.kt").writeText("fun greeting() = Unit\n")
        return project
    }

    private suspend fun build(project: Path, trustStore: Path, expectedExitCode: Int): AmperCliResult = runCli(
        project,
        "task",
        ":new:compileJvm",
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = expectedExitCode == 0,
        amperJvmArgs = [
            "-Djavax.net.ssl.trustStore=\"$trustStore\"",
            mavenRepoLocalJvmArg(tempRoot / "empty-maven-local"),
        ],
        configureEnvironment = {
            put("KOTLIN_SHARED_CACHE_DIR", sharedCache.pathString)
            put("GRADLE_USER_HOME", (tempRoot / "empty-gradle-home").pathString)
            put("JAVA_HOME", System.getProperty("java.home"))
        },
    )
}

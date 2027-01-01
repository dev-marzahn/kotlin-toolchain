package org.jetbrains.amper.published.files

import com.sun.net.httpserver.BasicAuthenticator
import com.sun.net.httpserver.Filter
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.SimpleFileServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.MavenLocal
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.trust.FileToCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustDecision
import org.jetbrains.amper.published.files.PublishedFileResult.Refused
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.withFileServer
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class FetchPublishedFileTest(private val testReporter: TestReporter) {

    @TempDir
    lateinit var tempDir: Path

    private val published by lazy { (tempDir / "published").createDirectories().toRealPath() }
    private val userCacheRoot by lazy { AmperUserCacheRoot(tempDir / "cache") }

    @Test
    fun `the file of the given type is fetched`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")
        publish(catalog, "jar", "classes")

        val _ = withFileServer(published, testReporter) { url ->
            assertEquals("[versions]", fetchText(catalog, "toml", MavenRepository(url)))
            assertEquals("classes", fetchText(catalog, "jar", MavenRepository(url)))
        }
    }

    @Test
    fun `several files are fetched at the same time`() = runTestWithMdc {
        val names = ["first", "second"]
        names.forEach { publish(example(it), "toml", it) }

        withServerThatAnswersOnceAllAreRequested(names.size) { repository ->
            val contents = names.map { async { fetchText(example(it), "toml", repository) } }.awaitAll()
            assertEquals(names, contents)
        }
    }

    @Test
    fun `a fetched file needs no request the next time`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")
        val _ = withFileServer(published, testReporter) { url ->
            assertEquals("[versions]", fetchText(catalog, "toml", MavenRepository(url)))
        }

        val history = withFileServer(published, testReporter) { url ->
            assertEquals("[versions]", fetchText(catalog, "toml", MavenRepository(url)))
        }

        assertEquals([], history.requests)
    }

    @Test
    fun `a version that the repository does not have is told apart`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")
        val newer = catalog.copy(version = "2.0.0")

        val _ = withFileServer(published, testReporter) { url ->
            val repository = MavenRepository(url)
            val failure = assertIs<PublishedFileResult.NotInRepository>(fetch(newer, "toml", repository))
            assertEquals(newer, failure.coordinates)
            assertEquals(repository, failure.repository)
            assertEquals("The repository has no file company-catalog-2.0.0.toml", failure.reason)
        }
    }

    @Test
    fun `coordinates without a version or with a file type of their own are refused`() = runTestWithMdc {
        assertFailsWith<IllegalArgumentException> { fetch(catalog.copy(version = null), "toml", MavenLocal) }
        assertFailsWith<IllegalArgumentException> { fetch(catalog.copy(packagingType = "jar"), "toml", MavenLocal) }
    }

    @Test
    fun `coordinates that cannot be a path are in no repository`() = runTestWithMdc {
        val history = withFileServer(published, testReporter) { url ->
            val result = fetch(catalog.copy(version = "1.0 beta"), "toml", MavenRepository(url))
            assertContains(assertIs<PublishedFileResult.NotInRepository>(result).reason, "1.0 beta")
        }

        assertEquals([], history.requests)
    }

    @Test
    fun `a repository that does not answer is told apart`() = runTestWithMdc {
        lateinit var stoppedServer: MavenRepository
        val _ = withFileServer(published, testReporter) { url -> stoppedServer = MavenRepository(url) }

        val failure = assertIs<PublishedFileResult.RepositoryUnavailable>(fetch(catalog, "toml", stoppedServer))

        assertEquals(catalog, failure.coordinates)
        assertEquals(stoppedServer, failure.repository)
    }

    @Test
    fun `a file that does not match its checksum is told apart and not kept`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]", checksum = "[libraries]".sha256String())

        val _ = withFileServer(published, testReporter) { url ->
            val repository = MavenRepository(url)
            repeat(2) {
                val failure = assertIs<PublishedFileResult.ChecksumNotConfirmed>(fetch(catalog, "toml", repository))
                assertEquals(catalog, failure.coordinates)
                assertEquals(repository, failure.repository)
            }
        }
    }

    @Test
    fun `a file without a checksum is not taken for a missing version`() = runTestWithMdc {
        publishWithoutChecksum(catalog, "toml", "[versions]")

        val _ = withFileServer(published, testReporter) { url ->
            val result = fetch(catalog, "toml", MavenRepository(url))
            assertContains(assertIs<PublishedFileResult.ChecksumNotConfirmed>(result).reason, "checksums")
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [404, 405, 503])
    fun `a file without a checksum is found when the repository refuses HEAD`(status: Int) = runTestWithMdc {
        publishWithoutChecksum(catalog, "toml", "[versions]")

        withServer(answering(status) { it.requestMethod == "HEAD" }) { repository ->
            val result = fetch(catalog, "toml", repository)
            assertContains(assertIs<PublishedFileResult.ChecksumNotConfirmed>(result).reason, "checksums")
        }
    }

    @Test
    fun `a file that the repository fails to serve is not taken for a missing version`() = runTestWithMdc {
        withServer(answering(503) { it.requestURI.path.endsWith(".toml") }) { repository ->
            val result = fetch(catalog, "toml", repository)
            assertContains(assertIs<PublishedFileResult.RepositoryUnavailable>(result).reason, "503")
        }
    }

    @Test
    fun `a repository with credentials gets them`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")
        val onlyAlice = object : BasicAuthenticator("published files") {
            override fun checkCredentials(username: String, password: String) =
                username == "alice" && password == "secret"
        }

        val _ = withFileServer(published, testReporter, onlyAlice) { url ->
            val refused = fetch(catalog, "toml", MavenRepository(url, "alice", "wrong"))
            assertContains(assertIs<PublishedFileResult.RepositoryUnavailable>(refused).reason, "401")

            assertEquals("[versions]", fetchText(catalog, "toml", MavenRepository(url, "alice", "secret")))
        }
    }

    @Test
    fun `the local Maven repository is read without checksums`() = runTestWithMdc {
        val file = localMavenRepository / catalog.pathOf("toml")
        file.createParentDirectories().writeText("[versions]")

        assertEquals(PublishedFileResult.Fetched(file), fetch(catalog, "toml", MavenLocal))
        val absent = assertIs<PublishedFileResult.NotInRepository>(fetch(example("absent"), "toml", MavenLocal))
        assertEquals("The repository has no file absent-1.0.0.toml", absent.reason)
    }

    @Test
    fun `a refused file is told apart, also once it is in the cache`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")

        val _ = withFileServer(published, testReporter) { url ->
            val repository = MavenRepository(url)
            assertEquals(Refused(catalog, repository, "$url refused"), fetch(catalog, "toml", repository, OnlySigned))

            val cachedFile = assertIs<PublishedFileResult.Fetched>(fetch(catalog, "toml", repository)).path
            assertEquals(
                Refused(catalog, repository, "$url refused (refused file: $cachedFile)"),
                fetch(catalog, "toml", repository, OnlySigned),
            )
        }
    }

    @Test
    fun `a refused file of the local Maven repository is told apart`() = runTestWithMdc {
        val unsigned = example("unsigned")
        val file = localMavenRepository / unsigned.pathOf("toml")
        file.createParentDirectories().writeText("[versions]")

        assertEquals(
            Refused(unsigned, MavenLocal, "mavenLocal refused (refused file: $file)"),
            fetch(unsigned, "toml", MavenLocal, OnlySigned),
        )
    }

    @Test
    fun `a signature that the repository fails to serve is not taken for a refused file`() = runTestWithMdc {
        publish(catalog, "toml", "[versions]")

        withServer(answering(503) { it.requestURI.path.endsWith(".asc") }) { repository ->
            val result = fetch(catalog, "toml", repository, OnlySigned)
            assertContains(assertIs<PublishedFileResult.RepositoryUnavailable>(result).reason, "503")
        }
    }

    private object OnlySigned : TrustCheck {
        override val keysFingerprint = "only signed"
        override fun checksGroup(groupId: String) = groupId == "com.example"
        override suspend fun check(file: FileToCheck) =
            if (file.armoredSignature != null) TrustDecision.Trusted
            else TrustDecision.Refused("${file.repository} refused")
    }

    private suspend fun fetch(
        coordinates: MavenCoordinates,
        extension: String,
        repository: Repository,
        trustCheck: TrustCheck? = null,
    ) = fetchPublishedFile(coordinates, extension, repository, userCacheRoot, trustCheck)

    private suspend fun fetchText(coordinates: MavenCoordinates, extension: String, repository: Repository) =
        assertIs<PublishedFileResult.Fetched>(fetch(coordinates, extension, repository)).path.readText()

    private fun publish(
        coordinates: MavenCoordinates,
        extension: String,
        content: String,
        checksum: String = content.sha256String(),
    ) {
        publishWithoutChecksum(coordinates, extension, content)
        (published / coordinates.pathOf("$extension.sha256")).writeText(checksum)
    }

    private fun publishWithoutChecksum(coordinates: MavenCoordinates, extension: String, content: String) {
        val file = published / coordinates.pathOf(extension)
        file.createParentDirectories().writeText(content)
    }

    private fun answering(status: Int, isRefused: (HttpExchange) -> Boolean) = object : Filter() {
        override fun description() = "answers some requests with $status"

        override fun doFilter(exchange: HttpExchange, chain: Chain) {
            if (isRefused(exchange)) {
                exchange.use { it.sendResponseHeaders(status, -1) }
            } else {
                chain.doFilter(exchange)
            }
        }
    }

    private suspend fun withServerThatAnswersOnceAllAreRequested(
        fileCount: Int,
        block: suspend (MavenRepository) -> Unit,
    ) {
        val pendingFiles = CountDownLatch(fileCount)
        val waitForAllFiles = Filter.beforeHandler("waits until all files are requested") { exchange ->
            if (exchange.requestMethod == "GET" && exchange.requestURI.path.endsWith(".toml")) {
                pendingFiles.countDown()
                check(pendingFiles.await(10, TimeUnit.SECONDS)) { "The files are requested one after the other" }
            }
        }
        withServer(waitForAllFiles, block)
    }

    private suspend fun withServer(filter: Filter, block: suspend (MavenRepository) -> Unit) {
        Executors.newCachedThreadPool().use { threads ->
            val address = InetSocketAddress(InetAddress.getLoopbackAddress(), 0)
            val files = SimpleFileServer.createFileHandler(published)
            val server = HttpServer.create(address, 0, "/", files, filter)
            server.executor = threads
            server.start()
            try {
                block(MavenRepository("http://127.0.0.1:${server.address.port}"))
            } finally {
                server.stop(0)
            }
        }
    }

    companion object {
        private val catalog = example("company-catalog")

        private lateinit var localMavenRepository: Path

        @BeforeAll
        @JvmStatic
        fun useEmptyLocalMavenRepository(@TempDir emptyFolder: Path) {
            localMavenRepository = emptyFolder
            System.setProperty("maven.repo.local", emptyFolder.toString())
        }

        private fun example(name: String) = MavenCoordinates("com.example", name, "1.0.0")

        private fun MavenCoordinates.pathOf(extension: String) =
            "com/example/$artifactId/$version/$artifactId-$version.$extension"
    }
}

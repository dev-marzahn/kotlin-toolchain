package org.jetbrains.amper.dependency.resolution

import com.sun.net.httpserver.HttpExchange
import org.jetbrains.amper.dependency.resolution.diagnostics.DependencyResolutionDiagnostics.UnreadableArchive
import org.jetbrains.amper.dependency.resolution.diagnostics.Severity
import org.jetbrains.amper.dependency.resolution.diagnostics.UnableToDownloadFile
import org.jetbrains.amper.dependency.resolution.diagnostics.detailedMessage
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.test.dr.toMavenCoordinates
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

private const val DROPPED_CONNECTION = 0
private const val LIBRARY = "org.example:lib:1.0"
private const val LIBRARY_PATH = "org/example/lib/1.0/lib-1.0"
private const val JAR_PATH = "$LIBRARY_PATH.jar"
private const val POM_PATH = "$LIBRARY_PATH.pom"

class FailedDownloadTest : BaseDRTest() {

    @TempDir
    lateinit var tempDir: Path

    private val mavenLocal by lazy { tempDir / "maven-local" }
    private val archive = archiveWithOneEntry()
    private val pom = """
        <project>
          <modelVersion>4.0.0</modelVersion>
          <groupId>org.example</groupId>
          <artifactId>lib</artifactId>
          <version>1.0</version>
        </project>
    """.trimIndent().toByteArray()

    @ParameterizedTest
    @CsvSource("503, 3", "$DROPPED_CONNECTION, 6")
    fun `a file is downloaded when the repository fails only at first`(failure: Int, failures: Int) = runTestWithMdc {
        val jarRequests = AtomicInteger()
        val jarStatus = { if (jarRequests.incrementAndGet() > failures) 200 else failure }
        withRepository({ it.serveLibrary(jarStatus) }) { repository ->
            assertResolvesArchive(resolve([repository]))
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [404, 503])
    fun `a file that could not be downloaded is downloaded by the next resolution`(status: Int) = runTestWithMdc {
        var jarStatus = status
        withRepository({ it.serveLibrary { jarStatus } }) { repository ->
            val message = assertTheOnlyNonInfoMessage<UnableToDownloadFile>(resolve([repository]), Severity.ERROR)
            assertEquals("lib-1.0.jar", message.fileName)
            assertContains(message.detailedMessage, repository.url)

            jarStatus = 200
            assertResolvesArchive(resolve([repository]))
        }
    }

    @Test
    fun `a library that the repository lacked is resolved by the next resolution`() = runTestWithMdc {
        var isPublished = false
        withRepository({ if (isPublished) it.serveLibrary { 200 } else it.sendResponseHeaders(404, -1) }) { repository ->
            assertEquals(Severity.ERROR, resolve([repository]).children.single().messages.maxOf { it.severity })

            isPublished = true
            assertResolvesArchive(resolve([repository]))
        }
    }

    @ParameterizedTest
    @CsvSource("jar, 0", "jar, 40", "klib, 0", "klib, 40", "aar, 40")
    fun `an archive in the local Maven repository that is empty or cut short is an error until it is replaced`(
        extension: String,
        size: Int,
    ) = runTestWithMdc {
        installInMavenLocal(archive.copyOf(size), extension)
        val message = assertTheOnlyNonInfoMessage(resolve([MavenLocal], "$LIBRARY@$extension"), UnreadableArchive)
        assertContains(message.message, LIBRARY)
        assertContains(message.message, (mavenLocal / "$LIBRARY_PATH.$extension").toString())

        installInMavenLocal(archive, extension)
        assertResolvesArchive(resolve([MavenLocal], "$LIBRARY@$extension"))
    }

    @Test
    fun `an archive that was replaced is no error when the same graph downloads its sources`() = runTestWithMdc {
        val graph = graphOf([MavenLocal], LIBRARY)
        installInMavenLocal(ByteArray(0), "jar")
        Resolver().buildGraph(graph, ResolutionLevel.NETWORK)
        Resolver().downloadDependencies(graph)
        val _ = assertTheOnlyNonInfoMessage(graph, UnreadableArchive)

        installInMavenLocal(archive, "jar")
        Resolver().downloadDependencies(graph, downloadSources = true)
        graph.verifyMessages()
    }

    private fun installInMavenLocal(archive: ByteArray, extension: String) {
        (mavenLocal / POM_PATH).createParentDirectories().writeBytes(pom)
        (mavenLocal / "$LIBRARY_PATH.$extension").writeBytes(archive)
    }

    private fun HttpExchange.serveLibrary(jarStatus: () -> Int) {
        val path = requestURI.path.removePrefix("/")
        val content = publishedFile(path)
        when {
            content == null -> sendResponseHeaders(404, -1)
            requestMethod == "HEAD" -> sendResponseHeaders(200, -1)
            else -> respond(status = if (path == JAR_PATH) jarStatus() else 200, content)
        }
    }

    private fun publishedFile(path: String): ByteArray? = when (path) {
        POM_PATH -> pom
        "$POM_PATH.sha1" -> pom.sha1().toByteArray()
        JAR_PATH -> archive
        "$JAR_PATH.sha1" -> archive.sha1().toByteArray()
        else -> null
    }

    private fun HttpExchange.respond(status: Int, content: ByteArray) {
        when (status) {
            DROPPED_CONNECTION -> close()
            200 -> {
                sendResponseHeaders(status, content.size.toLong())
                responseBody.write(content)
            }
            else -> sendResponseHeaders(status, -1)
        }
    }

    private suspend fun resolve(repositories: List<Repository>, library: String = LIBRARY): DependencyNode =
        Resolver().resolveDependencies(graphOf(repositories, library), ResolutionLevel.NETWORK).root

    private fun graphOf(repositories: List<Repository>, library: String): RootDependencyNodeWithContext {
        val context = Context {
            this.repositories = repositories
            cache = {
                getDefaultFileCacheBuilder(tempDir / "cache")()
                readOnlyExternalRepositories = []
                mavenLocalRepository = MavenLocalRepository(mavenLocal.createDirectories())
            }
            incrementalCache = IncrementalCache(stateRoot = tempDir / "incremental.state", codeVersion = "1")
        }
        return RootDependencyNodeWithContext(
            templateContext = context,
            rootCacheEntryKey = RootCacheEntryKey.FromChildren,
            children = [context.toMavenDependencyNode(library.toMavenCoordinates(), false)],
        )
    }

    private fun assertResolvesArchive(graph: DependencyNode) {
        graph.verifyMessages()
        assertContentEquals(archive, graph.dependencyPaths().single().readBytes())
    }
}

private fun archiveWithOneEntry(): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { archive ->
        archive.putNextEntry(ZipEntry("lib.txt"))
        archive.write("lib".toByteArray())
        archive.closeEntry()
    }
    return bytes.toByteArray()
}

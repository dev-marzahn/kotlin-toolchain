package org.jetbrains.amper.tasks.ios

import com.jetbrains.cidr.xcode.plist.Plist
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.HttpServerExtension
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.toPath
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class XcodeLibraryTest {
    @RegisterExtension
    private val server = HttpServerExtension(wwwRoot)

    @TempDir
    private lateinit var cacheDir: Path

    private val servedFile = wwwRoot / "library.jar"
    private val address get() = "${server.wwwRootUrl}/library.jar"

    @Test
    fun `the pinned checksum is that of the library the toolchain is compiled against`() {
        val compiledAgainst = Plist::class.java.protectionDomain.codeSource.location.toURI().toPath()

        assertEquals(compiledAgainst.sha256String(), pinnedXcodeLibrary.sha256)
    }

    @Test
    fun `the library is downloaded once`() = runTestWithMdc {
        servedFile.writeText("library")
        val library = XcodeLibrary(address, sha256 = "library".sha256String())

        val first = library.fetch()
        val second = library.fetch()

        assertEquals("library", first.readText())
        assertEquals(first, second)
        assertEquals(listOf(servedFile), server.requestedFiles)
    }

    @Test
    fun `a file with another checksum is refused and downloaded again the next time`() = runTestWithMdc {
        val library = XcodeLibrary(address, sha256 = "library".sha256String())
        servedFile.writeText("something else")

        val error = assertFailsWith<UserReadableError> { library.fetch() }
        servedFile.writeText("library")

        assertContains(error.message, address)
        assertContains(error.message, "something else".sha256String())
        assertEquals("library", library.fetch().readText())
    }

    @Test
    fun `a failed download names the address and the server's answer`() = runTestWithMdc {
        val library = XcodeLibrary("$address.missing", sha256 = "library".sha256String())

        val error = assertFailsWith<UserReadableError> { library.fetch() }

        assertContains(error.message, "$address.missing")
        assertContains(error.message, "The server answered with HTTP status 404")
    }

    private suspend fun XcodeLibrary.fetch(): Path = with(NoopEventSink) { fetch(AmperUserCacheRoot(cacheDir)) }

    companion object {
        @TempDir
        private lateinit var tempDir: Path

        private val wwwRoot by lazy { (tempDir / "www").createDirectories() }
    }
}

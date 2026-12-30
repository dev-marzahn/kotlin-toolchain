import org.jetbrains.amper.stdlib.hashing.sha256String
import org.jetbrains.amper.wrapper.AmperWrapperData
import org.jetbrains.amper.wrapper.GitHubRelease
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReleaseScriptsTest {

    @TempDir
    private lateinit var archives: Path

    @TempDir
    private lateinit var scripts: Path

    @Test
    fun `the scripts pin the checksum of each system's archive`() {
        addArchive("kotlin-cli-100.0.0+5.abc1234-macos-aarch64.tgz", content = "for the Mac")
        addArchive("kotlin-cli-100.0.0+5.abc1234-linux-x64.tgz", content = "for Linux")
        addArchive("kotlin-cli-100.0.0+5.abc1234-jvm.tgz", content = "for the JVM")

        writeReleaseScripts(scripts, archives, version = "100.0.0+5.abc1234", tag = "canary")

        val pinned = AmperWrapperData.parse(scripts / "kotlin")
        assertEquals("for the JVM".sha256String(), pinned.sha256)
        assertEquals(
            GitHubRelease(
                tag = "canary",
                macosAarch64Sha256 = "for the Mac".sha256String(),
                linuxX64Sha256 = "for Linux".sha256String(),
            ),
            pinned.release,
        )
    }

    @Test
    fun `a missing archive is named`() {
        addArchive("kotlin-cli-100.0.0-macos-aarch64.tgz", content = "for the Mac")
        addArchive("kotlin-cli-100.0.0-jvm.tgz", content = "for the JVM")

        val failure = assertFailsWith<IllegalStateException> {
            writeReleaseScripts(scripts, archives, version = "100.0.0", tag = "v100.0.0")
        }

        assertContains(failure.message.orEmpty(), "kotlin-cli-100.0.0-linux-x64.tgz")
    }

    @Test
    fun `a version is made without Mac executables only on request`() {
        addArchive("kotlin-cli-100.0.0-linux-x64.tgz", content = "for Linux")
        addArchive("kotlin-cli-100.0.0-jvm.tgz", content = "for the JVM")

        val failure = assertFailsWith<IllegalStateException> {
            writeReleaseScripts(scripts, archives, version = "100.0.0", tag = "canary")
        }
        assertContains(failure.message.orEmpty(), "kotlin-cli-100.0.0-macos-aarch64.tgz")

        writeReleaseScripts(scripts, archives, version = "100.0.0", tag = "canary", withoutMacosExecutables = true)
        assertEquals(
            GitHubRelease(tag = "canary", macosAarch64Sha256 = null, linuxX64Sha256 = "for Linux".sha256String()),
            AmperWrapperData.parse(scripts / "kotlin").release,
        )
    }

    @Test
    fun `Mac executables that a version is said not to have are not left out silently`() {
        listOf("macos-aarch64", "linux-x64", "jvm").forEach { system ->
            addArchive("kotlin-cli-100.0.0-$system.tgz", content = system)
        }

        val failure = assertFailsWith<IllegalStateException> {
            writeReleaseScripts(scripts, archives, version = "100.0.0", tag = "canary", withoutMacosExecutables = true)
        }

        assertContains(failure.message.orEmpty(), "kotlin-cli-100.0.0-macos-aarch64.tgz")
    }

    @Test
    fun `a tag that a global script could not read is refused`() {
        listOf("macos-aarch64", "linux-x64", "jvm").forEach { system ->
            addArchive("kotlin-cli-100.0.0+5.abc1234-$system.tgz", content = system)
        }

        assertFailsWith<IllegalArgumentException> {
            writeReleaseScripts(scripts, archives, version = "100.0.0+5.abc1234", tag = "v100.0.0+5.abc1234")
        }
    }

    private fun addArchive(name: String, content: String) {
        (archives / name).writeText(content)
    }
}

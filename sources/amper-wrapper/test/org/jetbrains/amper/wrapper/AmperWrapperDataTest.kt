package org.jetbrains.amper.wrapper

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AmperWrapperDataTest {

    @TempDir
    private lateinit var folder: Path

    @Test
    fun `both scripts tell which release they pin`() {
        assertPinsSurviveGeneration(
            GitHubRelease(tag = "canary", macosAarch64Sha256 = "a".repeat(64), linuxX64Sha256 = "b".repeat(64))
        )
    }

    @Test
    fun `scripts for a Maven repository pin no release`() {
        assertPinsSurviveGeneration(release = null)
    }

    @Test
    fun `a script with a release tag but no checksum for a system is refused`() {
        val script = folder / "kotlin"
        script.writeText("kotlin_cli_version=100.0.0\nkotlin_cli_sha256=abc\nkotlin_cli_release_tag=v100.0.0\n")

        val failure = assertFailsWith<IllegalStateException> { AmperWrapperData.parse(script) }

        assertContains(failure.message.orEmpty(), "Missing kotlin_cli_macos_aarch64_sha256")
    }

    private fun assertPinsSurviveGeneration(release: GitHubRelease?) {
        AmperWrappers.generate(
            targetDir = folder,
            amperVersion = "100.0.0+5.abc1234",
            amperDistTgzSha256 = "c".repeat(64),
            release = release,
        )
        listOf("kotlin", "kotlin.bat").map { AmperWrapperData.parse(folder / it) }.forEach { script ->
            assertEquals("100.0.0+5.abc1234", script.version)
            assertEquals("c".repeat(64), script.sha256)
            assertEquals(release, script.release)
        }
    }
}

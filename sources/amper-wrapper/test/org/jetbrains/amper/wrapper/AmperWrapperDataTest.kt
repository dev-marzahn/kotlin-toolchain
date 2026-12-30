package org.jetbrains.amper.wrapper

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readLines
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
    fun `both scripts tell that a version has no executables for the Mac`() {
        assertPinsSurviveGeneration(
            GitHubRelease(tag = "canary", macosAarch64Sha256 = null, linuxX64Sha256 = "b".repeat(64))
        )
    }

    @Test
    fun `the pins of a release keep the order and form that tools update them in`() {
        val tag = "v100.0.0"
        val release = GitHubRelease(tag, macosAarch64Sha256 = "a".repeat(64), linuxX64Sha256 = "b".repeat(64))
        AmperWrappers.generate(folder, amperVersion = "100.0.0", amperDistTgzSha256 = "c".repeat(64), release = release)

        mapOf("kotlin" to "", "kotlin.bat" to "set ").forEach { [script, assignment] ->
            val lines = (folder / script).readLines()
            val pinsOfArchives = listOf(
                "${assignment}kotlin_cli_sha256=${"c".repeat(64)}",
                "${assignment}kotlin_cli_release_tag=$tag",
                "${assignment}kotlin_cli_macos_aarch64_sha256=${"a".repeat(64)}",
                "${assignment}kotlin_cli_linux_x64_sha256=${"b".repeat(64)}",
            )
            val firstPin = lines.indexOf(pinsOfArchives.first())
            assertEquals(pinsOfArchives, lines.drop(firstPin).take(pinsOfArchives.size))
            assertContains(lines.take(firstPin), "${assignment}kotlin_cli_version=100.0.0")
        }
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

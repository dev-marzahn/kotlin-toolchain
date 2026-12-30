package org.jetbrains.amper.wrapper

import com.sun.net.httpserver.SimpleFileServer
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@DisabledOnOs(OS.WINDOWS, disabledReason = "the kotlin script needs a POSIX shell")
class ReleaseScriptTest {

    @TempDir
    private lateinit var tempDir: Path

    private val releases by lazy { (tempDir / "releases").createDirectory() }

    private val server by lazy {
        val anyLocalPort = InetSocketAddress(InetAddress.getLoopbackAddress(), 0)
        SimpleFileServer.createFileServer(anyLocalPort, releases.toRealPath(), SimpleFileServer.OutputLevel.NONE)
    }

    @BeforeEach
    fun startServer() {
        server.start()
    }

    @AfterEach
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun `each system runs the archive made for it`() {
        val release = publish(version = "100.0.0", tag = "v100.0.0")
        val project = projectPinning(release)

        val archiveBySystem = mapOf(
            "Darwin arm64" to "macos-aarch64",
            "Linux x86_64" to "linux-x64",
            "Darwin x86_64" to "jvm",
            "Linux aarch64" to "jvm",
        )
        archiveBySystem.forEach { [system, archive] ->
            assertRan(release, archive, project.runScript(system))
        }
    }

    @Test
    fun `an archive with another checksum is refused`() {
        val release = publish(version = "100.0.0", tag = "v100.0.0")
        val project = projectPinning(release)
        val archive = release.archive("macos-aarch64")
        val expectedChecksum = archive.sha256String()
        archive.writeText("something else")

        val run = project.runScript(system = "Darwin arm64")

        assertEquals(1, run.exitCode)
        assertContains(run.output, "kotlin-cli-100.0.0-macos-aarch64.tgz")
        assertContains(run.output, "expected checksum $expectedChecksum but got ${archive.sha256String()}")
    }

    @Test
    fun `a replaced canary is named, with the way to update`() {
        val release = publish(version = "100.0.0+5.abc1234", tag = "canary")
        val project = projectPinning(release)
        release.archive("linux-x64").deleteExisting()

        val run = project.runScript(system = "Linux x86_64")

        assertEquals(1, run.exitCode)
        assertContains(run.output, "Kotlin Toolchain distribution v100.0.0+5.abc1234 is not available")
        assertContains(run.output, "To update, replace the scripts kotlin and kotlin.bat")
    }

    @Test
    fun `a server that can't be reached is not taken for a missing version`() {
        val project = projectPinning(publish(version = "100.0.0", tag = "v100.0.0"))

        val run = project.runScript(system = "Linux x86_64", downloadRoot = "http://127.0.0.1:1")

        assertEquals(1, run.exitCode)
        assertContains(run.output, "ERROR: Could not download Kotlin Toolchain distribution v100.0.0")
    }

    @Test
    fun `two projects run their own versions at the same time`() {
        val release = publish(version = "100.0.0", tag = "v100.0.0")
        val canary = publish(version = "100.0.0+5.abc1234", tag = "canary")

        val releaseRun = projectPinning(release).startScript(system = "Linux x86_64")
        val canaryRun = projectPinning(canary).startScript(system = "Linux x86_64")

        assertRan(release, "linux-x64", releaseRun.await())
        assertRan(canary, "linux-x64", canaryRun.await())
    }

    @Test
    fun `a canary and a nightly of one version stay installed side by side`() {
        val canary = publish(version = "100.0.0+5.abc1234", tag = "canary")
        val nightly = publish(version = "100.0.0+5.abc1234", tag = "nightly")
        val canaryProject = projectPinning(canary)
        val nightlyProject = projectPinning(nightly)
        assertRan(canary, "linux-x64", canaryProject.runScript(system = "Linux x86_64"))
        assertRan(nightly, "linux-x64", nightlyProject.runScript(system = "Linux x86_64"))

        canary.archive("linux-x64").deleteExisting()

        assertRan(canary, "linux-x64", canaryProject.runScript(system = "Linux x86_64"))
    }

    @Test
    fun `a global script runs the release that the project's script pins`() {
        val globalInstallation = projectPinning(publish(version = "100.1.0", tag = "v100.1.0"))
        val release = publish(version = "100.0.0", tag = "v100.0.0")
        val project = projectPinning(release)
        (project / "project.yaml").writeText("modules: []")

        val run = project.runScript(system = "Darwin arm64", script = globalInstallation / "kotlin")

        assertRan(release, "macos-aarch64", run)
    }

    @Test
    fun `the CLI is told which script pins the version that runs`() {
        val globalInstallation = projectPinning(publish(version = "100.1.0", tag = "v100.1.0"))
        val project = projectPinning(publish(version = "100.0.0", tag = "v100.0.0"))
        (project / "project.yaml").writeText("modules: []")
        val outsideAnyProject = (tempDir / "outside").createDirectory()

        val runInProject = project.runScript(system = "Darwin arm64", script = globalInstallation / "kotlin")
        val runOutside = outsideAnyProject.runScript(system = "Darwin arm64", script = globalInstallation / "kotlin")

        assertEquals("100.0.0", AmperWrapperData.parse(runInProject.pinningScript).version)
        assertEquals("100.1.0", AmperWrapperData.parse(runOutside.pinningScript).version)
    }

    @Test
    fun `a script that lacks the checksum of an archive says so`() {
        val project = projectPinning(publish(version = "100.0.0", tag = "v100.0.0"))
        val script = project / "kotlin"
        script.writeText(script.readText().replace(Regex("(?m)^kotlin_cli_linux_x64_sha256=.*"), "kotlin_cli_linux_x64_sha256="))

        val run = project.runScript(system = "Linux x86_64")

        assertEquals(1, run.exitCode)
        assertContains(run.output, "no checksum for the linux-x64 archive")
    }

    @Test
    fun `a version of JetBrains is refused unless a download root is set`() {
        val globalInstallation = projectPinning(publish(version = "100.1.0", tag = "v100.1.0"))
        val project = (tempDir / "project of JetBrains").createDirectory()
        AmperWrappers.generate(project, amperVersion = "0.15.0", amperDistTgzSha256 = "a".repeat(64))
        (project / "project.yaml").writeText("modules: []")

        val run = project.runScript(system = "Darwin arm64", script = globalInstallation / "kotlin", downloadRoot = "")

        assertEquals(1, run.exitCode)
        assertContains(run.output, "Kotlin Toolchain v0.15.0 is not a release of this fork")
    }

    private class PublishedRelease(val version: String, val tag: String, private val folder: Path) {
        fun archive(system: String): Path = folder / "kotlin-cli-$version-$system.tgz"
    }

    private fun publish(version: String, tag: String): PublishedRelease {
        val release = PublishedRelease(version, tag, folder = (releases / tag).createDirectory())
        listOf("macos-aarch64", "linux-x64", "jvm").forEach { system ->
            val distribution = tempDir / "distributions" / tag / system
            val launcher = (distribution / "bin").createDirectories() / "launcher.sh"
            launcher.writeText("echo \"\$KOTLIN_CLI_PINNING_SCRIPT\"\necho \"$tag $version $system \$*\"")
            val archive = release.archive(system).pathString
            val tar = ProcessBuilder("tar", "-czf", archive, "-C", distribution.pathString, "bin").inheritIO().start()
            assertEquals(0, tar.waitFor())
        }
        return release
    }

    private fun projectPinning(release: PublishedRelease): Path {
        val project = (tempDir / "project pinning ${release.tag}").createDirectory()
        AmperWrappers.generate(
            targetDir = project,
            amperVersion = release.version,
            amperDistTgzSha256 = release.archive("jvm").sha256String(),
            release = GitHubRelease(
                tag = release.tag,
                macosAarch64Sha256 = release.archive("macos-aarch64").sha256String(),
                linuxX64Sha256 = release.archive("linux-x64").sha256String(),
            ),
        )
        return project
    }

    private class ScriptRun(val exitCode: Int, val output: String) {
        val pinningScript: Path get() = Path(output.lines().dropLast(1).last())
    }

    private fun assertRan(release: PublishedRelease, system: String, run: ScriptRun) {
        assertEquals(0, run.exitCode, run.output)
        assertEquals("${release.tag} ${release.version} $system build", run.output.lines().last())
    }

    private fun Path.runScript(
        system: String,
        script: Path = this / "kotlin",
        downloadRoot: String = "http://127.0.0.1:${server.address.port}",
    ): ScriptRun = startScript(system, script, downloadRoot).await()

    private fun Path.startScript(
        system: String,
        script: Path = this / "kotlin",
        downloadRoot: String = "http://127.0.0.1:${server.address.port}",
    ): Process {
        val processBuilder = ProcessBuilder(script.pathString, "build").directory(toFile()).redirectErrorStream(true)
        processBuilder.environment() += mapOf(
            "KOTLIN_CLI_DOWNLOAD_ROOT" to downloadRoot,
            "KOTLIN_CLI_BOOTSTRAP_CACHE_DIR" to (tempDir / "cache").pathString,
            "PATH" to folderWithUnameOf(system).pathString + File.pathSeparator + System.getenv("PATH"),
        )
        return processBuilder.start()
    }

    private fun Process.await(): ScriptRun {
        val output = inputStream.bufferedReader().readText().trim()
        return ScriptRun(waitFor(), output)
    }

    private fun folderWithUnameOf(system: String): Path {
        val folder = (tempDir / "uname of $system").createDirectories()
        val [kernel, machine] = system.split(" ")
        val uname = folder / "uname"
        uname.writeText("#!/bin/sh\ncase \"\$1\" in -m) echo $machine ;; *) echo $kernel ;; esac\n")
        uname.toFile().setExecutable(true)
        return folder
    }
}

package org.jetbrains.amper.cli.commands

import com.sun.net.httpserver.HttpServer
import org.jetbrains.amper.cli.cliCommand
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.test.server.ForkReleaseServer
import org.jetbrains.amper.test.server.PublishedRelease
import org.jetbrains.amper.wrapper.AmperWrappers
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@EnabledOnOs(OS.MAC, OS.LINUX)
class UpdateToForkReleaseTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var releases: ForkReleaseServer

    private val project by lazy {
        (tempDir / "project").createDirectory().also { (it / "project.yaml").writeText("modules: []") }
    }

    @BeforeEach
    fun startServer() {
        releases = ForkReleaseServer(tempDir)
    }

    @AfterEach
    fun stopServer() {
        releases.close()
    }

    @Test
    fun `update moves a project to the newest stable release`() = runTestWithMdc {
        releases.publish("100.0.0").copyScriptsTo(project)
        releases.publish("100.1.0+7.abc1234", tag = "nightly")
        val newest = releases.publishNewestStable("100.1.0")

        val run = update()

        assertUpdated(newest, run)
    }

    @Test
    fun `update says so when the project already has the newest release`() = runTestWithMdc {
        releases.publishNewestStable("100.1.0").copyScriptsTo(project)

        val run = update()

        assertEquals(0, run.exitCode.value, run.stdoutAndStderr)
        assertContains(run.stdoutAndStderr, "already in version 100.1.0, nothing to update")
    }

    @Test
    fun `update moves a project to the release it is told`() = runTestWithMdc {
        releases.publishNewestStable("100.1.0").copyScriptsTo(project)
        val older = releases.publish("100.0.0")

        val run = update("--target-version", "100.0.0")

        assertUpdated(older, run)
    }

    @ParameterizedTest
    @ValueSource(strings = ["100.9.0", "x/../nightly"])
    fun `a version that the download address lacks is named and changes nothing`(version: String) = runTestWithMdc {
        releases.publish("100.1.0+7.abc1234", tag = "nightly")
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }

        val run = update("--target-version", version)

        assertRefused(current, run, "${releases.url}, set by KOTLIN_CLI_DOWNLOAD_ROOT, does not have version $version")
    }

    @Test
    fun `a download address may end with a slash`() = runTestWithMdc {
        releases.publish("100.0.0").copyScriptsTo(project)
        val newest = releases.publishNewestStable("100.1.0")

        val run = update("--repository", "${releases.url}/")

        assertUpdated(newest, run)
    }

    @Test
    fun `an option that is not a web address is refused`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }

        val run = update("--repository", "file:///releases")

        assertRefused(current, run, "invalid value for --repository")
    }

    @Test
    fun `a variable that is not a web address is refused`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }

        val run = update(downloadRoot = "mirror/releases")

        assertRefused(current, run, "ERROR: KOTLIN_CLI_DOWNLOAD_ROOT")
    }

    @Test
    fun `update --dev moves a project to the nightly and says that the next one replaces it`() = runTestWithMdc {
        releases.publishNewestStable("100.0.0").copyScriptsTo(project)
        val nightly = releases.publish("100.0.0+7.abc1234", tag = "nightly")

        val run = update("--dev")

        assertUpdated(nightly, run)
        assertContains(run.stdoutAndStderr, "The next nightly replaces it")
    }

    @Test
    fun `update --dev moves a project from one nightly to the next`() = runTestWithMdc {
        releases.publish("100.0.0").copyScriptsTo(project)
        assertUpdated(releases.publish("100.0.0+7.abc1234", tag = "nightly"), update("--dev"))
        val nightly = releases.publish("100.0.0+8.def5678", tag = "nightly")

        val run = update("--dev")

        assertUpdated(nightly, run)
    }

    @Test
    fun `a project with JetBrains' scripts moves to the fork's newest release`() = runTestWithMdc {
        generateScriptsOfJetBrains(project)
        val newest = releases.publishNewestStable("100.1.0")

        val run = update()

        assertUpdated(newest, run)
    }

    @Test
    fun `a script that installs JetBrains' version is refused`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }
        generateScriptsOfJetBrains(releases.publish("0.15.0").folder)

        val run = update("--target-version", "0.15.0")

        assertRefused(current, run, "which is not a release of this fork")
    }

    @Test
    fun `scripts of two different versions are refused`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }
        val nightly = releases.publish("100.0.0+7.abc1234", tag = "nightly")
        val batScript = nightly.folder / "kotlin.bat"
        batScript.writeText(batScript.readText().replace("100.0.0+7.abc1234", "100.0.0+8.def5678"))

        val run = update("--dev")

        assertRefused(current, run, "Run the command again")
    }

    @Test
    fun `a refused request leaves the scripts as they were and says why`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }
        val refusingServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        refusingServer.createContext("/") { exchange -> exchange.use { it.sendResponseHeaders(429, -1) } }
        refusingServer.start()

        val run = try {
            update(downloadRoot = "http://127.0.0.1:${refusingServer.address.port}")
        } finally {
            refusingServer.stop(0)
        }

        assertRefused(current, run, "429 Too Many Requests")
    }

    @Test
    fun `a version that can't be installed leaves the scripts as they were`() = runTestWithMdc {
        val current = releases.publish("100.0.0").also { it.copyScriptsTo(project) }
        val newest = releases.publishNewestStable("100.1.0")
        newest.deleteArchives()

        val run = update()

        assertRefused(current, run, "Couldn't run the new Kotlin Toolchain version")
    }

    private fun generateScriptsOfJetBrains(targetDir: Path) {
        val _ = AmperWrappers.generate(targetDir, amperVersion = "0.15.0", amperDistTgzSha256 = "a".repeat(64))
    }

    private fun assertUpdated(release: PublishedRelease, run: ProcessResult.WithMergedOutputs) {
        assertEquals(0, run.exitCode.value, run.stdoutAndStderr)
        assertContains(run.stdoutAndStderr, "Update successful")
        assertProjectHasScriptsOf(release)
    }

    private fun assertRefused(current: PublishedRelease, run: ProcessResult.WithMergedOutputs, reason: String) {
        assertEquals(1, run.exitCode.value, run.stdoutAndStderr)
        assertContains(run.stdoutAndStderr, reason)
        assertProjectHasScriptsOf(current)
    }

    private fun assertProjectHasScriptsOf(release: PublishedRelease) {
        release.scripts.forEach { script -> assertEquals(script.readText(), (project / script.name).readText()) }
    }

    private suspend fun update(
        vararg options: String,
        downloadRoot: String = releases.url,
    ): ProcessResult.WithMergedOutputs = runProcess(
        workingDir = project,
        command = cliCommand(home = tempDir, sharedCache = tempDir / "cache", "update", *options),
        configureEnvironment = {
            put("CLASSPATH", System.getProperty("java.class.path"))
            put("KOTLIN_CLI_WRAPPER_PATH", (project / "kotlin").pathString)
            put("KOTLIN_CLI_DOWNLOAD_ROOT", downloadRoot)
            put("KOTLIN_CLI_BOOTSTRAP_CACHE_DIR", (tempDir / "installed versions").pathString)
        },
        outputMode = ProcessOutputMode.captureMergedStreams(),
        input = ProcessInput.Empty,
    )
}

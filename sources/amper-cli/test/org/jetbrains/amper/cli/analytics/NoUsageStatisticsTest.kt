package org.jetbrains.amper.cli.analytics

import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val ACCEPTED = "rsch.send.usage.stat:1.1:1:1792422123479"
private const val REJECTED = "rsch.send.usage.stat:1.1:0:1792422123479"

@EnabledOnOs(OS.MAC, OS.LINUX)
class NoUsageStatisticsTest {

    @TempDir
    lateinit var tempDir: Path

    private val home by lazy { (tempDir / "home").createDirectories() }
    private val sharedCache by lazy { tempDir / "cache" }
    private val consentFile by lazy {
        val appData = if (OsFamily.current.isMac) home / "Library/Application Support" else home
        appData / "JetBrains/consentOptions/accepted"
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = [ACCEPTED, REJECTED])
    fun `a run in a terminal creates no statistics client and asks no question`(consent: String?) = runTestWithMdc {
        givenConsent(consent)

        val output = runCliInTerminal()

        assertFalse((sharedCache / "fus").exists(), "The statistics client was set up")
        assertFalse("Send data" in output, output)
        assertEquals(consent, currentConsent())
    }

    @ParameterizedTest
    @CsvSource("give, $REJECTED", "revoke, $ACCEPTED", "show, $ACCEPTED")
    fun `the consent command still succeeds but leaves the shared consent file alone`(
        subcommand: String,
        consent: String,
    ) = runTestWithMdc {
        givenConsent(consent)

        val _ = runCliInTerminal("data-collection-consent", subcommand)

        assertEquals(consent, currentConsent())
    }

    private fun givenConsent(consent: String?) {
        if (consent != null) consentFile.createParentDirectories().writeText(consent)
    }

    private fun currentConsent(): String? = if (consentFile.exists()) consentFile.readText() else null

    private suspend fun runCliInTerminal(vararg args: String): String {
        val java = Path(System.getProperty("java.home")) / "bin/java"
        val cli = [
            java.pathString,
            "-Duser.home=${home.pathString}",
            "-Dtinylog.configuration=tinylog.properties",
            "org.jetbrains.amper.cli.MainKt",
            "--shared-cache-dir=${sharedCache.pathString}",
        ] + args
        val result = runProcess(
            workingDir = tempDir,
            command = inPseudoTerminal(cli),
            configureEnvironment = {
                put("CLASSPATH", System.getProperty("java.class.path"))
                put("TERM", "xterm")
                put("XDG_DATA_HOME", home.pathString)
                put("KOTLIN_TOOLCHAIN_FUS_ENABLED", "true")
                put("KOTLIN_TOOLCHAIN_FUS_SEND_ENABLED", "false")
                put("KOTLIN_TOOLCHAIN_FUS_USE_STAGING", "false")
            },
            outputMode = ProcessOutputMode.captureMergedStreams(),
            input = ProcessInput.Empty,
        )
        assertEquals(0, result.exitCode.value,result.stdoutAndStderr)
        return result.stdoutAndStderr
    }

    private fun inPseudoTerminal(command: List<String>): List<String> =
        if (OsFamily.current.isMac) {
            ["script", "-q", "/dev/null"] + command
        } else {
            ["script", "-qec", command.joinToString(" ") { "'$it'" }, "/dev/null"]
        }
}

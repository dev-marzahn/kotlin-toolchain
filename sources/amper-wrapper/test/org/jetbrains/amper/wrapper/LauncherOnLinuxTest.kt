package org.jetbrains.amper.wrapper

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.isExecutable
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@DisabledOnOs(OS.WINDOWS, disabledReason = "launcher.sh needs a POSIX shell")
class LauncherOnLinuxTest {

    @TempDir
    private lateinit var tempDir: Path

    private val binDir by lazy { (tempDir / "distribution").createDirectory() / "bin" }
    private val linuxTools by lazy { tempDir / "tools" }
    private val javaHome by lazy { tempDir / "java" }

    @BeforeEach
    fun createDistributionWithExecutables() {
        AmperWrappers.generateLaunchers(binDir)
        writeScript(binDir / "kotlin-cli", "echo \"kotlin-cli $*\"")
        writeScript(javaHome / "bin" / "java", "echo \"java $*\"")
        writeScript(linuxTools / "uname", "case \"$1\" in -m) echo x86_64 ;; *) echo Linux ;; esac")
        writeScript(linuxTools / "linux64", "exec \"$@\"")
        listOf("echo", "head", "realpath", "sed", "sort", "tr", "xargs").forEach(::addToolOfThisMachine)
    }

    @Test
    fun `the executables run with the glibc they need or a newer one`() {
        listOf("2.35", "2.39", "2.100").forEach { glibc ->
            assertEquals("kotlin-cli build", launchWithGlibc(glibc).output)
        }
    }

    @Test
    fun `an older glibc runs the CLI and the compilers on the JVM and is named`() {
        listOf("2.4", "2.31", "2.34").forEach { glibc ->
            val launch = launchWithGlibc(glibc)

            assertRanWithoutExecutables(launch)
            assertContains(launch.output, "need glibc 2.35 or newer, and this Linux has glibc $glibc")
        }
    }

    @Test
    fun `a Linux without glibc runs the CLI and the compilers on the JVM`() {
        addGetconf(answerAboutGlibc = "exit 1")
        writeScript(linuxTools / "ldd", "echo 'musl libc (x86_64)' >&2; exit 1")

        val launch = launch()

        assertRanWithoutExecutables(launch)
        assertContains(launch.output, "need glibc 2.35 or newer, and this Linux has no glibc")
    }

    @Test
    fun `a Linux without getconf is asked for its glibc with ldd`() {
        writeScript(linuxTools / "ldd", "echo 'ldd (Ubuntu GLIBC 2.35-0ubuntu3.8) 2.35'; echo 'Written by Roland McGrath.'")
        assertEquals("kotlin-cli build", launch().output)

        writeScript(linuxTools / "ldd", "echo 'ldd (Ubuntu GLIBC 2.31-0ubuntu9.17) 2.31'; echo 'Written by Roland McGrath.'")
        val launchWithOldGlibc = launch()
        assertRanWithoutExecutables(launchWithOldGlibc)
        assertContains(launchWithOldGlibc.output, "this Linux has glibc 2.31")
    }

    @Test
    fun `a Linux that can't tell its glibc runs on the JVM and is not said to have none`() {
        val launch = launch()

        assertRanWithoutExecutables(launch)
        assertContains(launch.output, "this Linux has neither getconf nor ldd to read its glibc version")
    }

    @Test
    fun `an older glibc keeps the compilers on the JVM when the user chose it for the CLI`() {
        assertRanWithoutExecutables(launchWithGlibc("2.31", "KOTLIN_CLI_RUNTIME" to "jvm"))
        assertRanWithoutExecutables(launchWithGlibc("2.31", "KOTLIN_CLI_JAVA_OPTIONS" to "-Xmx1g"))
    }

    @Test
    fun `an older glibc is refused when the JVM is forbidden`() {
        val launch = launchWithGlibc("2.31", "KOTLIN_CLI_RUNTIME" to "native")

        assertEquals(1, launch.exitCode)
        assertContains(
            launch.output,
            "KOTLIN_CLI_RUNTIME=native forbids the JVM, which is needed: " +
                    "the executables of this version need glibc 2.35 or newer, and this Linux has glibc 2.31",
        )
    }

    private class Launch(val exitCode: Int, val output: String)

    private fun assertRanWithoutExecutables(launch: Launch) {
        assertEquals(0, launch.exitCode, launch.output)
        val javaCommand = launch.output.lines().last()
        assertContains(javaCommand, Regex("^java .*-Dorg\\.jetbrains\\.amper\\.withoutExecutables=true .*MainKt build$"))
    }

    private fun launchWithGlibc(version: String, vararg environment: Pair<String, String>): Launch {
        addGetconf(answerAboutGlibc = "echo \"glibc $version\"")
        return launch(*environment)
    }

    private fun addGetconf(answerAboutGlibc: String) {
        writeScript(
            linuxTools / "getconf",
            "case \"$1\" in GNU_LIBC_VERSION) $answerAboutGlibc ;; *) echo 64 ;; esac",
        )
    }

    private fun addToolOfThisMachine(name: String) {
        val tool = System.getenv("PATH").split(File.pathSeparator).map { Path(it) / name }.first { it.isExecutable() }
        writeScript(linuxTools / name, "exec '$tool' \"$@\"")
    }

    private fun launch(vararg environment: Pair<String, String>): Launch {
        val processBuilder = ProcessBuilder("/bin/sh", (binDir / "launcher.sh").pathString, "build")
            .redirectErrorStream(true)
        processBuilder.environment() -= setOf("KOTLIN_CLI_RUNTIME", "KOTLIN_CLI_JAVA_OPTIONS")
        processBuilder.environment() += mapOf(
            "KOTLIN_CLI_JAVA_HOME" to javaHome.pathString,
            "PATH" to linuxTools.pathString,
            *environment,
        )
        val process = processBuilder.start()
        val output = process.inputStream.bufferedReader().readText().trim()
        return Launch(process.waitFor(), output)
    }

    private fun writeScript(script: Path, commands: String) {
        script.createParentDirectories().writeText("#!/bin/sh\n$commands\n")
        script.toFile().setExecutable(true)
    }
}

package org.jetbrains.amper.wrapper

import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@DisabledOnOs(OS.WINDOWS, disabledReason = "launcher.sh needs a POSIX shell")
class LauncherTest {

    @TempDir
    private lateinit var distribution: Path

    private val binDir by lazy { distribution / "bin" }

    @Test
    fun `a launcher that may not use the JVM refuses a distribution without the native CLI`() {
        AmperWrappers.generateLaunchers(binDir)

        assertRefusesTheJvm(reason = "the distribution contains no kotlin-cli")
    }

    @Test
    fun `a launcher that may not use the JVM refuses JVM options`() {
        AmperWrappers.generateLaunchers(binDir)
        (binDir / "kotlin-cli").createFile().toFile().setExecutable(true)

        assertRefusesTheJvm(
            reason = "KOTLIN_CLI_JAVA_OPTIONS is set",
            environment = mapOf("KOTLIN_CLI_JAVA_OPTIONS" to "-Xmx1g"),
        )
    }

    private fun assertRefusesTheJvm(reason: String, environment: Map<String, String> = emptyMap()) {
        val processBuilder = ProcessBuilder("/bin/sh", (binDir / "launcher.sh").pathString, "--version")
            .redirectErrorStream(true)
        val noJavaHome = mapOf("KOTLIN_CLI_JAVA_HOME" to (distribution / "no-java-home").pathString)
        processBuilder.environment() += noJavaHome + mapOf("KOTLIN_CLI_RUNTIME" to "native") + environment
        val process = processBuilder.start()
        val output = process.inputStream.bufferedReader().readText()

        assertEquals(1, process.waitFor())
        assertContains(output, "KOTLIN_CLI_RUNTIME=native forbids the JVM, which is needed: $reason")
    }
}

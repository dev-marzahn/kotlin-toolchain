package org.jetbrains.amper.cli.test.infra

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.MacOnly
import org.jetbrains.amper.test.NeedsExecutables
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

@Tag("cli-test-group-infra")
@NeedsExecutables
class NativeRuntimeTest : CliTestBase() {

    @Test
    fun `the switch to the JVM is reported outside the output that scripts read`() = runSlowTest {
        val result = runCli(
            projectDir = testProject("extensibility-maven/surefire-plugin"),
            "show", "modules", "--format=plain",
            assertEmptyStdErr = false,
        )
        assertEquals("app", result.stdoutClean.trim())
        result.assertStderrContains("Going on with the JVM, which is needed: the project uses Maven plugins")
    }

    @Test
    fun `a project with Maven plugins builds on the JVM`() = runSlowTest {
        val result = runCli(
            projectDir = testProject("extensibility-maven/surefire-plugin"),
            "build",
            assertEmptyStdErr = false,
        )
        result.assertStderrContains("Going on with the JVM, which is needed: the project uses Maven plugins")
        result.assertStdoutContains("Build successful")
    }

    @Test
    fun `a CLI that may not use the JVM refuses a project with Maven plugins`() = runSlowTest {
        assertRefusesTheJvm(
            projectDir = testProject("extensibility-maven/surefire-plugin"),
            command = ["task", ":app:maven-surefire-plugin.test"],
            reason = "the project uses Maven plugins",
        )
    }

    @Test
    fun `a CLI that may not use the JVM refuses javac options that load classes`() = runSlowTest {
        assertRefusesTheJvm(
            projectDir = newJavaProject(javaSetting = """freeCompilerArgs: [ "-proc:none" ]"""),
            command = ["build"],
            reason = "the bundled Java compiler doesn't support the option -proc:none",
        )
    }

    @Test
    fun `a CLI that may not use the JVM refuses the incremental compilation of Java`() = runSlowTest {
        assertRefusesTheJvm(
            projectDir = newJavaProject(javaSetting = "compileIncrementally: true"),
            command = ["build"],
            reason = "the incremental Java compiler runs on it",
        )
    }

    @Test
    fun `a CLI that may not use the JVM refuses unknown plugins of the native compiler`() = runSlowTest {
        val plugin = (tempRoot / "unknown-plugin.jar").createFile()
        val projectDir = newProject(
            module = """
                product:
                  type: kmp/lib
                  platforms: [ macosArm64, linuxX64 ]
                settings:
                  kotlin:
                    freeCompilerArgs: [ "-Xplugin=${plugin.pathString}" ]
            """.trimIndent(),
            sourceFile = "Greeting.kt",
            source = "fun greeting() = \"Hello\"",
        )
        assertRefusesTheJvm(
            projectDir = projectDir,
            command = ["build"],
            reason = "the bundled Kotlin/Native compiler doesn't contain the plugin ${plugin.pathString}",
        )
    }

    @Test
    @MacOnly
    fun `a CLI that may not use the JVM refuses an iOS app`() = runSlowTest {
        assertRefusesTheJvm(
            projectDir = testProject("ios/interop"),
            command = ["build", "-p", "iosSimulatorArm64"],
            reason = "JetBrains' Xcode library, which iOS apps need, is loaded at run time",
        )
    }

    @Test
    @MacOnly
    fun `iOS tests run without the JVM and without JetBrains' Xcode library`() = runSlowTest {
        val result = runCli(
            projectDir = testProject("ios/simpleTests"),
            "test",
            configureEnvironment = { put("KOTLIN_CLI_RUNTIME", "native") },
            assertEmptyStdErr = false,
        )
        result.assertStdoutContains("Completed SimpleTest")
    }

    private suspend fun assertRefusesTheJvm(projectDir: Path, command: List<String>, reason: String) {
        val result = runCli(
            projectDir = projectDir,
            *command.toTypedArray(),
            configureEnvironment = { put("KOTLIN_CLI_RUNTIME", "native") },
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )
        result.assertStderrContains("KOTLIN_CLI_RUNTIME=native forbids the JVM, which is needed: $reason")
    }

    private fun newJavaProject(javaSetting: String): Path = newProject(
        module = """
            product: jvm/app
            settings:
              java:
                $javaSetting
        """.trimIndent(),
        sourceFile = "Main.java",
        source = "class Main { public static void main(String[] args) {} }",
    )

    private fun newProject(module: String, sourceFile: String, source: String): Path {
        val projectDir = newEmptyProjectDir(setupWrappers = true)
        (projectDir / "module.yaml").writeText(module)
        (projectDir / "src" / sourceFile).createParentDirectories().writeText(source)
        return projectDir
    }
}

package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.assertStdoutDoesNotContain
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test

@Tag("cli-test-group-plugins")
class PluginPlatformClasspathsTest : CliTestBase() {

    @Test
    fun `one plugin gets the compile classpaths of modules with different platforms`() = runSlowTest {
        val result = runCli(testProject("extensibility/platform-classpaths"), "check", "classpaths")

        result.assertPrinted(
            "android-app",
            "elements=2",
            "Android Main [src, src@debug, src@release] has [Activity, ActivityCompat, R, Shared]",
            "Android Test [test] has [Activity, ActivityCompat, App, Shared, AssertionsKt]",
        )
        result.assertPrinted(
            "android-ios-lib",
            "elements=2",
            "Android Main [src, src@android] has [Activity]",
            "Android Test [test, test@android] has [Activity, AssertionsKt]",
        )
        result.assertPrinted(
            "jvm-android-lib",
            "elements=4",
            "Jvm Main [src, src@jvm] has []",
            "Jvm Test [test, test@jvm] has [Shared, AssertionsKt]",
            "Android Main [src, src@android] has [Activity]",
            "Android Test [test, test@android] has [Activity, Shared, AssertionsKt]",
        )
    }

    @Test
    fun `a request for something a module doesn't have only fails the commands that need the plugin's task`() =
        runSlowTest {
            val projectDir = testProject("extensibility/platform-classpaths")

            runCli(projectDir, "build", "-m", "android-app", "-m", "jvm-android-lib")
            runCli(projectDir, "build", "-m", "android-ios-lib", "-p", "android")
            runCli(projectDir, "task", ":jvm-android-lib:jar@plugin")
                .assertStdoutContains("[jvm-android-lib][jar@plugin] artifact has [Shared]")

            for ([task, missing] in mapOf(
                "jar" to "JVM JAR",
                "classes" to "JVM classes",
                "runtimeClasspath" to "JVM runtime classpath",
                "compileClasspath" to "JVM compile classpath",
            )) {
                val setting = if (task.endsWith("Classpath")) "classpath" else "artifact"
                val result = runCli(
                    projectDir, "task", ":android-ios-lib:$task@plugin",
                    expectedExitCode = 1,
                    assertEmptyStdErr = false,
                )
                result.assertStderrContains(
                    "The task ':android-ios-lib:$task@plugin' can't get the $missing for " +
                            "'tasks.$task.action.$setting', because the module 'android-ios-lib' only has these " +
                            "platforms: android, iosArm64. Disable the plugin 'plugin' in the module " +
                            "'android-ios-lib', or change this setting in its plugin.yaml"
                )
            }
        }

    @Test
    fun `a task with an output runs again only when its compile classpath changed`() = runSlowTest {
        val projectDir = testProject("extensibility/platform-classpaths")
        val running = "[android-app][report@plugin] writing the report"

        runReport(projectDir).assertStdoutContains(running)
        runReport(projectDir).assertStdoutDoesNotContain(running)

        (projectDir / "jvm-android-lib/src/Shared.kt").replace("class Shared", "class Shared(val name: String)")
        runReport(projectDir).assertStdoutContains(running)
        runReport(projectDir).assertStdoutDoesNotContain(running)

        (projectDir / "android-app/module.yaml").replace("dependencies:", "dependencies:\n  - ../android-ios-lib")
        runReport(projectDir).assertStdoutContains(running)
    }

    private suspend fun runReport(projectDir: Path): AmperCliResult =
        runCli(projectDir, "task", ":android-app:report@plugin")

    private fun Path.replace(old: String, new: String) = writeText(readText().replace(old, new))

    private fun AmperCliResult.assertPrinted(module: String, vararg lines: String) =
        lines.forEach { assertStdoutContains("[$module][classpaths@plugin] $it") }
}

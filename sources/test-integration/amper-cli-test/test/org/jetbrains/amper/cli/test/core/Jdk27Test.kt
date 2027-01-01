package org.jetbrains.amper.cli.test.core

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.replaceText
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.cli.test.utils.withMounted
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.MacOnly
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.testedDistributionHasExecutables
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@Tag("cli-test-group-core")
class Jdk27Test : CliTestBase() {

    @Test
    @NeedsExecutables
    fun `the tests of a module with JDK 27 run on Java 27`() = runSlowTest {
        assertTestsRunOnJava27(testProject("desktop-app-with-jdk-27"))
    }

    @Test
    @NeedsExecutables
    fun `the tests of a module with JDK 27 and release 17 run on Java 27`() = runSlowTest {
        val projectDir = testProject("desktop-app-with-jdk-27")
        (projectDir / "module.yaml").replaceText("  jvm:\n", "  jvm:\n    release: 17\n")

        assertTestsRunOnJava27(projectDir)
    }

    @Test
    @MacOnly
    @NeedsExecutables
    fun `the DMG of a module with JDK 27 contains Java 27`() = runSlowTest {
        val result = runWithoutJvm(testProject("desktop-app-with-jdk-27"), "package", "--format=dmg")

        val dmg = result.getTaskOutputPath(":desktop-app-with-jdk-27:dmgJvm") / "Example App-1.0.0.dmg"
        withMounted(dmg, volume = tempRoot / "volume") { volume ->
            val runtime = volume / "Example App.app/Contents/runtime/Contents/Home"
            assertContains((runtime / "release").readText(), "JAVA_VERSION=\"27")
        }
    }

    @Test
    @NeedsExecutables
    fun `an incremental build with JDK 27 gives the classes of a clean build`() = runSlowTest {
        val projectDir = testProject("desktop-app-with-jdk-27")
        val _ = runWithoutJvm(projectDir, "build")
        (projectDir / "src/greeting.kt").replaceText("greeting()", "greeting(name: String = \"you\")")

        val _ = runWithoutJvm(projectDir, "build")
        val incrementalClasses = projectDir.compiledClasses()
        (projectDir / "build").deleteRecursively()
        val _ = runWithoutJvm(projectDir, "build")

        assertEquals(projectDir.compiledClasses(), incrementalClasses)
    }

    @Test
    fun `a downloaded compiler that can't read JDK 27 names the newest JDK it can read`() = runSlowTest {
        assumeFalse(testedDistributionHasExecutables, "the distribution contains a compiler, so it downloads none")
        val result = runCli(
            testProject("desktop-app-with-jdk-27"),
            "build",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )

        result.assertStderrContains(
            "The newest JDK it can read is 26. " +
                    "Set `settings.jvm.jdk.version` in module 'desktop-app-with-jdk-27' to 26 or lower."
        )
    }

    private suspend fun assertTestsRunOnJava27(projectDir: Path) {
        runWithoutJvm(projectDir, "test").assertStdoutContains("java.version=27")
    }

    private suspend fun runWithoutJvm(projectDir: Path, vararg arguments: String): AmperCliResult =
        runCli(projectDir, *arguments, amperJavaHomeMode = javaHomeOfTestedDistribution)

    private fun Path.compiledClasses(): Map<String, List<Byte>> {
        val artifacts = this / "build/artifacts/CompiledJvmArtifact"
        return artifacts.walk().filter { it.extension == "class" }
            .associate { it.relativeTo(artifacts).toString() to it.readBytes().asList() }
    }
}

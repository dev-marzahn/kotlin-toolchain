package org.jetbrains.amper.cli.test.infra

import io.opentelemetry.api.common.AttributeKey
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.readTelemetrySpans
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.spans.FilteredSpans
import org.jetbrains.amper.test.spans.spansNamed
import org.jetbrains.amper.test.spans.withAttribute
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

@Tag("cli-test-group-infra")
@NeedsExecutables
class NativeRuntimeWithPluginsTest : CliTestBase() {

    private val javaProcesses = "java-exec"
    private val mainClass = AttributeKey.stringKey("main-class")

    @Test
    fun `a project with a plugin is shown, built and tested without the JVM`() = runSlowTest {
        val projectDir = testProject("extensibility/custom-checks")

        val modules = runWithoutTheJvm(projectDir, "show", "modules", "--format=plain")
        assertEquals("app-with-checks\napp-without-checks\nchecker-plugin", modules.stdoutClean.trim())
        runWithoutTheJvm(projectDir, "show", "tasks").assertStdoutContains("task :app-with-checks:checkA@checker")
        runWithoutTheJvm(projectDir, "show", "settings", "-m", "app-with-checks").assertStdoutContains("junit: junit-5")

        runWithoutTheJvm(projectDir, "build")
        val buildWithoutChange = runWithoutTheJvm(projectDir, "build")
        buildWithoutChange.readTelemetrySpans().spansNamed(javaProcesses).assertNone()

        runWithoutTheJvm(projectDir, "test").assertStdoutContains("Check tests run in app-with-checks")
    }

    @Test
    fun `a plugin gets the sources and compile classpaths of every platform without the JVM`() = runSlowTest {
        val result = runWithoutTheJvm(testProject("extensibility/platform-classpaths"), "check", "classpaths")

        result.assertStdoutContains(
            "[android-app][classpaths@plugin] Android Test [test] has " +
                    "[Activity, ActivityCompat, App, Shared, AssertionsKt]"
        )
        result.assertStdoutContains(
            "[jvm-android-lib][classpaths@plugin] Jvm Test [test, test@jvm] has [Shared, AssertionsKt]"
        )
    }

    @Test
    fun `the declarations of a plugin are read only when it changed`() = runSlowTest {
        assertReadsDeclarationsOnlyAfterAChange(testProject("extensibility/custom-checks"))
    }

    @Test
    fun `the declarations of a plugin that no module can use are read only when it changed`() = runSlowTest {
        val projectDir = testProject("extensibility/custom-checks")
        (projectDir / "project.yaml").writeText("modules: [ checker-plugin ]")
        assertReadsDeclarationsOnlyAfterAChange(projectDir)
    }

    @Test
    fun `a check of a plugin runs in a Java process that ends with it`() = runSlowTest {
        val result = runCheckInJavaProcess(end = "", expectedExitCode = 0)
        result.assertCheckProcessEnded()
    }

    @Test
    fun `a check of a plugin that fails leaves no process`() = runSlowTest {
        val result = runCheckInJavaProcess(end = """; error("Failing on purpose")""", expectedExitCode = 1)
        result.assertStderrContains("Failing on purpose")
        result.assertCheckProcessEnded()
    }

    @Test
    fun `each edit of a plugin takes effect and leaves the output of a clean build`() = runSlowTest {
        val projectDir = testProject("extensibility/single-local-plugin")
        val plugin = projectDir / "build-konfig-plugin"
        val code = plugin / "src" / "plugin.kt"
        assertBuildsAppThatPrints(projectDir, "version: 1.0+hello; id: table-green-geese")

        code.replaceOnce("""initializer("%S", value)""", """initializer("%S", value.uppercase())""")
        assertBuildsAppThatPrints(projectDir, "version: 1.0+HELLO; id: TABLE-GREEN-GEESE")

        code.replaceOnce("    config: Schema1,\n", "    config: Schema1,\n    end: String = \"!\",\n")
        code.replaceOnce("value.uppercase()", "value.uppercase() + end")
        assertBuildsAppThatPrints(projectDir, "version: 1.0+HELLO!; id: TABLE-GREEN-GEESE!")

        val configuration = $$"config: ${pluginSettings}\n"
        (plugin / "plugin.yaml").replaceOnce(configuration, "$configuration      end: \"?\"\n")
        assertBuildsAppThatPrints(projectDir, "version: 1.0+HELLO?; id: TABLE-GREEN-GEESE?")
    }

    private suspend fun assertReadsDeclarationsOnlyAfterAChange(projectDir: Path) {
        runWithoutTheJvm(projectDir, "build").readersOfDeclarations.assertSingle()
        runWithoutTheJvm(projectDir, "build").readersOfDeclarations.assertNone()
        (projectDir / "checker-plugin/src/plugin.kt").replaceOnce("fun runCheckA(", "fun runCheckA(times: Int = 1, ")
        runWithoutTheJvm(projectDir, "build").readersOfDeclarations.assertSingle()
    }

    private val AmperCliResult.readersOfDeclarations: FilteredSpans
        get() = readTelemetrySpans().spansNamed(javaProcesses)
            .withAttribute(mainClass, "org.jetbrains.amper.schema.processing.MainKt")

    private suspend fun runCheckInJavaProcess(end: String, expectedExitCode: Int): AmperCliResult {
        val projectDir = testProject("extensibility/custom-checks")
        val printProcess = $$"""println("Check A runs in process ${ProcessHandle.current().pid()}")"""
        (projectDir / "checker-plugin/src/plugin.kt")
            .replaceOnce($$"""println("Check A run in $moduleName")""", printProcess + end)
        return runWithoutTheJvm(projectDir, "check", "checkA", expectedExitCode = expectedExitCode)
    }

    private fun AmperCliResult.assertCheckProcessEnded() {
        val process = assertNotNull(Regex("Check A runs in process (\\d+)").find(stdout)).groupValues[1].toLong()
        assertFalse(ProcessHandle.of(process).isPresent, "The process of the check still runs: $process")
    }

    private suspend fun assertBuildsAppThatPrints(projectDir: Path, message: String) {
        val incrementalBuild = runWithoutTheJvm(projectDir, "run", "-m", "app1")
        incrementalBuild.assertStdoutContains(message)
        val cleanBuild = runWithoutTheJvm(
            projectDir, "run", "-m", "app1",
            buildOutputRoot = tempRoot / "clean" / message.hashCode().toString(),
        )
        assertEquals(cleanBuild.buildDir.generatedAndCompiledFiles(), incrementalBuild.buildDir.generatedAndCompiledFiles())
    }

    private fun Path.generatedAndCompiledFiles(): Map<String, Int> = walk()
        .filter { it.extension == "class" || it.extension == "kt" }
        .associate { it.relativeTo(this).pathString to it.readBytes().contentHashCode() }

    private suspend fun runWithoutTheJvm(
        projectDir: Path,
        vararg args: String,
        expectedExitCode: Int = 0,
        buildOutputRoot: Path = tempRoot / "build",
    ): AmperCliResult = runCli(
        projectDir = projectDir,
        *args,
        configureEnvironment = { put("KOTLIN_CLI_RUNTIME", "native") },
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = expectedExitCode == 0,
        buildOutputRoot = buildOutputRoot,
    )

    private fun Path.replaceOnce(old: String, new: String) {
        val text = readText()
        assertEquals(2, text.split(old).size, "$this must contain once: $old")
        writeText(text.replace(old, new))
    }
}

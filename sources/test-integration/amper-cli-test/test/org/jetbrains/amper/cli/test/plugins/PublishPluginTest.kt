package org.jetbrains.amper.cli.test.plugins

import org.jetbrains.amper.buildinfo.AmperBuild
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertErrors
import org.jetbrains.amper.cli.test.utils.readTelemetrySpans
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.plugins.published.PublishedPlugin
import org.jetbrains.amper.plugins.published.PublishedPluginResult
import org.jetbrains.amper.plugins.published.readPublishedPlugin
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.test.spans.spansNamed
import org.jetbrains.gradle.module.metadata.format.parseMetadata
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.absolutePathString
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@Tag("cli-test-group-plugins")
class PublishPluginTest : CliTestBase() {

    private val mavenLocal by lazy { (tempRoot / ".m2.test").createDirectories() }

    @Test
    fun `a published plugin holds what another project needs`() = runSlowTest {
        val projectDir = testProject("extensibility/published-plugins")
        val _ = runCliWithCustomM2(projectDir, mavenLocal, "publish", "mavenLocal")

        val codeCheck = publishedPlugin("code-check")
        assertEquals(PluginData.Id("code-check"), codeCheck.info.id)
        assertEquals("Checks the code of a module", codeCheck.info.description)
        assertEquals("com.example.check.CodeCheckSettings", codeCheck.info.settingsClass?.qualifiedName)
        assertEquals(["checkCode"], codeCheck.info.declarations.tasks.map { it.jvmFunctionName })
        assertContains(codeCheck.pluginYaml, "- 'org.slf4j:slf4j-simple:2.0.17'\n")
        assertEquals(
            """
            dependencies:
              - 'org.slf4j:slf4j-api:2.0.17': compile-only
              - ${'$'}kotlin.reflect

            settings:
              jvm:
                release: '21'

            """.trimIndent(),
            codeCheck.moduleTemplate,
        )

        val pluginThatIsNotEnabled = publishedPlugin("report")
        assertEquals(PluginData.Id("report"), pluginThatIsNotEnabled.info.id)
        assertEquals(["writeReport"], pluginThatIsNotEnabled.info.declarations.tasks.map { it.jvmFunctionName })
        assertEquals((projectDir / "report/plugin.yaml").readText(), pluginThatIsNotEnabled.pluginYaml)
        assertNull(pluginThatIsNotEnabled.moduleTemplate)

        val runtimeLibraries = publishedFile("code-check", "module").readText().parseMetadata().variants
            .single { it.name == "runtimeElements" }
            .dependencies.map { "${it.group}:${it.module}:${it.version?.requires}" }
        assertEquals(
            setOf("org.slf4j:slf4j-api:2.0.17", "org.jetbrains.kotlin:kotlin-stdlib:${DefaultVersions.kotlin}"),
            runtimeLibraries.toSet(),
        )
        assertContains(publishedFile("code-check", "pom").readText(), "<artifactId>slf4j-api</artifactId>")

        assertHoldsNoPathOfThisMachine(publishedFile("code-check", "jar"))
        assertHoldsNoPathOfThisMachine(publishedFile("report", "jar"))
    }

    @Test
    fun `a plugin that uses a module of its own project is not published`() = runSlowTest {
        val projectDir = testProject("extensibility/published-plugins")
        val pluginYaml = projectDir / "code-check/plugin.yaml"
        pluginYaml.writeText(pluginYaml.readText().replace($$"$libs.slf4j.simple", "../app"))

        runCliWithCustomM2(
            projectDir, mavenLocal, "publish", "mavenLocal",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        ).assertErrors(
            "$pluginYaml:6:11: A published plugin can't use a path or module of its own project: " +
                    "other projects don't have it",
            "Task ':code-check:describePublishedPlugin' failed: " +
                    "The plugin `code-check` can't be published, see the errors above.",
        )
    }

    @Test
    fun `only publishing does the work of publishing a plugin`() = runSlowTest {
        val projectDir = testProject("extensibility/published-plugins")
        (projectDir / "project.yaml").appendText("  - ./report\n")
        val publishingTasks = [
            "task preProcessPlugins",
            "task :code-check:describePublishedPlugin",
            "task :code-check:publishedPluginJar",
            "task :report:describePublishedPlugin",
            "task :report:publishedPluginJar",
        ]

        val build = runCli(projectDir, "build").readTelemetrySpans()
        publishingTasks.forEach { build.spansNamed(it).assertNone() }

        val publishing = runCliWithCustomM2(projectDir, mavenLocal, "publish", "mavenLocal").readTelemetrySpans()
        publishingTasks.forEach { val _ = publishing.spansNamed(it).assertSingle() }
    }

    private fun publishedPlugin(artifactId: String): PublishedPlugin {
        val result = readPublishedPlugin(publishedFile(artifactId, "jar"), AmperBuild.mavenVersion)
        return assertIs<PublishedPluginResult.Read>(result).plugin
    }

    private fun publishedFile(artifactId: String, extension: String): Path =
        mavenLocal / "com/example/$artifactId/1.2.0/$artifactId-1.2.0.$extension"

    private fun assertHoldsNoPathOfThisMachine(jar: Path) {
        val entriesWithPath = ZipFile(jar.toFile()).use { zip ->
            zip.stream().toList()
                .filter { entry ->
                    val content = zip.getInputStream(entry).use { it.readBytes() }.decodeToString()
                    tempRoot.absolutePathString() in content || tempRoot.toRealPath().toString() in content
                }
                .map { it.name }
        }
        assertEquals([], entriesWithPath)
    }
}

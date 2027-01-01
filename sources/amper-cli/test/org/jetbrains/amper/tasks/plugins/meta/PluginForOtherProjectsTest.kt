package org.jetbrains.amper.tasks.plugins.meta

import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.messages.renderMessage
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.plugins.published.PublishedPlugin
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PluginForOtherProjectsTest {

    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { (tempDir / "project").createDirectories().toRealPath() }

    @Test
    fun `values of the project's catalog are written out in the module template`() = runTestWithMdc {
        write("code-check/plugin.yaml", "tasks: {}")
        write(
            "code-check/module-template.yaml",
            $$"""
            dependencies: # $libs.logging
              - $libs.logging
              - "$libs.logging": compile-only
              - bom: $libs.bom
              - $kotlin.reflect
              - $ktor.server.core

            settings:
              kotlin: { version: $libs.versions.kotlin, languageVersion: 2.3 }
              jvm:
                release: "$libs.versions.release"
            """,
        )

        assertEquals(
            $$"""
            dependencies: # $libs.logging
              - 'com.example:logging:1.0.0'
              - 'com.example:logging:1.0.0': compile-only
              - bom: 'com.example:bom:2.0.0'
              - $kotlin.reflect
              - $ktor.server.core

            settings:
              kotlin: { version: '2.3.20', languageVersion: 2.3 }
              jvm:
                release: '21'
            """.trimIndent(),
            pluginForOtherProjects(expectedProblems = []).moduleTemplate,
        )
    }

    @Test
    fun `libraries of every catalog are written out in the plugin's tasks`() = runTestWithMdc {
        write("code-check/plugin.yaml", pluginYaml(library = $$"$libs.logging", report = $$"${taskOutputDir}/report.txt"))
        assertEquals(
            pluginYaml(library = "'com.example:logging:1.0.0'", report = $$"${taskOutputDir}/report.txt"),
            pluginForOtherProjects(expectedProblems = []).pluginYaml,
        )

        write("code-check/plugin.yaml", pluginYaml(library = $$"$kotlin.reflect", report = $$"${taskOutputDir}/report.txt"))
        assertEquals(
            pluginYaml(library = "'org.jetbrains.kotlin:kotlin-reflect:2.3.10'", report = $$"${taskOutputDir}/report.txt"),
            pluginForOtherProjects(expectedProblems = []).pluginYaml,
        )
    }

    @Test
    fun `what only the plugin's own project has is an error in the module template`() = runTestWithMdc {
        write("code-check/plugin.yaml", "tasks: {}")
        write(
            "code-check/module-template.yaml",
            $$"""
            apply:
              - ../common.module-template.yaml

            plugins:
              code-check: enabled

            dependencies:
              - ../library
              - $libs.missing

            settings:
              android:
                signing:
                  propertiesFile: ./keystore.properties
            """,
        )

        val _ = pluginForOtherProjects(
            expectedProblems = [
                "code-check/module-template.yaml:1:1: The module template of a published plugin can't have `apply`",
                "code-check/module-template.yaml:4:1: The module template of a published plugin can't have `plugins`",
                "code-check/module-template.yaml:8:5: $PATH_PROBLEM",
                "code-check/module-template.yaml:14:23: $PATH_PROBLEM",
                "code-check/module-template.yaml:9:5: No catalog value for the key `libs.missing`",
            ],
        )
    }

    @Test
    fun `what only the plugin's own project has is an error in the plugin's tasks`() = runTestWithMdc {
        write("code-check/plugin.yaml", pluginYaml(library = "//library", report = "report.txt"))
        val _ = pluginForOtherProjects(
            expectedProblems = [
                "code-check/plugin.yaml:5:11: $PATH_PROBLEM",
                "code-check/plugin.yaml:6:15: $PATH_PROBLEM",
            ],
        )

        write("code-check/plugin.yaml", pluginYaml(library = $$"$libs.missing", report = $$"/reports/${module.name}"))
        val _ = pluginForOtherProjects(
            expectedProblems = [
                "code-check/plugin.yaml:6:15: $PATH_PROBLEM",
                "code-check/plugin.yaml:5:11: No catalog value for the key `libs.missing`",
            ],
        )
    }

    @Test
    fun `a plugin whose file can't be read is not published`() = runTestWithMdc {
        val error = assertFailsWith<UserReadableError> { pluginForOtherProjects(expectedProblems = []) }
        assertEquals("The plugin can't be published: can't read ${project / "code-check/plugin.yaml"}", error.message)
    }

    private fun pluginYaml(library: String, report: String) =
        """
        tasks:
          check:
            action: !com.example.check
              logging:
                - $library
              report: $report
        """.trimIndent()

    private suspend fun pluginForOtherProjects(expectedProblems: List<String>): PublishedPlugin {
        writeProject()
        val problemReporter = CollectingProblemReporter()
        val plugin = context(problemReporter) {
            val projectContext = checkNotNull(AmperProjectContext.create(project, project / "build"))
            val pluginModule = projectContext.readProjectModel(pluginData = [], mavenPluginXmls = [])
                .modules.single { it.userReadableName == "code-check" }
            assertEquals([], problemReporter.renderedProblems())
            projectContext.pluginForOtherProjects(pluginModule, codeCheck())
        }
        assertEquals(expectedProblems, problemReporter.renderedProblems())
        return plugin
    }

    private fun CollectingProblemReporter.renderedProblems(): List<String> =
        problems.map { renderMessage(it).replace("$project/", "") }

    private fun writeProject() {
        write("project.yaml", "modules: [code-check, library]")
        write("library/module.yaml", "product: jvm/lib")
        write(
            "code-check/module.yaml",
            """
            product: jvm/amper-plugin
            settings:
              kotlin:
                version: 2.3.10
            """,
        )
        write(
            "libs.versions.toml",
            """
            [versions]
            kotlin = "2.3.20"
            release = "21"

            [libraries]
            logging = "com.example:logging:1.0.0"
            bom = "com.example:bom:2.0.0"
            """,
        )
    }

    private fun write(path: String, content: String) {
        (project / path).createParentDirectories().writeText(content.trimIndent())
    }

    private fun codeCheck() = PluginData(
        id = PluginData.Id("code-check"),
        source = PluginData.Source.Local(project / "code-check"),
        declarations = PluginData.Declarations(
            tasks = [
                PluginData.TaskInfo(
                    syntheticType = PluginData.ClassData(
                        name = PluginData.SchemaName("com.example", ["check"]),
                        properties = [
                            PluginData.ClassData.Property(
                                name = "logging",
                                type = PluginData.Type.ObjectType(
                                    PluginData.SchemaName("org.jetbrains.amper.plugins", ["Classpath"]),
                                ),
                            ),
                            PluginData.ClassData.Property("report", PluginData.Type.PathType()),
                        ],
                    ),
                    jvmFunctionClassName = "com.example.CheckKt",
                    jvmFunctionName = "check",
                ),
            ],
        ),
    )

    private companion object {
        const val PATH_PROBLEM =
            "A published plugin can't use a path or module of its own project: other projects don't have it"
    }
}

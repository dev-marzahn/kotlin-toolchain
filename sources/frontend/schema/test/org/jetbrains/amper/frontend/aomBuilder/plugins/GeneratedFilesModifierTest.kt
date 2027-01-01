package org.jetbrains.amper.frontend.aomBuilder.plugins

import org.jetbrains.amper.frontend.Model
import org.jetbrains.amper.frontend.helpers.localPluginWithTask
import org.jetbrains.amper.frontend.helpers.outputPathParameter
import org.jetbrains.amper.frontend.helpers.readTestProjectModel
import org.jetbrains.amper.problems.reporting.CollectingProblemReporter
import org.jetbrains.amper.problems.reporting.FileWithRangeBuildProblemSource
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GeneratedFilesModifierTest {
    @TempDir
    lateinit var projectDir: Path

    @Test
    fun `generated files belong to the folder that the modifier names with or without an at sign`() {
        for (modifier in ["jvm", "@jvm"]) {
            for ([isTest, fragment] in mapOf(false to "jvm", true to "jvmTest")) {
                val problemReporter = CollectingProblemReporter()
                val model = context(problemReporter) { readModel(modifier, isTest) }

                assertEquals([], problemReporter.problems.map { it.message })
                assertEquals([fragment], model.fragmentsWithGeneratedFiles(), "For $modifier")
            }
        }
    }

    @Test
    fun `a modifier without a folder in the module is an error at its place in the plugin`() {
        for (modifier in ["ios", "@ios", "@"]) {
            val problemReporter = CollectingProblemReporter()
            context(problemReporter) { readModel(modifier, isTest = false) }

            val problem = problemReporter.problems.single()
            assertEquals(
                "The `modifier` `$modifier` is not supported in the module `library`. " +
                        "These values are possible in this module: `\"\"`, `jvm`, `android`",
                problem.message,
            )
            val source = assertIs<FileWithRangeBuildProblemSource>(problem.source)
            assertEquals(projectDir.toRealPath() / "generator" / "plugin.yaml", source.file.toRealPath())
            assertEquals("modifier: \"$modifier\"", source.file.readLines()[source.range.start.line].trim())
        }
    }

    context(_: ProblemReporter)
    private fun readModel(modifier: String, isTest: Boolean): Model {
        write(
            "project.yaml",
            """
            modules: [ generator, library ]
            plugins: [ ./generator ]
            """,
        )
        write(
            "library/module.yaml",
            """
            product:
              type: kmp/lib
              platforms: [ jvm, android ]
            plugins:
              generator: enabled
            """,
        )
        write("generator/module.yaml", "product: jvm/amper-plugin")
        write(
            "generator/plugin.yaml",
            $$"""
            tasks:
              generate:
                action: !com.example.generate
                  directory: ${taskOutputDir}
            generated:
              sources:
                - language: kotlin
                  directory: ${tasks.generate.action.directory}
                  fragment:
                    modifier: "$$modifier"
                    isTest: $$isTest
            """,
        )
        val generator = localPluginWithTask(
            id = "generator",
            pluginDir = projectDir / "generator",
            taskFunction = "generate",
            parameters = [outputPathParameter("directory")],
        )
        return readTestProjectModel(projectDir, pluginData = [generator])
    }

    private fun Model.fragmentsWithGeneratedFiles(): List<String> = modules
        .flatMap { it.tasksFromPlugins }
        .flatMap { it.outputs }
        .mapNotNull { it.outputMark?.associateWith?.name }

    private fun write(path: String, content: String) {
        (projectDir / path).createParentDirectories().writeText(content.trimIndent())
    }
}
